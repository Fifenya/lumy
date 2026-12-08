package com.lumy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity

@Composable
fun AppRoot(
    hasFileAccess: Boolean,
    chatOnlyEdition: Boolean,
    onRequestAccess: () -> Unit
) {
    val items = listOf(
        NavItem(LumyIcons.Chat, "Чат"),
        NavItem(LumyIcons.Archive, "Память"),
        NavItem(LumyIcons.Network, "Проекты"),
        NavItem(LumyIcons.Chart, "Статы"),
        NavItem(LumyIcons.Users, "Помощь")
    )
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
            ApiStatusBar { tab = 2 }
            KNavBar(items, tab) { tab = it }
        }
    }
}
