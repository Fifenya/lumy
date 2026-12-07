package com.lumy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumy.data.ActiveModel

@Composable
fun ModelPicker(
    selected: ActiveModel,
    microReady: Boolean,
    proReady: Boolean,
    onSelect: (ActiveModel) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(LumyColors.Panel)
            .border(1.dp, LumyColors.Line, RoundedCornerShape(14.dp))
            .padding(3.dp)
    ) {
        ModelTab(
            label = "Micro",
            active = selected == ActiveModel.Micro,
            enabled = true,
            onClick = { onSelect(ActiveModel.Micro) }
        )
        ModelTab(
            label = "Pro",
            active = selected == ActiveModel.Pro,
            enabled = proReady,
            onClick = { if (proReady) onSelect(ActiveModel.Pro) }
        )
    }
}

@Composable
private fun ModelTab(
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val textColor = when {
        active -> LumyColors.Bg
        enabled -> LumyColors.Dim
        else -> LumyColors.Dim.copy(alpha = 0.4f)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(11.dp))
            .then(
                if (active) Modifier.background(LumyColors.AccentGradient) else Modifier
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}