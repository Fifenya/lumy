package com.lumy.nn

import java.util.Random
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Математическое ядро Lumy Micro.
 * Всё на FloatArray — без аллокаций тензоров, чтобы не давить GC на телефоне.
 *
 * Соглашение: матрицы M×N хранятся построчно в flat-массиве.
 * Элемент (i, j) лежит по адресу i * N + j.
 */
object MathOps {

    // ─── Матричное умножение ─────────────────────────────────────────

    /**
     * C = A @ B, где A:(M,K), B:(K,N) → C:(M,N).
     * Значения в out перезаписываются. Без аллокаций.
     */
    fun matmul(a: FloatArray, b: FloatArray, out: FloatArray, M: Int, K: Int, N: Int) {
        java.util.Arrays.fill(out, 0f)
        for (i in 0 until M) {
            val ai = i * K
            val oi = i * N
            for (k in 0 until K) {
                val av = a[ai + k]
                if (av == 0f) continue
                val bk = k * N
                for (j in 0 until N) {
                    out[oi + j] += av * b[bk + j]
                }
            }
        }
    }

    /**
     * C = A @ B^T, где A:(M,K), B:(N,K) → C:(M,N).
     * Используется для attention scores.
     */
    fun matmulTransposed(a: FloatArray, b: FloatArray, out: FloatArray, M: Int, K: Int, N: Int) {
        for (i in 0 until M) {
            val ai = i * K
            val oi = i * N
            for (j in 0 until N) {
                val bj = j * K
                var s = 0f
                for (k in 0 until K) s += a[ai + k] * b[bj + k]
                out[oi + j] = s
            }
        }
    }

    /**
     * C = A^T @ B, где A:(K,M), B:(K,N) → C:(M,N).
     * Используется в backward-проходе attention.
     */
    fun matmulAtB(a: FloatArray, b: FloatArray, out: FloatArray, K: Int, M: Int, N: Int) {
        java.util.Arrays.fill(out, 0f)
        for (k in 0 until K) {
            val ak = k * M
            val bk = k * N
            for (i in 0 until M) {
                val av = a[ak + i]
                if (av == 0f) continue
                val oi = i * N
                for (j in 0 until N) {
                    out[oi + j] += av * b[bk + j]
                }
            }
        }
    }

    // ─── Softmax ────────────────────────────────────────────────────

    /**
     * Row-wise softmax in-place. Если causal=true — маскирует будущее (для decoder-only).
     */
    fun softmaxInplace(x: FloatArray, rows: Int, cols: Int, causal: Boolean = false) {
        for (r in 0 until rows) {
            val off = r * cols
            val limit = if (causal) r + 1 else cols
            var maxV = -Float.MAX_VALUE
            for (c in 0 until limit) if (x[off + c] > maxV) maxV = x[off + c]
            for (c in limit until cols) x[off + c] = 0f
            var sum = 0f
            for (c in 0 until limit) {
                val e = exp((x[off + c] - maxV).toDouble()).toFloat()
                x[off + c] = e
                sum += e
            }
            val inv = if (sum > 0f) 1f / sum else 0f
            for (c in 0 until limit) x[off + c] *= inv
        }
    }

    // ─── LayerNorm ──────────────────────────────────────────────────

    /** Forward: y = ((x - mean) / sqrt(var + eps)) * g + b. */
    fun layernorm(
        x: FloatArray, g: FloatArray, b: FloatArray, out: FloatArray,
        rows: Int, cols: Int, eps: Float = 1e-5f
    ) {
        for (r in 0 until rows) {
            val off = r * cols
            var mean = 0f
            for (c in 0 until cols) mean += x[off + c]
            mean /= cols
            var v = 0f
            for (c in 0 until cols) {
                val d = x[off + c] - mean
                v += d * d
            }
            v /= cols
            val inv = 1f / sqrt(v + eps)
            for (c in 0 until cols) {
                out[off + c] = (x[off + c] - mean) * inv * g[c] + b[c]
            }
        }
    }

    /**
     * Backward LayerNorm.
     * dx — градиент по входу, dg/db — накопительные градиенты параметров.
     */
    fun layernormBackward(
        x: FloatArray, g: FloatArray, dy: FloatArray,
        dx: FloatArray, dg: FloatArray, db: FloatArray,
        rows: Int, cols: Int, eps: Float = 1e-5f
    ) {
        val invN = 1f / cols
        for (r in 0 until rows) {
            val off = r * cols
            var mean = 0f
            for (c in 0 until cols) mean += x[off + c]
            mean *= invN
            var v = 0f
            for (c in 0 until cols) {
                val d = x[off + c] - mean
                v += d * d
            }
            v *= invN
            val invStd = 1f / sqrt(v + eps)

            var sumDy = 0f
            var sumDyXhat = 0f
            for (c in 0 until cols) {
                val xhat = (x[off + c] - mean) * invStd
                val dyv = dy[off + c] * g[c]
                sumDy += dyv
                sumDyXhat += dyv * xhat
                dg[c] += dy[off + c] * xhat
                db[c] += dy[off + c]
            }
            for (c in 0 until cols) {
                val xhat = (x[off + c] - mean) * invStd
                dx[off + c] = invStd * (dy[off + c] * g[c] - sumDy * invN - xhat * sumDyXhat * invN)
            }
        }
    }

    // ─── GELU ───────────────────────────────────────────────────────

    /** GELU tanh-аппроксимация, forward. */
    fun gelu(x: FloatArray, out: FloatArray, n: Int) {
        for (i in 0 until n) {
            val v = x[i]
            val t = tanh((0.7978845608f * (v + 0.044715f * v * v * v)).toDouble()).toFloat()
            out[i] = 0.5f * v * (1f + t)
        }
    }

    /** GELU backward: dx = dy * gelu'(x). */
    fun geluBackward(x: FloatArray, dy: FloatArray, dx: FloatArray, n: Int) {
        for (i in 0 until n) {
            val v = x[i]
            val c = 0.7978845608f * (v + 0.044715f * v * v * v)
            val t = tanh(c.toDouble()).toFloat()
            val sech2 = 1f - t * t
            val d = 0.5f * (1f + t) +
                    0.5f * v * sech2 * 0.7978845608f * (1f + 3f * 0.044715f * v * v)
            dx[i] = dy[i] * d
        }
    }

    // ─── Cross-entropy ──────────────────────────────────────────────

    /** Средний cross-entropy по батчу. logits:(rows,classes), targets:(rows). */
    fun crossEntropy(logits: FloatArray, targets: IntArray, rows: Int, classes: Int): Float {
        var total = 0f
        for (r in 0 until rows) {
            val off = r * classes
            var maxV = -Float.MAX_VALUE
            for (c in 0 until classes) if (logits[off + c] > maxV) maxV = logits[off + c]
            var sum = 0f
            for (c in 0 until classes) sum += exp((logits[off + c] - maxV).toDouble()).toFloat()
            val logSum = maxV + ln(sum.toDouble()).toFloat()
            total += logSum - logits[off + targets[r]]
        }
        return total / rows
    }

    /** Backward CE + softmax: dLogits = (softmax - onehot) / rows. */
    fun crossEntropyBackward(
        logits: FloatArray, targets: IntArray, dLogits: FloatArray,
        rows: Int, classes: Int
    ) {
        val invRows = 1f / rows
        for (r in 0 until rows) {
            val off = r * classes
            var maxV = -Float.MAX_VALUE
            for (c in 0 until classes) if (logits[off + c] > maxV) maxV = logits[off + c]
            var sum = 0f
            for (c in 0 until classes) sum += exp((logits[off + c] - maxV).toDouble()).toFloat()
            val inv = 1f / sum
            for (c in 0 until classes) {
                val p = exp((logits[off + c] - maxV).toDouble()).toFloat() * inv
                val t = if (c == targets[r]) 1f else 0f
                dLogits[off + c] = (p - t) * invRows
            }
        }
    }

    // ─── Инициализация ──────────────────────────────────────────────

    /** Xavier-uniform: U(-√(6/(fanIn+fanOut)), √(6/(fanIn+fanOut))). */
    fun xavierUniform(n: Int, fanIn: Int, fanOut: Int, rand: Random): FloatArray {
        val limit = sqrt(6f / (fanIn + fanOut))
        return FloatArray(n) { ((rand.nextFloat() * 2f - 1f) * limit) }
    }

    /** Нормальная инициализация N(0, sigma). */
    fun normal(n: Int, sigma: Float, rand: Random): FloatArray {
        val arr = FloatArray(n)
        for (i in 0 until n) arr[i] = (rand.nextGaussian() * sigma).toFloat()
        return arr
    }

    /** Нули. */
    fun zeros(n: Int): FloatArray = FloatArray(n)

    // ─── Градиентный клиппинг ───────────────────────────────────────

    /**
     * Clip-by-global-norm. Модифицирует массивы in-place.
     * Возвращает норму до клиппинга (для логов).
     */
    fun clipGradNorm(grads: List<FloatArray>, maxNorm: Float): Float {
        var total = 0.0
        for (g in grads) for (v in g) total += (v * v).toDouble()
        val norm = sqrt(total).toFloat()
        if (norm <= maxNorm || norm == 0f) return norm
        val scale = maxNorm / norm
        for (g in grads) for (i in g.indices) g[i] *= scale
        return norm
    }
}