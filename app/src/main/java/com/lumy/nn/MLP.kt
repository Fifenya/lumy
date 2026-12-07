package com.lumy.nn

import java.util.Random

/**
 * Feedforward: Linear → GELU → Linear.
 *   h = X @ W1 + b1        (T, D) → (T, F)
 *   a = GELU(h)
 *   y = a @ W2 + b2        (T, F) → (T, D)
 */
class MLP(
    private val dModel: Int,
    private val dFF: Int,
    rand: Random
) {
    val w1: FloatArray = MathOps.xavierUniform(dModel * dFF, dModel, dFF, rand)
    val b1: FloatArray = FloatArray(dFF)
    val w2: FloatArray = MathOps.xavierUniform(dFF * dModel, dFF, dModel, rand)
    val b2: FloatArray = FloatArray(dModel)

    val dw1 = FloatArray(dModel * dFF)
    val db1 = FloatArray(dFF)
    val dw2 = FloatArray(dFF * dModel)
    val db2 = FloatArray(dModel)

    private var T: Int = 0
    private var X: FloatArray = FloatArray(0)
    private var H: FloatArray = FloatArray(0)   // pre-GELU
    private var A: FloatArray = FloatArray(0)   // post-GELU

    fun forward(x: FloatArray, seqLen: Int): FloatArray {
        T = seqLen
        X = x

        H = FloatArray(T * dFF)
        MathOps.matmul(x, w1, H, T, dModel, dFF)
        for (t in 0 until T) {
            val off = t * dFF
            for (i in 0 until dFF) H[off + i] += b1[i]
        }

        A = FloatArray(T * dFF)
        MathOps.gelu(H, A, T * dFF)

        val out = FloatArray(T * dModel)
        MathOps.matmul(A, w2, out, T, dFF, dModel)
        for (t in 0 until T) {
            val off = t * dModel
            for (i in 0 until dModel) out[off + i] += b2[i]
        }
        return out
    }

    fun backward(dOut: FloatArray): FloatArray {
        // dW2 = A^T @ dOut
        MathOps.matmulAtB(A, dOut, dw2, T, dFF, dModel)

        // db2 = sum_t dOut
        for (t in 0 until T) {
            val off = t * dModel
            for (i in 0 until dModel) db2[i] += dOut[off + i]
        }

        // dA = dOut @ W2^T,  dOut:(T,dModel), w2:(dFF,dModel) → dA:(T,dFF)
        val dA = FloatArray(T * dFF)
        MathOps.matmulTransposed(dOut, w2, dA, T, dModel, dFF)

        // dH = gelu'(H) * dA
        val dH = FloatArray(T * dFF)
        MathOps.geluBackward(H, dA, dH, T * dFF)

        // dW1 = X^T @ dH
        MathOps.matmulAtB(X, dH, dw1, T, dModel, dFF)

        // db1 = sum_t dH
        for (t in 0 until T) {
            val off = t * dFF
            for (i in 0 until dFF) db1[off - off + i] += dH[off + i]
        }

        // dX = dH @ W1^T,  dH:(T,dFF), w1:(dModel,dFF) → dX:(T,dModel)
        val dX = FloatArray(T * dModel)
        MathOps.matmulTransposed(dH, w1, dX, T, dFF, dModel)
        return dX
    }

    fun zeroGrad() {
        java.util.Arrays.fill(dw1, 0f); java.util.Arrays.fill(db1, 0f)
        java.util.Arrays.fill(dw2, 0f); java.util.Arrays.fill(db2, 0f)
    }

    fun params(): List<FloatArray> = listOf(w1, b1, w2, b2)
    fun grads(): List<FloatArray> = listOf(dw1, db1, dw2, db2)
}