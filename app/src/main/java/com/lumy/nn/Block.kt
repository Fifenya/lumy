package com.lumy.nn

import java.util.Random

/**
 * Pre-norm transformer block:
 *   h1  = LN1(x)
 *   a1  = Attn(h1)
 *   r1  = x + a1
 *   h2  = LN2(r1)
 *   m1  = MLP(h2)
 *   out = r1 + m1
 */
class Block(
    dModel: Int,
    nHeads: Int,
    rand: Random
) {
    private val dModel = dModel
    private val attn = Attention(dModel, nHeads, rand)
    private val mlp  = MLP(dModel, dModel * 4, rand)

    // LayerNorm 1
    private val g1 = FloatArray(dModel) { 1f }
    private val b1 = FloatArray(dModel)
    private val dg1 = FloatArray(dModel)
    private val db1 = FloatArray(dModel)

    // LayerNorm 2
    private val g2 = FloatArray(dModel) { 1f }
    private val b2 = FloatArray(dModel)
    private val dg2 = FloatArray(dModel)
    private val db2 = FloatArray(dModel)

    private var T: Int = 0
    private var X: FloatArray = FloatArray(0)
    private var H1: FloatArray = FloatArray(0)
    private var R1: FloatArray = FloatArray(0)
    private var H2: FloatArray = FloatArray(0)

    fun forward(x: FloatArray, seqLen: Int): FloatArray {
        T = seqLen
        X = x

        H1 = FloatArray(T * dModel)
        MathOps.layernorm(x, g1, b1, H1, T, dModel)

        val a1 = attn.forward(H1, T)

        R1 = FloatArray(T * dModel)
        for (i in x.indices) R1[i] = x[i] + a1[i]

        H2 = FloatArray(T * dModel)
        MathOps.layernorm(R1, g2, b2, H2, T, dModel)

        val m1 = mlp.forward(H2, T)

        val out = FloatArray(T * dModel)
        for (i in R1.indices) out[i] = R1[i] + m1[i]
        return out
    }

    fun backward(dOut: FloatArray): FloatArray {
        // Последний residual: out = r1 + m1
        val dM1 = dOut.copyOf()
        val dR1_from_last = dOut.copyOf()

        // MLP backward
        val dH2 = mlp.backward(dM1)

        // LN2 backward
        val dR1_from_ln2 = FloatArray(T * dModel)
        MathOps.layernormBackward(R1, g2, dH2, dR1_from_ln2, dg2, db2, T, dModel)

        // dX_from_residual = dR1_from_last + dR1_from_ln2 (идёт и через residual, и через attention)
        val dX_before_ln1 = FloatArray(T * dModel)
        for (i in dX_before_ln1.indices) {
            dX_before_ln1[i] = dR1_from_last[i] + dR1_from_ln2[i]
        }

        // Attention backward
        val dH1 = attn.backward(dX_before_ln1)

        // LN1 backward
        val dX_from_ln1 = FloatArray(T * dModel)
        MathOps.layernormBackward(X, g1, dH1, dX_from_ln1, dg1, db1, T, dModel)

        // Итог
        val dX = FloatArray(T * dModel)
        for (i in dX.indices) dX[i] = dX_before_ln1[i] + dX_from_ln1[i]
        return dX
    }

    fun zeroGrad() {
        attn.zeroGrad()
        mlp.zeroGrad()
        java.util.Arrays.fill(dg1, 0f); java.util.Arrays.fill(db1, 0f)
        java.util.Arrays.fill(dg2, 0f); java.util.Arrays.fill(db2, 0f)
    }

    fun params(): List<FloatArray> =
        attn.params() + mlp.params() + listOf(g1, b1, g2, b2)

    fun grads(): List<FloatArray> =
        attn.grads() + mlp.grads() + listOf(dg1, db1, dg2, db2)
}