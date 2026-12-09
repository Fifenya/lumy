package com.lumy.nn

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Random
import kotlin.math.exp

class LumyMicro(
    val vocabSize: Int,
    val dModel: Int = 128,
    val nHeads: Int = 4,
    val nLayers: Int = 2,
    val dFF: Int = 512,
    val maxSeq: Int = 128,
    seed: Long = 42L
) {
    private val rand = Random(seed)

    private val embedding = Embedding(vocabSize, dModel, rand)
    private val posEmb: FloatArray = MathOps.normal(maxSeq * dModel, 0.01f, rand)
    private val posGrad: FloatArray = FloatArray(maxSeq * dModel)
    private val blocks: List<Block> = List(nLayers) { Block(dModel, nHeads, rand) }

    private val lnF_g = FloatArray(dModel) { 1f }
    private val lnF_b = FloatArray(dModel)
    private val lnF_dg = FloatArray(dModel)
    private val lnF_db = FloatArray(dModel)

    private val lmHead: FloatArray = MathOps.xavierUniform(dModel * vocabSize, dModel, vocabSize, rand)
    private val lmHeadGrad: FloatArray = FloatArray(dModel * vocabSize)

    private var cachedT: Int = 0
    private var cachedX: FloatArray = FloatArray(0)
    private var cachedBeforeLnF: FloatArray = FloatArray(0)
    private var cachedHFinal: FloatArray = FloatArray(0)

    @Volatile var trainedSteps: Long = 0L
    @Volatile var trainedBestLoss: Float = Float.MAX_VALUE
    @Volatile var trainedBestValLoss: Float = Float.MAX_VALUE

    val params: List<FloatArray>
    val grads: List<FloatArray>

    init {
        val p = ArrayList<FloatArray>()
        val g = ArrayList<FloatArray>()
        p += embedding.params();       g += embedding.grads()
        p += posEmb;                   g += posGrad
        for (b in blocks) { p += b.params(); g += b.grads() }
        p += listOf(lnF_g, lnF_b);     g += listOf(lnF_dg, lnF_db)
        p += lmHead;                   g += lmHeadGrad
        params = p
        grads = g
    }

    fun paramCount(): Int = params.sumOf { it.size }

    fun forward(tokens: IntArray): FloatArray {
        val T = tokens.size
        require(T in 1..maxSeq) { "seq len $T вне [1..$maxSeq]" }
        cachedT = T

        val emb = embedding.forward(tokens)
        val x = FloatArray(T * dModel)
        for (t in 0 until T) {
            val off = t * dModel
            for (i in 0 until dModel) x[off + i] = emb[off + i] + posEmb[off + i]
        }
        cachedX = x

        var cur = x
        for (b in blocks) cur = b.forward(cur, T)
        cachedBeforeLnF = cur

        val hFinal = FloatArray(T * dModel)
        MathOps.layernorm(cur, lnF_g, lnF_b, hFinal, T, dModel)
        cachedHFinal = hFinal

        val logits = FloatArray(T * vocabSize)
        MathOps.matmul(hFinal, lmHead, logits, T, dModel, vocabSize)
        return logits
    }

    fun backward(dLogits: FloatArray) {
        val T = cachedT

        MathOps.matmulAtB(cachedHFinal, dLogits, lmHeadGrad, T, dModel, vocabSize)
        val dHFinal = FloatArray(T * dModel)
        MathOps.matmulTransposed(dLogits, lmHead, dHFinal, T, vocabSize, dModel)

        val dBeforeLnF = FloatArray(T * dModel)
        MathOps.layernormBackward(
            cachedBeforeLnF, lnF_g, dHFinal, dBeforeLnF,
            lnF_dg, lnF_db, T, dModel
        )

        var dCur = dBeforeLnF
        for (i in blocks.indices.reversed()) {
            dCur = blocks[i].backward(dCur)
        }

        for (i in dCur.indices) posGrad[i] += dCur[i]
        embedding.backward(dCur)
    }

    fun zeroGrad() {
        embedding.zeroGrad()
        java.util.Arrays.fill(posGrad, 0f)
        for (b in blocks) b.zeroGrad()
        java.util.Arrays.fill(lnF_dg, 0f); java.util.Arrays.fill(lnF_db, 0f)
        java.util.Arrays.fill(lmHeadGrad, 0f)
    }

    fun computeLossAndGrad(inputs: IntArray, targets: IntArray): Float {
        require(inputs.size == targets.size)
        val logits = forward(inputs)
        val loss = MathOps.crossEntropy(logits, targets, inputs.size, vocabSize)
        val dLogits = FloatArray(logits.size)
        MathOps.crossEntropyBackward(logits, targets, dLogits, inputs.size, vocabSize)
        backward(dLogits)
        return loss
    }

    /**
     * То же, но с маской: учитываем только токены, где mask[t] != 0.
     * Используется при SFT-обучении диалогу: маска = 1 на токенах ответа Lumy,
     * 0 на токенах промпта (реплики пользователя и маркера "Lumy:").
     */
    fun computeLossAndGradMasked(
        inputs: IntArray, targets: IntArray, mask: FloatArray
    ): Float {
        require(inputs.size == targets.size && mask.size == inputs.size)
        val logits = forward(inputs)
        val loss = MathOps.crossEntropyMasked(logits, targets, mask, inputs.size, vocabSize)
        val dLogits = FloatArray(logits.size)
        MathOps.crossEntropyBackwardMasked(logits, targets, mask, dLogits, inputs.size, vocabSize)
        backward(dLogits)
        return loss
    }

    fun evalLoss(tokens: IntArray, seqLen: Int, maxWindows: Int, rng: Random): Float {
        if (tokens.size < seqLen + 2 || maxWindows <= 0) return Float.NaN
        val maxStart = tokens.size - seqLen - 1
        if (maxStart < 1) return Float.NaN
        var sum = 0f
        var n = 0
        repeat(maxWindows) {
            val start = rng.nextInt(maxStart)
            val inputs = tokens.copyOfRange(start, start + seqLen)
            val targets = tokens.copyOfRange(start + 1, start + seqLen + 1)
            val logits = forward(inputs)
            sum += MathOps.crossEntropy(logits, targets, inputs.size, vocabSize)
            n++
        }
        return if (n > 0) sum / n else Float.NaN
    }

    fun sample(
        prompt: IntArray,
        maxNew: Int,
        temperature: Float = 0.8f,
        topK: Int = 20,
        repPenalty: Float = 1.0f,
        seed: Long = System.nanoTime()
    ): IntArray {
        val rng = Random(seed)
        val context = ArrayList<Int>(prompt.size + maxNew)
        for (p in prompt) context.add(p)

        val out = IntArray(maxNew)
        val logitsBuf = FloatArray(vocabSize)
        val recent = ArrayDeque<Int>(32)

        for (step in 0 until maxNew) {
            val window = if (context.size > maxSeq) {
                context.subList(context.size - maxSeq, context.size).toIntArray()
            } else {
                context.toIntArray()
            }
            val logits = forward(window)
            System.arraycopy(logits, (window.size - 1) * vocabSize, logitsBuf, 0, vocabSize)

            if (repPenalty > 1.0f) {
                for (t in recent) {
                    val v = logitsBuf[t]
                    logitsBuf[t] = if (v > 0) v / repPenalty else v * repPenalty
                }
            }

            val invT = 1f / temperature.coerceAtLeast(1e-3f)
            for (i in logitsBuf.indices) logitsBuf[i] *= invT

            val sorted = logitsBuf.indices.sortedByDescending { logitsBuf[it] }
            val k = topK.coerceIn(1, vocabSize)
            val topIdx = IntArray(k) { sorted[it] }

            var maxV = -Float.MAX_VALUE
            for (i in topIdx) if (logitsBuf[i] > maxV) maxV = logitsBuf[i]
            var sum = 0f
            val probs = FloatArray(k)
            for (j in 0 until k) {
                val e = exp((logitsBuf[topIdx[j]] - maxV).toDouble()).toFloat()
                probs[j] = e
                sum += e
            }

            var r = rng.nextFloat() * sum
            var pick = topIdx[0]
            for (j in 0 until k) {
                r -= probs[j]
                if (r <= 0f) { pick = topIdx[j]; break }
            }

            out[step] = pick
            context.add(pick)
            recent.addLast(pick)
            if (recent.size > 24) recent.removeFirst()
        }
        return out
    }

    fun saveTo(file: File) {
        DataOutputStream(file.outputStream().buffered()).use { os ->
            os.writeInt(MAGIC)
            os.writeInt(VERSION)
            os.writeInt(vocabSize)
            os.writeInt(dModel)
            os.writeInt(nHeads)
            os.writeInt(nLayers)
            os.writeInt(dFF)
            os.writeInt(maxSeq)
            os.writeLong(trainedSteps)
            os.writeFloat(trainedBestLoss)
            os.writeFloat(trainedBestValLoss)
            for (p in params) {
                os.writeInt(p.size)
                for (v in p) os.writeFloat(v)
            }
        }
    }

    companion object {
        private const val MAGIC = 0x4C4D5931
        private const val VERSION = 3

        fun loadFrom(file: File): LumyMicro {
            DataInputStream(file.inputStream().buffered()).use { ins ->
                val magic = ins.readInt()
                require(magic == MAGIC) { "не тот формат чекпойнта" }
                val version = ins.readInt()
                val vocabSize = ins.readInt()
                val dModel = ins.readInt()
                val nHeads = ins.readInt()
                val nLayers = ins.readInt()
                val dFF = ins.readInt()
                val maxSeq = ins.readInt()

                var resumeStep: Long = 0L
                var resumeBest: Float = Float.MAX_VALUE
                var resumeBestVal: Float = Float.MAX_VALUE
                if (version >= 2) {
                    resumeStep = ins.readLong()
                    resumeBest = ins.readFloat()
                }
                if (version >= 3) {
                    resumeBestVal = ins.readFloat()
                }

                val model = LumyMicro(
                    vocabSize = vocabSize,
                    dModel = dModel,
                    nHeads = nHeads,
                    nLayers = nLayers,
                    dFF = dFF,
                    maxSeq = maxSeq
                )
                for (p in model.params) {
                    val n = ins.readInt()
                    require(n == p.size) { "shape mismatch при загрузке" }
                    for (i in 0 until n) p[i] = ins.readFloat()
                }
                model.trainedSteps = resumeStep
                model.trainedBestLoss = resumeBest
                model.trainedBestValLoss = resumeBestVal
                return model
            }
        }
    }
}