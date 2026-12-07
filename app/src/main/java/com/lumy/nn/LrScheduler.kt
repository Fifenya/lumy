package com.lumy.nn

import com.lumy.data.LrSchedule
import kotlin.math.cos
import kotlin.math.PI

/**
 * Расписание learning rate.
 *
 *  Warmup (0..warmupSteps):        lr растёт линейно от 0 до base
 *  Основная фаза:                  зависит от schedule
 *    Linear   — линейно падает от base до base*minFactor
 *    Cosine   — по косинусу падает от base до base*minFactor
 *    Constant — остаётся base
 *
 * После decaySteps:                 lr фиксируется на base*minFactor
 */
object LrScheduler {

    fun lrAt(
        step: Long,
        baseLr: Float,
        warmupSteps: Int,
        decaySteps: Int,
        minFactor: Float,
        schedule: LrSchedule
    ): Float {
        // Warmup
        if (warmupSteps > 0 && step < warmupSteps) {
            val t = step.toFloat() / warmupSteps
            return baseLr * t.coerceIn(0f, 1f)
        }

        // Основная фаза
        val effectiveStep = (step - warmupSteps).coerceAtLeast(0)
        val minLr = baseLr * minFactor
        if (schedule == LrSchedule.Constant || decaySteps <= 0) return baseLr

        val progress = (effectiveStep.toFloat() / decaySteps).coerceIn(0f, 1f)
        return when (schedule) {
            LrSchedule.Linear -> baseLr - (baseLr - minLr) * progress
            LrSchedule.Cosine -> {
                // (1 - cos(pi * progress))/2 плавно идёт от 0 до 1
                val k = (1f - cos(PI * progress.toDouble()).toFloat()) / 2f
                baseLr - (baseLr - minLr) * k
            }
            LrSchedule.Constant -> baseLr
        }
    }
}