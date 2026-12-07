package com.lumy.nn

import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Adam optimizer над набором FloatArray-параметров.
 *
 *   m ← β1·m + (1-β1)·g
 *   v ← β2·v + (1-β2)·g²
 *   m̂ = m / (1-β1^t),  v̂ = v / (1-β2^t)
 *   p ← p - lr · (m̂ / (√v̂ + ε) + wd·p)
 *
 * Градиенты клиппятся по глобальной L2-норме перед шагом.
 */
class Adam(
    private val params: List<FloatArray>,
    private var lr: Float = 3e-4f,
    private val beta1: Float = 0.9f,
    private val beta2: Float = 0.999f,
    private val eps: Float = 1e-8f,
    private val weightDecay: Float = 0f
) {
    private val m: Array<FloatArray> = Array(params.size) { FloatArray(params[it].size) }
    private val v: Array<FloatArray> = Array(params.size) { FloatArray(params[it].size) }
    private var t: Int = 0

    val learningRate: Float get() = lr
    val stepCount: Int get() = t

    fun setLearningRate(newLr: Float) { lr = newLr }

    /**
     * Один шаг. grads — параллельный список градиентов (той же формы, что params).
     * Возвращает норму градиентов до клиппинга.
     */
    fun step(grads: List<FloatArray>, maxGradNorm: Float = 1.0f): Float {
        require(grads.size == params.size) {
            "Adam.step: grads.size=${grads.size} != params.size=${params.size}"
        }
        for (i in grads.indices) {
            require(grads[i].size == params[i].size) {
                "Adam.step: shape mismatch at $i (${grads[i].size} vs ${params[i].size})"
            }
        }

        val norm = MathOps.clipGradNorm(grads, maxGradNorm)

        t += 1
        val bc1 = 1f - beta1.pow(t)
        val bc2 = 1f - beta2.pow(t)
        val invBc1 = 1f / bc1
        val invBc2 = 1f / bc2

        for (p in params.indices) {
            val param = params[p]
            val g = grads[p]
            val mp = m[p]
            val vp = v[p]
            for (i in param.indices) {
                val gi = g[i]
                val mi = beta1 * mp[i] + (1f - beta1) * gi
                val vi = beta2 * vp[i] + (1f - beta2) * gi * gi
                mp[i] = mi
                vp[i] = vi
                val mHat = mi * invBc1
                val vHat = vi * invBc2
                var upd = lr * mHat / (sqrt(vHat.toDouble()).toFloat() + eps)
                if (weightDecay > 0f) upd += lr * weightDecay * param[i]
                param[i] -= upd
            }
        }
        return norm
    }

    /** Сбросить состояние моментов (например, перед новым прогоном). */
    fun reset() {
        for (arr in m) java.util.Arrays.fill(arr, 0f)
        for (arr in v) java.util.Arrays.fill(arr, 0f)
        t = 0
    }
}