package com.localstream.server.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A label with a control after it. When the row is narrower than [stackBelow] (scaled up
 * for large system fonts), the control moves to its own line instead of squeezing the
 * label or being pushed off screen. [control] receives `true` when stacked.
 */
@Composable
fun LabelWithControl(
    stackBelow: Dp,
    label: @Composable () -> Unit,
    control: @Composable (stacked: Boolean) -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth < stackBelow * fontScale) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                label()
                Box(modifier = Modifier.align(Alignment.End)) { control(true) }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) { label() }
                control(false)
            }
        }
    }
}

/** A small status tag that always stays on one line. */
@Composable
fun StatusTag(text: String, active: Boolean) {
    val color = if (active) Color(0xFF00C853) else Color.Gray
    Text(
        text = text,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    )
}
