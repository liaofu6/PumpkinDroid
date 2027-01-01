package app.pumpkindroid.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pumpkindroid.data.Loc
import app.pumpkindroid.data.Status

fun statusColor(status: Status): Color = when (status) {
    Status.Running -> RunningGreen
    Status.Starting, Status.Stopping -> WarnAmber
    Status.Crashed -> DangerRed
    Status.Stopped -> Color(0xFF8A8178)
}

fun statusLabel(status: Status): String = when (status) {
    Status.Running -> Loc.t("status.running")
    Status.Starting -> Loc.t("status.starting")
    Status.Stopping -> Loc.t("status.stopping")
    Status.Crashed -> Loc.t("status.crashed")
    Status.Stopped -> Loc.t("status.stopped")
}

@Composable
fun StatusDot(status: Status) {
    val pulsing = status == Status.Starting || status == Status.Stopping
    val alpha = if (pulsing) {
        val transition = rememberInfiniteTransition(label = "pulse")
        val value by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "pulseAlpha",
        )
        value
    } else {
        1f
    }
    Box(
        Modifier
            .size(9.dp)
            .alpha(alpha)
            .clip(CutCornerShape(topEnd = 3.dp, bottomStart = 3.dp))
            .background(statusColor(status))
    )
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val backdrop = LocalBackdrop.current
    val glass = LocalGlass.current
    val shape = CutCornerShape(
        topStart = 0.dp,
        topEnd = if (glass) 20.dp else 13.dp,
        bottomEnd = 0.dp,
        bottomStart = if (glass) 20.dp else 13.dp,
    )
    val containerAlpha = when {
        glass -> 0.55f
        backdrop -> 0.90f
        else -> 1f
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (glass) {
                    if (MaterialTheme.colorScheme.surface.luminance() > 0.55f) {
                        Color.White.copy(alpha = 0.75f)
                    } else {
                        Color.White.copy(alpha = 0.16f)
                    }
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                },
                shape = shape,
            ),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = containerAlpha)
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            // 终末地式小黄条：每张卡片左上角的技术标识
            Box(
                Modifier
                    .width(22.dp)
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
fun LabeledValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun KeyValueRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

fun formatMb(value: Int): String = if (value >= 1024) {
    String.format("%.1f GB", value / 1024f)
} else {
    "$value MB"
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format("%.1f GB", bytes / (1024f * 1024f * 1024f))
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024f)
    else -> "$bytes B"
}

fun formatUptime(startedAt: Long): String {
    if (startedAt <= 0L) return "--"
    val seconds = ((System.currentTimeMillis() - startedAt) / 1000).coerceAtLeast(0)
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m ${secs}s"
}
