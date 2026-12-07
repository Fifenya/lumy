package com.lumy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val TABS = listOf("💬" to "Чат", "🗃" to "Память", "🔌" to "Проекты", "📊" to "Статистика", "🤝" to "Помощь")

@Composable
fun AppRoot(
    hasFileAccess: Boolean,
    chatOnlyEdition: Boolean,
    onRequestAccess: () -> Unit
) {
    var tab by remember { mutableStateOf(0) }
    val invite by InviteInbox.link.collectAsState()
    LaunchedEffect(invite) { if (invite != null) tab = 4 }
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Column(Modifier.fillMaxSize().background(LumyColors.Bg)) {
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .then(if (imeOpen) Modifier else Modifier.consumeWindowInsets(WindowInsets.navigationBars))
        ) {
            when (tab) {
                0 -> ChatScreen(hasFileAccess, chatOnlyEdition, onRequestAccess)
                1 -> MemoryScreen()
                2 -> ProjectsScreen()
                3 -> StatsScreen()
                else -> HelpScreen()
            }
        }
        if (!imeOpen) {
            Row(
                Modifier.fillMaxWidth().background(LumyColors.Panel).windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                TABS.forEachIndexed { i, (icon, label) ->
                    Column(
                        Modifier.weight(1f).clickable { tab = i }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(icon, fontSize = 18.sp)
                        Text(
                            label, fontSize = 10.sp,
                            color = if (tab == i) LumyColors.AccentStart else LumyColors.Dim
                        )
                    }
                }
            }
        }
    }
}
