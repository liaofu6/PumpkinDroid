package app.pumpkindroid.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pumpkindroid.data.EngineKind
import app.pumpkindroid.data.RuntimeState
import app.pumpkindroid.data.ServerProfile
import app.pumpkindroid.engine.InstalledEngine
import app.pumpkindroid.engine.JavaState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerDetailScreen(
    profile: ServerProfile,
    state: RuntimeState,
    logs: List<String>,
    engineLabel: String,
    engines: List<InstalledEngine>,
    javaState: JavaState,
    host: String?,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onCommand: (String) -> Unit,
    onDelete: () -> Unit,
    onSave: (ServerProfile) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val address = if (host != null) "$host:${profile.port}" else "手机未连接 Wi-Fi"
    var showEdit by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(profile.name, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = "删除")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (LocalBackdrop.current) {
                        Color.Transparent
                    } else {
                        MaterialTheme.colorScheme.background
                    },
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(state.status)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                statusLabel(state.status),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "引擎 $engineLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.isActive) {
                                OutlinedButton(onClick = onRestart, enabled = state.status == app.pumpkindroid.data.Status.Running) {
                                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Button(onClick = onStop) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("停止")
                                }
                            } else {
                                Button(onClick = onStart) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("启动")
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(12.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "连接地址",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                address,
                                style = MaterialTheme.typography.bodyLarge,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        IconButton(onClick = { clipboard.setText(AnnotatedString(address)) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "复制地址")
                        }
                    }

                    if (state.isActive) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            LabeledValue("在线", "${state.players}/${state.maxPlayers.coerceAtLeast(profile.maxPlayers)}")
                            LabeledValue("内存", if (state.memoryMb > 0) formatMb(state.memoryMb) else "--")
                            LabeledValue("时长", formatUptime(state.startedAt))
                            LabeledValue("PID", if (state.pid > 0) "${state.pid}" else "--")
                        }
                    }
                }
            }

            item {
                ConsoleCard(
                    logs = logs,
                    enabled = state.isActive,
                    onCommand = onCommand,
                )
            }

            item {
                SectionCard {
                    Text("服务器参数", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    KeyValueRow("引擎", if (profile.engineKind == EngineKind.Java) "Java 原版" else "Pumpkin (Rust)")
                    KeyValueRow("Java 端口", "${profile.port}")
                    KeyValueRow("最大玩家", "${profile.maxPlayers}")
                    KeyValueRow("视距", "${profile.viewDistance} 区块")
                    KeyValueRow("正版验证", if (profile.onlineMode) "开启" else "关闭（离线）")
                    KeyValueRow("崩溃自动重启", if (profile.autoRestart) "开启" else "关闭")
                    KeyValueRow("MOTD", profile.motd)
                    KeyValueRow("内存上限", formatMb(profile.memoryLimitMb))
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text(
                        "修改后写入 pumpkin.toml，重启服务器生效。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(onClick = { showEdit = true }) {
                        Text("编辑参数")
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showEdit) {
        EditServerDialog(
            profile = profile,
            engines = engines,
            javaState = javaState,
            isRunning = state.isActive,
            onDismiss = { showEdit = false },
            onSave = {
                showEdit = false
                onSave(it)
            },
        )
    }
}

@Composable
private fun ConsoleCard(
    logs: List<String>,
    enabled: Boolean,
    onCommand: (String) -> Unit,
) {
    var command by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.scrollToItem(logs.size - 1)
        }
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B0A09)),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "控制台",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFFE8DED3),
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${logs.size} 行",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF7C7268),
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(Color(0xFF111010), RoundedCornerShape(10.dp))
            ) {
                if (logs.isEmpty()) {
                    Text(
                        "启动服务器后，日志会显示在这里。",
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF6E655C),
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        items(logs) { line ->
                            Text(
                                line,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                ),
                                color = lineColor(line),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QUICK_COMMANDS.forEach { quick ->
                    AssistChip(
                        onClick = { onCommand(quick) },
                        enabled = enabled,
                        label = { Text(quick, fontFamily = FontFamily.Monospace) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    placeholder = { Text("输入命令，如 list") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (command.isNotBlank()) {
                            onCommand(command.trim())
                            command = ""
                        }
                    }),
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    enabled = enabled && command.isNotBlank(),
                    onClick = {
                        onCommand(command.trim())
                        command = ""
                    },
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = "发送", tint = PumpkinOrange)
                }
            }
        }
    }
}

private fun lineColor(line: String): Color = when {
    line.startsWith("✖") || line.startsWith("⚠") -> Color(0xFFF87171)
    line.startsWith("▶") || line.startsWith("■") || line.startsWith("↻") -> Color(0xFFFBBF24)
    line.startsWith(">") || line.startsWith("ℹ") -> Color(0xFF93C5FD)
    line.contains("ERROR", ignoreCase = true) || line.contains("WARN", ignoreCase = true) -> Color(0xFFFCA5A5)
    else -> Color(0xFFD6CCC0)
}

private val QUICK_COMMANDS = listOf(
    "list",
    "save-all",
    "whitelist on",
    "whitelist off",
    "time set day",
    "weather clear",
)

@Composable
private fun EditServerDialog(
    profile: ServerProfile,
    engines: List<InstalledEngine>,
    javaState: JavaState,
    isRunning: Boolean,
    onDismiss: () -> Unit,
    onSave: (ServerProfile) -> Unit,
) {
    var name by rememberSaveable(profile.id) { mutableStateOf(profile.name) }
    var port by rememberSaveable(profile.id) { mutableStateOf(profile.port.toString()) }
    var players by rememberSaveable(profile.id) { mutableStateOf(profile.maxPlayers.toString()) }
    var motd by rememberSaveable(profile.id) { mutableStateOf(profile.motd) }
    var viewDistance by rememberSaveable(profile.id) { mutableStateOf(profile.viewDistance.toString()) }
    var memory by rememberSaveable(profile.id) { mutableStateOf(profile.memoryLimitMb.toString()) }
    var onlineMode by rememberSaveable(profile.id) { mutableStateOf(profile.onlineMode) }
    var autoRestart by rememberSaveable(profile.id) { mutableStateOf(profile.autoRestart) }
    var engineId by rememberSaveable(profile.id) { mutableStateOf(profile.engineId) }
    var kind by rememberSaveable(profile.id) { mutableStateOf(profile.engineKind) }
    var jarId by rememberSaveable(profile.id) { mutableStateOf(profile.javaJar) }

    val portValue = port.toIntOrNull()
    val portError = portValue == null || portValue !in 1024..65535

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑参数") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit).take(5) },
                    label = { Text("Java 端口") },
                    singleLine = true,
                    isError = portError,
                    supportingText = {
                        Text(if (portError) "请输入 1024-65535 之间的端口" else "同一 Wi-Fi 下用「地址:端口」加入")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = players,
                    onValueChange = { players = it.filter(Char::isDigit).take(3) },
                    label = { Text("最大玩家数") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = viewDistance,
                    onValueChange = { viewDistance = it.filter(Char::isDigit).take(2) },
                    label = { Text("视距 (区块)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = memory,
                    onValueChange = { memory = it.filter(Char::isDigit).take(4) },
                    label = { Text("内存监控上限 (MB)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = motd,
                    onValueChange = { motd = it.take(40) },
                    label = { Text("MOTD") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ToggleRow(
                    title = "正版验证",
                    subtitle = if (onlineMode) "只有正版账号能进" else "离线模式，名字可被冒充",
                    checked = onlineMode,
                    onCheckedChange = { onlineMode = it },
                )
                ToggleRow(
                    title = "崩溃自动重启",
                    subtitle = "5 分钟内最多 3 次",
                    checked = autoRestart,
                    onCheckedChange = { autoRestart = it },
                )
                Text(
                    "引擎类型",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == EngineKind.Pumpkin,
                        onClick = { kind = EngineKind.Pumpkin },
                        label = { Text("Pumpkin (Rust)") },
                    )
                    FilterChip(
                        selected = kind == EngineKind.Java,
                        onClick = { kind = EngineKind.Java },
                        label = { Text("Java 原版") },
                    )
                }
                when (kind) {
                    EngineKind.Pumpkin -> {
                        if (engines.isEmpty()) {
                            Text(
                                "没有可用的 Pumpkin 引擎，请先去「引擎」页下载。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            engines.forEach { engine ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { engineId = engine.id },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = engineId == engine.id,
                                        onClick = { engineId = engine.id },
                                    )
                                    Column {
                                        Text(
                                            engine.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            "${engine.channel.ifBlank { "自定义" }} · ${formatSize(engine.sizeBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    EngineKind.Java -> {
                        if (!javaState.jreReady) {
                            Text(
                                "尚未安装 Java 运行时，请先去「引擎」页下载安装。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (javaState.installedJars.isEmpty()) {
                            Text(
                                "还没有下载原版服务端 jar。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            javaState.installedJars.forEach { jar ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { jarId = jar.id },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = jarId == jar.id,
                                        onClick = { jarId = jar.id },
                                    )
                                    Column {
                                        Text(
                                            "原版 ${jar.id}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            formatSize(jar.sizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (isRunning) {
                    Text(
                        "服务器正在运行，保存后重启才会生效。",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarnAmber,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !portError,
                onClick = {
                    onSave(
                        profile.copy(
                            name = name.trim().ifBlank { profile.name },
                            port = portValue ?: profile.port,
                            maxPlayers = (players.toIntOrNull() ?: profile.maxPlayers).coerceIn(1, 200),
                            motd = motd.ifBlank { profile.motd },
                            viewDistance = (viewDistance.toIntOrNull() ?: profile.viewDistance).coerceIn(2, 16),
                            memoryLimitMb = memory.toIntOrNull() ?: profile.memoryLimitMb,
                            onlineMode = onlineMode,
                            autoRestart = autoRestart,
                            engineId = engineId,
                            engineKind = kind,
                            javaJar = jarId,
                        )
                    )
                },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
