package com.lumy.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Полностью самодельные иконки. Никаких Material Icons и эмодзи.
 * Все нарисованы через path() с единым стилем: stroke 1.8, round caps.
 */
object LumyIcons {

    private const val STROKE = 1.8f

    // ─── Искра (логотип) ─────────────────────────────────────────
    val Spark: ImageVector by lazy {
        ImageVector.Builder(
            name = "LumySpark", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 2f)
                quadTo(13f, 11f, 22f, 12f)
                quadTo(13f, 13f, 12f, 22f)
                quadTo(11f, 13f, 2f, 12f)
                quadTo(11f, 11f, 12f, 2f)
                close()
            }
        }.build()
    }

    // ─── Ползунки (обучение) ─────────────────────────────────────
    val Tune: ImageVector by lazy {
        ImageVector.Builder(
            name = "LumyTune", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // ряд 1
                moveTo(3.5f, 7f); lineTo(13f, 7f)
                moveTo(16f, 7f); lineTo(20.5f, 7f)
                moveTo(14.5f, 4.8f); lineTo(14.5f, 9.2f)

                // ряд 2
                moveTo(3.5f, 12f); lineTo(7f, 12f)
                moveTo(10f, 12f); lineTo(20.5f, 12f)
                moveTo(8.5f, 9.8f); lineTo(8.5f, 14.2f)

                // ряд 3
                moveTo(3.5f, 17f); lineTo(15f, 17f)
                moveTo(18f, 17f); lineTo(20.5f, 17f)
                moveTo(16.5f, 14.8f); lineTo(16.5f, 19.2f)
            }
        }.build()
    }

    // ─── Шестерёнка (настройки) ──────────────────────────────────
    val Settings: ImageVector by lazy {
        ImageVector.Builder(
            name = "LumySettings", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // внешний многоугольник
                moveTo(12f, 3f)
                lineTo(19f, 6.2f)
                lineTo(21f, 13f)
                lineTo(17f, 20f)
                lineTo(7f, 20f)
                lineTo(3f, 13f)
                lineTo(5f, 6.2f)
                close()
                // внутреннее кольцо
                moveTo(10f, 12f)
                arcToRelative(2f, 2f, 0f, true, true, 4f, 0f)
                arcToRelative(2f, 2f, 0f, true, true, -4f, 0f)
                close()
            }
        }.build()
    }

    // ─── Крестик ─────────────────────────────────────────────────
    val Close: ImageVector by lazy {
        ImageVector.Builder(
            name = "LumyClose", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
            }
        }.build()
    }

    // ─── Стоп ────────────────────────────────────────────────────
    val Stop: ImageVector by lazy {
        ImageVector.Builder(
            name = "LumyStop", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(8f, 8f)
                lineTo(16f, 8f)
                quadTo(17f, 8f, 17f, 9f)
                lineTo(17f, 15f)
                quadTo(17f, 16f, 16f, 16f)
                lineTo(8f, 16f)
                quadTo(7f, 16f, 7f, 15f)
                lineTo(7f, 9f)
                quadTo(7f, 8f, 8f, 8f)
                close()
            }
        }.build()
    }

    // ─── Стрелка вверх ───────────────────────────────────────────
    val ArrowUp: ImageVector by lazy {
        ImageVector.Builder(
            name = "LumyArrowUp", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 19f); lineTo(12f, 5f)
                moveTo(5.5f, 11.5f); lineTo(12f, 5f); lineTo(18.5f, 11.5f)
            }
        }.build()
    }

    // ─── Шеврон вниз ─────────────────────────────────────────────
    val Chevron: ImageVector by lazy {
        ImageVector.Builder(
            name = "LumyChevron", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f)
            }
        }.build()
    }

    // ─── Предупреждение (треугольник с !) ───────────────────────
    val Warning: ImageVector by lazy {
        ImageVector.Builder(
            name = "LumyWarning", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.5f)
                lineTo(21.5f, 20f)
                lineTo(2.5f, 20f)
                close()
                moveTo(12f, 10f); lineTo(12f, 14.5f)
                moveTo(12f, 17f); lineTo(12f, 17.1f)
            }
        }.build()
    }

    // ─── Молния (зарядка) ────────────────────────────────────────
    val Flash: ImageVector by lazy {
        ImageVector.Builder(
            name = "LumyFlash", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(13f, 2f)
                lineTo(4.5f, 13f)
                lineTo(11f, 13f)
                lineTo(10f, 22f)
                lineTo(19.5f, 10f)
                lineTo(13f, 10f)
                close()
            }
        }.build()
    }

    // ─── Книга (FAQ) ─────────────────────────────────────────────
    val Book: ImageVector by lazy {
        ImageVector.Builder(
            name = "LumyBook", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 6f)
                quadTo(7.5f, 3.5f, 12f, 6f)
                quadTo(16.5f, 3.5f, 21f, 6f)
                lineTo(21f, 19f)
                quadTo(16.5f, 16.5f, 12f, 19f)
                quadTo(7.5f, 16.5f, 3f, 19f)
                close()
                moveTo(12f, 6f); lineTo(12f, 19f)
            }
        }.build()
    }

    // ─── Вопросительный знак ─────────────────────────────────────
    val Question: ImageVector by lazy {
        ImageVector.Builder(
            name = "LumyQuestion", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8f, 8.5f)
                quadTo(8f, 4.5f, 12f, 4.5f)
                quadTo(16f, 4.5f, 16f, 8.5f)
                quadTo(16f, 12f, 12f, 13.5f)
                lineTo(12f, 16f)
                moveTo(12f, 19f); lineTo(12f, 19.1f)
            }
        }.build()
    }
}