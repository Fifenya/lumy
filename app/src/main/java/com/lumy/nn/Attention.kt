package com.lumy.nn

import java.util.Random
import kotlin.math.sqrt

/**
 * Multi-head self-attention с causal-маской.
 *
 *   Q = X @ Wq + bq
 *   K = X @ Wk + bk
 *   V = X @ Wv + bv
 *   scores_h = Q_h @ K_h^T / sqrt(dh),  softmax(causal)
 *   attn_h   = scores_h @ V_h
 *   out      = concat(attn) @ Wo + bo
 */
class Attention(
    private val dModel: Int,
    private val nHeads: Int,
    rand: Random
) {
    private val dh: Int = dModel / nHeads
    private val invSqrtDh: Float = 1f / sqrt(dh.toFloat())

    val wq: FloatArray = MathOps.xavierUniform(dModel * dModel, dModel, dModel, rand)
    val wk: FloatArray = MathOps.xavierUniform(dModel * dModel, dModel, dModel, rand)
    val wv: FloatArray = MathOps.xavierUniform(dModel * dModel, dModel, dModel, rand)
    val wo: FloatArray = MathOps.xavierUniform(dModel * dModel, dModel, dModel, rand)
    val bq: FloatArray = FloatArray(dModel)
    val bk: FloatArray = FloatArray(dModel)
    val bv: FloatArray = FloatArray(dModel)
    val bo: FloatArray = FloatArray(dModel)

    val dwq = FloatArray(dModel * dModel)
    val dwk = FloatArray(dModel * dModel)
    val dwv = FloatArray(dModel * dModel)
    val dwo = FloatArray(dModel * dModel)
    val dbq = FloatArray(dModel)
    val dbk = FloatArray(dModel)
    val dbv = FloatArray(dModel)
    val dbo = FloatArray(dModel)

    // Кэш для backward
    private var T: Int = 0
    private var X: FloatArray = FloatArray(0)
    private var Q: FloatArray = FloatArray(0)
    private var K: FloatArray = FloatArray(0)
    private var V: FloatArray = FloatArray(0)
    private var probs: FloatArray = FloatArray(0)   // (H * T * T) — softmax(scores) по головам
    private var concat: FloatArray = FloatArray(0)  // (T, D)

    private val tmpQ = ArrayList<FloatArray>()
    private val tmpK = ArrayList<FloatArray>()
    private val tmpV = ArrayList<FloatArray>()

    fun forward(x: FloatArray, seqLen: Int): FloatArray {
        T = seqLen
        X = x

        Q = FloatArray(T * dModel)
        K = FloatArray(T * dModel)
        V = FloatArray(T * dModel)
        MathOps.matmul(x, wq, Q, T, dModel, dModel)
        MathOps.matmul(x, wk, K, T, dModel, dModel)
        MathOps.matmul(x, wv, V, T, dModel, dModel)
        addBias(Q, bq)
        addBias(K, bk)
        addBias(V, bv)

        probs = FloatArray(nHeads * T * T)
        concat = FloatArray(T * dModel)

        val scores = FloatArray(T * T)
        val attnHead = FloatArray(T * dh)

        for (h in 0 until nHeads) {
            val off = h * dh
            // scores = Q_h @ K_h^T
            java.util.Arrays.fill(scores, 0f)
            for (t in 0 until T) {
                val qt = t * dModel + off
                for (s in 0 until T) {
                    val ks = s * dModel + off
                    var v = 0f
                    for (d in 0 until dh) v += Q[qt + d] * K[ks + d]
                    scores[t * T + s] = v * invSqrtDh
                }
            }
            MathOps.softmaxInplace(scores, T, T, causal = true)

            // сохраняем probs для backward
            System.arraycopy(scores, 0, probs, h * T * T, T * T)

            // attnHead = scores @ V_h
            java.util.Arrays.fill(attnHead, 0f)
            for (t in 0 until T) {
                for (s in 0 until T) {
                    val p = scores[t * T + s]
                    if (p == 0f) continue
                    val vs = s * dModel + off
                    val at = t * dh
                    for (d in 0 until dh) attnHead[at + d] += p * V[vs + d]
                }
            }
            // кладём в concat
            for (t in 0 until T) {
                System.arraycopy(attnHead, t * dh, concat, t * dModel + off, dh)
            }
        }

        val out = FloatArray(T * dModel)
        MathOps.matmul(concat, wo, out, T, dModel, dModel)
        addBias(out, bo)
        return out
    }

    /** dOut: (T, D). Возвращает dX: (T, D). Накопит градиенты. */
    fun backward(dOut: FloatArray): FloatArray {
        // dWo = concat^T @ dOut
        MathOps.matmulAtB(concat, dOut, dwo, T, dModel, dModel)
        // dbo = sum_t dOut[t]
        addToBiasGrad(dbo, dOut)

        // dConcat = dOut @ Wo^T
        val dConcat = FloatArray(T * dModel)
        MathOps.matmulTransposed(dOut, wo, dConcat, T, dModel, dModel)

        val dQ = FloatArray(T * dModel)
        val dK = FloatArray(T * dModel)
        val dV = FloatArray(T * dModel)

        val dScores = FloatArray(T * T)
        val dScoresPre = FloatArray(T * T)
        val dAttnHead = FloatArray(T * dh)
        val dQh = FloatArray(T * dh)
        val dKh = FloatArray(T * dh)
        val dVh = FloatArray(T * dh)

        for (h in 0 until nHeads) {
            val off = h * dh

            // dAttnHead = dConcat[:, off:off+dh]
            for (t in 0 until T) {
                System.arraycopy(dConcat, t * dModel + off, dAttnHead, t * dh, dh)
            }

            // dScores = dAttnHead @ V_h^T
            java.util.Arrays.fill(dScores, 0f)
            for (t in 0 until T) {
                for (s in 0 until T) {
                    val vs = s * dModel + off
                    var v = 0f
                    for (d in 0 until dh) v += dAttnHead[t * dh + d] * V[vs + d]
                    dScores[t * T + s] = v
                }
            }

            // softmax backward
            for (t in 0 until T) {
                var dot = 0f
                for (s in 0 until T) {
                    dot += dScores[t * T + s] * probs[h * T * T + t * T + s]
                }
                for (s in 0 until T) {
                    val p = probs[h * T * T + t * T + s]
                    val dPre = p * (dScores[t * T + s] - dot) * invSqrtDh
                    dScoresPre[t * T + s] = if (s <= t) dPre else 0f
                }
            }

            // dQ_h = dScoresPre @ K_h
            java.util.Arrays.fill(dQh, 0f)
            for (t in 0 until T) {
                for (s in 0 until T) {
                    val p = dScoresPre[t * T + s]
                    if (p == 0f) continue
                    val ks = s * dModel + off
                    val at = t * dh
                    for (d in 0 until dh) dQh[at + d] += p * K[ks + d]
                }
            }

            // dK_h = dScoresPre^T @ Q_h
            java.util.Arrays.fill(dKh, 0f)
            for (t in 0 until T) {
                for (s in 0 until T) {
                    val p = dScoresPre[t * T + s]
                    if (p == 0f) continue
                    val qt = t * dModel + off
                    val as_ = s * dh
                    for (d in 0 until dh) dKh[as_ + d] += p * Q[qt + d]
                }
            }

            // dV_h = probs^T @ dAttnHead
            java.util.Arrays.fill(dVh, 0f)
            for (t in 0 until T) {
                for (s in 0 until T) {
                    val p = probs[h * T * T + t * T + s]
                    if (p == 0f) continue
                    val as_ = t * dh
                    val vs = s * dh
                    for (d in 0 until dh) dVh[vs + d] += p * dAttnHead[as_ + d]
                }
            }

            // Разложить по общим dQ, dK, dV
            for (t in 0 until T) {
                System.arraycopy(dQh, t * dh, dQ, t * dModel + off, dh)
                System.arraycopy(dKh, t * dh, dK, t * dModel + off, dh)
                System.arraycopy(dVh, t * dh, dV, t * dModel + off, dh)
            }
        }

        // dWq = X^T @ dQ и т.д.
        MathOps.matmulAtB(X, dQ, dwq, T, dModel, dModel)
        MathOps.matmulAtB(X, dK, dwk, T, dModel, dModel)
        MathOps.matmulAtB(X, dV, dwv, T, dModel, dModel)

        addToBiasGrad(dbq, dQ)
        addToBiasGrad(dbk, dK)
        addToBiasGrad(dbv, dV)

        // dX = dQ @ Wq^T + dK @ Wk^T + dV @ Wv^T
        val dX = FloatArray(T * dModel)
        val buf = FloatArray(T * dModel)
        MathOps.matmulTransposed(dQ, wq, buf, T, dModel, dModel); addInplace(dX, buf)
        MathOps.matmulTransposed(dK, wk, buf, T, dModel, dModel); addInplace(dX, buf)
        MathOps.matmulTransposed(dV, wv, buf, T, dModel, dModel); addInplace(dX, buf)
        return dX
    }

    fun zeroGrad() {
        java.util.Arrays.fill(dwq, 0f); java.util.Arrays.fill(dwk, 0f)
        java.util.Arrays.fill(dwv, 0f); java.util.Arrays.fill(dwo, 0f)
        java.util.Arrays.fill(dbq, 0f); java.util.Arrays.fill(dbk, 0f)
        java.util.Arrays.fill(dbv, 0f); java.util.Arrays.fill(dbo, 0f)
    }

    fun params(): List<FloatArray> = listOf(wq, wk, wv, wo, bq, bk, bv, bo)
    fun grads(): List<FloatArray> = listOf(dwq, dwk, dwv, dwo, dbq, dbk, dbv, dbo)

    private fun addBias(m: FloatArray, b: FloatArray) {
        for (t in 0 until T) {
            val off = t * dModel
            for (i in 0 until dModel) m[off + i] += b[i]
        }
    }

    private fun addToBiasGrad(gb: FloatArray, dM: FloatArray) {
        for (t in 0 until T) {
            val off = t * dModel
            for (i in 0 until dModel) gb[i] += dM[off + i]
        }
    }

    private fun addInplace(dst: FloatArray, src: FloatArray) {
        for (i in dst.indices) dst[i] += src[i]
    }
}