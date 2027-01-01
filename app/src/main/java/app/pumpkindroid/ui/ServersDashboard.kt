package app.pumpkindroid.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pumpkindroid.data.Loc
import app.pumpkindroid.data.RuntimeState
import app.pumpkindroid.data.ServerProfile
import app.pumpkindroid.data.Status
import app.pumpkindroid.engine.EngineState

private val LabelStyle = androidx.compose.ui.text.TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 10.sp,
    letterSpacing = 1.2.sp,
)

/**
 * 主页仪表盘：顶部是整机概览，下面每台服务器一张监控面板，
 * 用等宽数字和分段刻度做出控制台的感觉，避免花哨渐变。
 */
@Composable
fun ServersDashboard(
    profiles: List<ServerProfile>,
    states: Map<String, RuntimeState>,
    engineState: EngineState,
    host: String?,
    updateVersion: String?,
    deviceMemoryMb: Int,
    onOpen: (String) -> Unit,
    onStart: (String) -> Unit,
    onStop: (String) -> Unit,
    onCreate: () -> Unit,
    onGoEngine: () -> Unit,
    onGoUpdate: () -> Unit,
) {
    val running = profiles.filter { states[it.id]?.isActive == true }
    val totalPlayers = running.sumOf { states[it.id]?.players ?: 0 }
    val totalMemory = running.sumOf { states[it.id]?.memoryMb ?: 0 }
    val totalLimit = running.sumOf { it.memoryLimitMb }.coerceAtLeast(1)
    val averageCpu = if (running.isEmpty()) 0f
    else running.sumOf { (states[it.id]?.cpuPercent ?: 0f).toDouble() }.toFloat() / running.size

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HazardStrip(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(46.dp).height(8.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "// PD-01 TERMINAL",
                        style = LabelStyle,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "PumpkinDroid",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp,
                        )
                        Text(
                            text = Loc.t("dash.subtitle"),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    RunningBadge(running.size, profiles.size)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (host != null) Loc.t("servers.lanAddress", host)
                    else Loc.t("servers.noWifi"),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(
                        label = Loc.t("dash.running"),
                        value = "${running.size}/${profiles.size}",
                        ratio = if (profiles.isEmpty()) 0f else running.size.toFloat() / profiles.size,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = Loc.t("dash.players"),
                        value = "$totalPlayers",
                        ratio = if (totalLimit == 0) 0f else (totalPlayers.toFloat() / 60f).coerceIn(0f, 1f),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(
                        label = Loc.t("dash.ram"),
                        value = "${formatMb(totalMemory)} / ${formatMb(deviceMemoryMb)}",
                        ratio = if (deviceMemoryMb <= 0) 0f
                        else (totalMemory.toFloat() / deviceMemoryMb).coerceIn(0f, 1f),
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = Loc.t("dash.cpu"),
                        value = String.format("%.0f%%", averageCpu),
                        ratio = (averageCpu / 100f).coerceIn(0f, 1f),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (updateVersion != null) {
            item {
                Card(
                    shape = CutCornerShape(topStart = 0.dp, topEnd = 12.dp, bottomEnd = 0.dp, bottomStart = 12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                    ),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            Loc.t("servers.updateTitle", updateVersion),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(Loc.t("servers.updateBody"), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = onGoUpdate,
                            shape = CutCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomEnd = 0.dp, bottomStart = 8.dp),
                        ) { Text(Loc.t("servers.goUpdate")) }
                    }
                }
            }
        }

        if (engineState.installed.isEmpty()) {
            item {
                Card(
                    shape = CutCornerShape(topStart = 0.dp, topEnd = 12.dp, bottomEnd = 0.dp, bottomStart = 12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                    ),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            Loc.t("servers.needEngineTitle"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(Loc.t("servers.needEngineBody"), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = onGoEngine,
                            shape = CutCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomEnd = 0.dp, bottomStart = 8.dp),
                        ) { Text(Loc.t("servers.goEngine")) }
                    }
                }
            }
        }

        if (profiles.isEmpty()) {
            item {
                SectionCard {
                    Text(
                        Loc.t("servers.emptyTitle"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Loc.t("servers.emptyBody"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = onCreate,
                        shape = CutCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomEnd = 0.dp, bottomStart = 8.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(Loc.t("servers.new"))
                    }
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier.padding(start = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(11.dp)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        Loc.t("dash.fleet"),
                        style = LabelStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(profiles, key = { it.id }) { profile ->
                ServerPanel(
                    profile = profile,
                    state = states[profile.id] ?: RuntimeState(),
                    onOpen = { onOpen(profile.id) },
                    onStart = { onStart(profile.id) },
                    onStop = { onStop(profile.id) },
                )
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun RunningBadge(running: Int, total: Int) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = CutCornerShape(topStart = 0.dp, topEnd = 7.dp, bottomEnd = 0.dp, bottomStart = 7.dp)
    Row(
        Modifier
            .clip(shape)
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.55f), shape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CutCornerShape(topEnd = 2.dp, bottomStart = 2.dp))
                .background(if (running > 0) RunningGreen else MaterialTheme.colorScheme.outline)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "RUN $running/$total",
            style = LabelStyle,
            color = accent,
        )
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    ratio: Float,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = CutCornerShape(topStart = 0.dp, topEnd = 10.dp, bottomEnd = 0.dp, bottomStart = 10.dp)
    Column(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                shape,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(8.dp)
                    .height(2.dp)
                    .background(accent)
            )
            Spacer(Modifier.width(5.dp))
            Text(label, style = LabelStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Spacer(Modifier.height(8.dp))
        SegmentBar(
            ratio = ratio.coerceIn(0f, 1f),
            segments = 16,
            color = accent,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ServerPanel(
    profile: ServerProfile,
    state: RuntimeState,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val active = state.isActive
    val accent = MaterialTheme.colorScheme.primary
    val shape = CutCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomEnd = 0.dp, bottomStart = 16.dp)
    val buttonShape = CutCornerShape(topStart = 0.dp, topEnd = 7.dp, bottomEnd = 0.dp, bottomStart = 7.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (active) accent.copy(alpha = 0.07f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f)
            )
            .border(
                width = 1.dp,
                color = if (active) accent.copy(alpha = 0.75f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                shape = shape,
            )
            .clickable(onClick = onOpen)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusLed(state.status)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    profile.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    "${statusLabel(state.status).uppercase()} · ${Loc.t("servers.port", profile.port)}",
                    style = LabelStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (active) {
                OutlinedButton(
                    onClick = onStop,
                    shape = buttonShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(Loc.t("action.stop"))
                }
            } else {
                FilledTonalButton(
                    onClick = onStart,
                    shape = buttonShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(Loc.t("action.start"))
                }
            }
        }

        if (active) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricBlock(
                    label = Loc.t("dash.mem"),
                    value = "${state.memoryMb} MB",
                    detail = "/ ${formatMb(profile.memoryLimitMb)}",
                    ratio = state.memoryMb.toFloat() / profile.memoryLimitMb.coerceAtLeast(1),
                    modifier = Modifier.weight(1f),
                )
                MetricBlock(
                    label = Loc.t("dash.cpu"),
                    value = String.format("%.0f%%", state.cpuPercent),
                    detail = "",
                    ratio = state.cpuPercent / 100f,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricBlock(
                    label = Loc.t("dash.slots"),
                    value = "${state.players}/${if (state.maxPlayers > 0) state.maxPlayers else profile.maxPlayers}",
                    detail = state.version.ifBlank { "" },
                    ratio = state.players.toFloat() /
                        (if (state.maxPlayers > 0) state.maxPlayers else profile.maxPlayers)
                            .coerceAtLeast(1),
                    modifier = Modifier.weight(1f),
                )
                MetricBlock(
                    label = Loc.t("dash.uptime"),
                    value = formatUptime(state.startedAt),
                    detail = "",
                    ratio = null,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            MemoryTrend(
                history = state.memoryHistory,
                limitMb = profile.memoryLimitMb.coerceAtLeast(1),
                color = accent,
            )
        } else if (state.status == Status.Crashed) {
            Spacer(Modifier.height(8.dp))
            Text(
                state.error ?: Loc.t("servers.crashHint"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            Spacer(Modifier.height(8.dp))
            Text(
                Loc.t("dash.stopped"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MetricBlock(
    label: String,
    value: String,
    detail: String,
    ratio: Float?,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(modifier) {
        Text(label, style = LabelStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value,
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            if (detail.isNotBlank()) {
                Spacer(Modifier.width(4.dp))
                Text(
                    detail,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        if (ratio != null) {
            Spacer(Modifier.height(6.dp))
            SegmentBar(
                ratio = ratio.coerceIn(0f, 1f),
                segments = 12,
                color = accent,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 分段刻度条：一组小方块，比连续进度条更有仪表盘的感觉。 */
@Composable
private fun SegmentBar(
    ratio: Float,
    segments: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val filled = (ratio * segments).toInt().coerceIn(0, segments)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        repeat(segments) { index ->
            Box(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(CutCornerShape(topEnd = 1.dp, bottomStart = 1.dp))
                    .background(
                        if (index < filled) color
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                    )
            )
        }
    }
}

/** 最近 24 次内存采样的迷你柱状图。 */
@Composable
private fun MemoryTrend(history: List<Int>, limitMb: Int, color: Color) {
    val peak = maxOf(limitMb, history.maxOrNull() ?: 0).coerceAtLeast(1)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        val slots = 24
        val values = history.takeLast(slots)
        repeat(slots) { index ->
            val value = values.getOrNull(index) ?: 0
            val ratio = (value.toFloat() / peak).coerceIn(0f, 1f)
            Box(
                Modifier
                    .weight(1f)
                    .height((20.dp * ratio).coerceAtLeast(1.dp))
                    .clip(CutCornerShape(topEnd = 1.dp, bottomStart = 1.dp))
                    .background(
                        if (value > 0) color.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    )
            )
        }
    }
}

@Composable
private fun StatusLed(status: Status) {
    val color = statusColor(status)
    val shape = CutCornerShape(topStart = 0.dp, topEnd = 4.dp, bottomEnd = 0.dp, bottomStart = 4.dp)
    Box(
        Modifier
            .size(14.dp)
            .clip(shape)
            .background(color.copy(alpha = 0.22f))
            .border(1.dp, color.copy(alpha = 0.65f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CutCornerShape(topEnd = 2.dp, bottomStart = 2.dp))
                .background(color)
        )
    }
}

/** 斜向警示条：工业 HUD 的小标签，纯线条绘制。 */
@Composable
private fun HazardStrip(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 2.5.dp.toPx()
        val step = 8.dp.toPx()
        var x = -size.height
        while (x < size.width) {
            drawLine(
                color = color,
                start = Offset(x, size.height),
                end = Offset(x + size.height, 0f),
                strokeWidth = stroke,
            )
            x += step
        }
    }
}
