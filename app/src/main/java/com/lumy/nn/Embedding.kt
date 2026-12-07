package com.lumy.nn

import java.util.Random

/**
 * Таблица эмбеддингов: vocab × dModel.
 * Forward: out[t] = W[token[t]]
 * Backward: dW[token[t]] += dOut[t]
 */
class Embedding(
    val vocabSize: Int,
    val dModel: Int,
    rand: Random
) {
    val weight: FloatArray = MathOps.normal(vocabSize * dModel, 0.02f, rand)
    val gradW: FloatArray = FloatArray(vocabSize * dModel)

    private var tokens: IntArray = IntArray(0)
    private var T: Int = 0

    fun forward(tokenIds: IntArray): FloatArray {
        tokens = tokenIds
        T = tokenIds.size
        val out = FloatArray(T * dModel)
        for (t in 0 until T) {
            val src = tokenIds[t] * dModel
            val dst = t * dModel
            System.arraycopy(weight, src, out, dst, dModel)
        }
        return out
    }

    /** dOut: (T, dModel). Накопит градиент по weight. */
    fun backward(dOut: FloatArray) {
        for (t in 0 until T) {
            val dst = tokens[t] * dModel
            val src = t * dModel
            for (i in 0 until dModel) gradW[dst + i] += dOut[src + i]
        }
    }

    fun zeroGrad() = java.util.Arrays.fill(gradW, 0f)
    fun params(): List<FloatArray> = listOf(weight)
    fun grads(): List<FloatArray> = listOf(gradW)
}