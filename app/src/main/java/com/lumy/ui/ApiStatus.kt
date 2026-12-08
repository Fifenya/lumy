package com.lumy.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumy.server.LumyServer
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Тонкая строка состояния API над нижней навигацией.
 *   серая точка — сервер выключен
 *   бирюзовая   — работает, ждёт запросов
 *   мигающая    — прямо сейчас обрабатывает запрос
 *   красная     — последний запрос отклонён (неверный ключ)
 * Нажатие открывает вкладку «Проекты».
 */
@Composable
fun ApiStatusBar(onClick: () -> Unit) {
    val server by LumyServer.status.collectAsState()
    val act by LumyServer.activity.collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(3000); now = System.currentTimeMillis() } }

    val busy = server.running && act.active > 0
    val recentFail = act.lastFailed && act.lastAt != 0L && now - act.lastAt < 60_000
    val color = when {
        !server.running -> LumyColors.Dim
        recentFail -> Ds.Danger
        busy -> LumyColors.AccentStart
        else -> LumyColors.AccentEnd
    }
    val pulse by rememberInfiniteTransition(label = "api").animateFloat(
        initialValue = 0.3f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "pulse"
    )

    val addr = server.urls.lastOrNull()?.removePrefix("http://")?.removeSuffix("/v1").orEmpty()
    val last = if (act.lastAt == 0L) "запросов ещё не было"
    else "последний ${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(act.lastAt))}" +
            (if (act.lastProject.isNotEmpty()) " · ${act.lastProject}" else "")
    val text = when {
        !server.running -> if (server.error.isNotEmpty()) "API не запустился: ${server.error}" else "API выключен"
        busy -> "API · обрабатываю запросов: ${act.active}"
        else -> "API работает · $addr · $last"
    }

    Row(
        Modifier.fillMaxWidth().background(LumyColors.Bg).clickable { onClick() }
            .padding(horizontal = Ds.Edge, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.layout.Box(Modifier.alpha(if (busy) pulse else 1f)) { KStatusDot(color, 8.dp) }
        Spacer(Modifier.width(8.dp))
        Text(
            text, color = LumyColors.Dim, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        if (server.running) {
            Spacer(Modifier.width(8.dp))
            Text("всего ${act.total}", color = LumyColors.Dim, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false)
        }
    }
}
