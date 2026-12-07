package com.lumy.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Иконки для навигации и действий, v0.4. Тот же стиль, что и в LumyIcons:
 * контур 1.8, круглые окончания, сетка 24×24, без эмодзи и Material Icons.
 * Использование то же: LumyIcons.Chat, LumyIcons.Plus и т.д.
 */
private fun line(name: String, w: Float = 1.8f, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = w,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block
        )
    }.build()

private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, true, false, cx + r, cy)
    arcTo(r, r, 0f, true, false, cx - r, cy)
    close()
}

private object Cache {
    val chat by lazy {
        line("LumyChat") {
            moveTo(5f, 5f); lineTo(19f, 5f); quadTo(21f, 5f, 21f, 7f); lineTo(21f, 14f)
            quadTo(21f, 16f, 19f, 16f); lineTo(11f, 16f); lineTo(7f, 20f); lineTo(7f, 16f)
            lineTo(5f, 16f); quadTo(3f, 16f, 3f, 14f); lineTo(3f, 7f); quadTo(3f, 5f, 5f, 5f); close()
        }
    }
    val archive by lazy {
        line("LumyArchive") {
            moveTo(3f, 5f); lineTo(21f, 5f); lineTo(21f, 9f); lineTo(3f, 9f); close()
            moveTo(4.5f, 9f); lineTo(4.5f, 18f); quadTo(4.5f, 19.5f, 6f, 19.5f)
            lineTo(18f, 19.5f); quadTo(19.5f, 19.5f, 19.5f, 18f); lineTo(19.5f, 9f)
            moveTo(10f, 13f); lineTo(14f, 13f)
        }
    }
    val network by lazy {
        line("LumyNetwork") {
            circle(6f, 12f, 2.6f); circle(18f, 6f, 2.6f); circle(18f, 18f, 2.6f)
            moveTo(8.4f, 10.9f); lineTo(15.6f, 7.1f)
            moveTo(8.4f, 13.1f); lineTo(15.6f, 16.9f)
        }
    }
    val chart by lazy {
        line("LumyChart", 2.2f) {
            moveTo(5f, 19f); lineTo(5f, 13f)
            moveTo(12f, 19f); lineTo(12f, 5f)
            moveTo(19f, 19f); lineTo(19f, 10f)
        }
    }
    val users by lazy {
        line("LumyUsers") {
            circle(9f, 8f, 3f)
            moveTo(3.5f, 19f); quadTo(3.5f, 13.5f, 9f, 13.5f); quadTo(14.5f, 13.5f, 14.5f, 19f)
            moveTo(15.5f, 5.3f); quadTo(18.5f, 5.5f, 18.5f, 8.5f); quadTo(18.5f, 11f, 16f, 11.5f)
            moveTo(16.5f, 13.7f); quadTo(20.5f, 14f, 20.5f, 19f)
        }
    }
    val plus by lazy { line("LumyPlus", 2f) { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) } }
    val check by lazy { line("LumyCheck", 2f) { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) } }
    val back by lazy { line("LumyBack", 2f) { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) } }
    val pencil by lazy {
        line("LumyPencil") {
            moveTo(4f, 20f); lineTo(4f, 16f); lineTo(15.5f, 4.5f); lineTo(19.5f, 8.5f); lineTo(8f, 20f); close()
            moveTo(13f, 7f); lineTo(17f, 11f)
        }
    }
    val trash by lazy {
        line("LumyTrash") {
            moveTo(4.5f, 7f); lineTo(19.5f, 7f)
            moveTo(9f, 7f); lineTo(9f, 4.5f); lineTo(15f, 4.5f); lineTo(15f, 7f)
            moveTo(6.5f, 7f); lineTo(7.5f, 19.5f); lineTo(16.5f, 19.5f); lineTo(17.5f, 7f)
        }
    }
    val pin by lazy {
        line("LumyPin") {
            moveTo(9f, 4f); lineTo(15f, 4f); lineTo(14.2f, 10f); lineTo(17f, 13f); lineTo(7f, 13f)
            lineTo(9.8f, 10f); close()
            moveTo(12f, 13f); lineTo(12f, 20f)
        }
    }
    val copy by lazy {
        line("LumyCopy") {
            moveTo(9f, 9f); lineTo(19f, 9f); lineTo(19f, 19f); lineTo(9f, 19f); close()
            moveTo(15f, 9f); lineTo(15f, 5f); lineTo(5f, 5f); lineTo(5f, 15f); lineTo(9f, 15f)
        }
    }
    val eye by lazy {
        line("LumyEye") {
            moveTo(2.5f, 12f); quadTo(12f, 2.5f, 21.5f, 12f); quadTo(12f, 21.5f, 2.5f, 12f); close()
            circle(12f, 12f, 2.8f)
        }
    }
    val key by lazy {
        line("LumyKey") {
            circle(8f, 15f, 3.5f)
            moveTo(10.5f, 12.5f); lineTo(20f, 3f)
            moveTo(16f, 7f); lineTo(18.5f, 9.5f)
        }
    }
    val power by lazy {
        line("LumyPower", 2f) {
            moveTo(12f, 3f); lineTo(12f, 11f)
            moveTo(6.5f, 6.8f); quadTo(3.5f, 9.5f, 4.2f, 14f); quadTo(5.5f, 20f, 12f, 20f)
            quadTo(18.5f, 20f, 19.8f, 14f); quadTo(20.5f, 9.5f, 17.5f, 6.8f)
        }
    }
}

val LumyIcons.Chat: ImageVector get() = Cache.chat
val LumyIcons.Archive: ImageVector get() = Cache.archive
val LumyIcons.Network: ImageVector get() = Cache.network
val LumyIcons.Chart: ImageVector get() = Cache.chart
val LumyIcons.Users: ImageVector get() = Cache.users
val LumyIcons.Plus: ImageVector get() = Cache.plus
val LumyIcons.Check: ImageVector get() = Cache.check
val LumyIcons.Back: ImageVector get() = Cache.back
val LumyIcons.Pencil: ImageVector get() = Cache.pencil
val LumyIcons.Trash: ImageVector get() = Cache.trash
val LumyIcons.Pin: ImageVector get() = Cache.pin
val LumyIcons.Copy: ImageVector get() = Cache.copy
val LumyIcons.Eye: ImageVector get() = Cache.eye
val LumyIcons.Key: ImageVector get() = Cache.key
val LumyIcons.Power: ImageVector get() = Cache.power
