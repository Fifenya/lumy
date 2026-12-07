package com.lumy.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Все анимации — на rememberInfiniteTransition и animate*AsState.
 * Никакой библиотечной магии.
 */

/** Искра вращается. Когда active — быстрее. */
@Composable
fun AnimatedSpark(
    modifier: Modifier = Modifier,
    tint: Color = LumyColors.Bg,
    active: Boolean = false
) {
    val transition = rememberInfiniteTransition(label = "spark")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (active) 1400 else 5000,
                easing = LinearEasing
            )
        ),
        label = "rotation"
    )
    Icon(
        imageVector = LumyIcons.Spark,
        contentDescription = null,
        tint = tint,
        modifier = modifier.graphicsLayer { rotationZ = rotation }
    )
}

/** Мигающий курсор — альтернатива символу ▍ */
@Composable
fun PulsingCursor(
    color: Color = LumyColors.AccentEnd,
    width: Dp = 2.dp,
    height: Dp = 16.dp
) {
    val transition = rememberInfiniteTransition(label = "cursor")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(650, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(1.dp))
            .background(color.copy(alpha = alpha))
    )
}

/** Шеврон поворачивается при раскрытии. */
@Composable
fun AnimatedChevron(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LumyColors.Dim
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220),
        label = "chevron"
    )
    Icon(
        imageVector = LumyIcons.Chevron,
        contentDescription = null,
        tint = tint,
        modifier = modifier.graphicsLayer { rotationZ = rotation }
    )
}

/** Ползунки «дышат» — индикатор активного обучения. */
@Composable
fun AnimatedTune(
    modifier: Modifier = Modifier,
    tint: Color = LumyColors.Text,
    active: Boolean = false
) {
    if (!active) {
        Icon(
            imageVector = LumyIcons.Tune,
            contentDescription = null,
            tint = tint,
            modifier = modifier
        )
        return
    }
    val transition = rememberInfiniteTransition(label = "tune")
    val scale by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    Icon(
        imageVector = LumyIcons.Tune,
        contentDescription = null,
        tint = tint,
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    )
}

/** Пульсирующая точка — статус «RUN» в панели обучения. */
@Composable
fun PulseDot(
    color: Color = LumyColors.AccentEnd,
    size: Dp = 8.dp
) {
    val transition = rememberInfiniteTransition(label = "dot")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(size / 2))
                .background(color.copy(alpha = alpha))
        )
    }
}

/** Тонкая вращающаяся дуга — заглушка загрузки. */
@Composable
fun RotatingLoader(
    modifier: Modifier = Modifier,
    tint: Color = LumyColors.AccentEnd,
    size: Dp = 18.dp
) {
    val transition = rememberInfiniteTransition(label = "loader")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing)
        ),
        label = "rotation"
    )
    Icon(
        imageVector = LumyIcons.Spark,
        contentDescription = null,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = rotation }
    )
}

/** Обёртка для кастомной иконки с плавным появлением/исчезновением. */
@Composable
fun FadedIcon(
    icon: ImageVector,
    visible: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LumyColors.Text
) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(200),
        label = "faded"
    )
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint.copy(alpha = alpha),
        modifier = modifier
    )
}