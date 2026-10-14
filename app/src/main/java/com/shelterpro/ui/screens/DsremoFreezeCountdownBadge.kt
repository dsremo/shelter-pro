package com.shelterpro.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.shelterpro.admin.DsremoAutoFreezeReceiver
import kotlinx.coroutines.delay

/**
 * Renders a "Re-freeze in 23m" or "in 4h 12m" chip next to a thawed app's
 * label if there's an auto-freeze timer pending for it. Hidden otherwise.
 * Refreshes every 30s.
 */
@Composable
fun DsremoFreezeCountdownBadge(packageName: String) {
    val context = LocalContext.current
    var freezeAt by remember(packageName) {
        mutableLongStateOf(DsremoAutoFreezeReceiver.getScheduledFreezeAt(context, packageName))
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(packageName) {
        while (true) {
            freezeAt = DsremoAutoFreezeReceiver.getScheduledFreezeAt(context, packageName)
            now = System.currentTimeMillis()
            delay(30_000L)
        }
    }
    val remaining = freezeAt - now
    if (freezeAt <= 0L || remaining <= 0L) return

    val label = formatRemaining(remaining)
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = Color(0xFFFF9800).copy(0.18f)
    ) {
        Text(
            "⏱ $label",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFF9800),
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

private fun formatRemaining(millis: Long): String {
    val totalMin = (millis / 60_000L).toInt()
    if (totalMin < 1) return "<1m"
    if (totalMin < 60) return "${totalMin}m"
    val h = totalMin / 60
    val m = totalMin % 60
    return if (m == 0) "${h}h" else "${h}h ${m}m"
}
