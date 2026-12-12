package app.pumpkindroid.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pumpkindroid.PumpkinApp
import app.pumpkindroid.data.EngineKind
import app.pumpkindroid.data.RuntimeState
import app.pumpkindroid.data.ServerProfile
import app.pumpkindroid.data.Status
import app.pumpkindroid.engine.EngineState
import app.pumpkindroid.engine.InstalledEngine
import app.pumpkindroid.engine.JavaState
import app.pumpkindroid.net.NetInfo

@Composable
fun App() {
    val context = LocalContext.current
    val app = context.applicationContext as PumpkinApp

    val profiles by app.servers.profiles.collectAsStateWithLifecycle()
    val states by app.servers.states.collectAsStateWithLifecycle()
    val logs by app.servers.logs.collectAsStateWithLifecycle()
    val notice by app.servers.notice.collectAsStateWithLifecycle()
    val engineState by app.engine.state.collectAsStateWithLifecycle()
    val javaState by app.java.state.collectAsStateWithLifecycle()
    val appearance by app.appearance.state.collectAsStateWithLifecycle()
    val update by app.updates.state.collectAsStateWithLifecycle()
    val sourceMode by app.sources.mode.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openedId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ServerProfile?>(null) }
    val host = remember { NetInfo.localIpv4() }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        notice?.let {
            snackbar.showSnackbar(it)
            app.servers.clearNotice()
        }
    }
    BackHandler(enabled = openedId != null) { openedId = null }

    Box(Modifier.fillMaxSize()) {
        AppBackground(
            imageUri = appearance.backgroundImage,
            videoUri = appearance.backgroundVideo,
            scrimAlpha = appearance.scrimAlpha,
            fallback = MaterialTheme.colorScheme.background,
        )
        CompositionLocalProvider(LocalBackdrop provides appearance.hasBackdrop) {
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    if (openedId == null) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface.copy(
                                alpha = if (appearance.hasBackdrop) 0.92f else 1f
                            ),
                        ) {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
                        label = { Text("服务器") },
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Icon(Icons.Rounded.Memory, contentDescription = null) },
                        label = { Text("引擎") },
                    )
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        icon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                        label = { Text("设备") },
                    )
                    NavigationBarItem(
                        selected = tab == 3,
                        onClick = { tab = 3 },
                        icon = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                        label = { Text("设置") },
                    )
                }
            }
        },
        floatingActionButton = {
            if (openedId == null && tab == 0) {
                ExtendedFloatingActionButton(
                    onClick = { showCreate = true },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("新建服务器") },
                )
            }
        },
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            val opened = profiles.firstOrNull { it.id == openedId }
            when {
                opened != null -> ServerDetailScreen(
                    profile = opened,
                    state = states[opened.id] ?: RuntimeState(),
                    logs = logs[opened.id].orEmpty(),
                    engines = engineState.installed,
                    javaState = javaState,
                    engineLabel = if (opened.engineKind == EngineKind.Java) {
                        "原版 ${opened.javaJar ?: "未选择"}"
                    } else {
                        engineState.installed.firstOrNull { it.id == opened.engineId }?.label ?: "未安装"
                    },
                    host = host,
                    onBack = { openedId = null },
                    onStart = { app.servers.start(opened.id) },
                    onStop = { app.servers.stop(opened.id) },
                    onRestart = { app.servers.restart(opened.id) },
                    onCommand = { app.servers.sendCommand(opened.id, it) },
                    onDelete = { pendingDelete = opened },
                    onSave = { updated -> app.servers.update(updated) },
                )
                tab == 0 -> ServersScreen(
                    profiles = profiles,
                    states = states,
                    engineState = engineState,
                    host = host,
                    updateVersion = if (update.available) update.latestVersion else null,
                    onOpen = { openedId = it },
                    onStart = { app.servers.start(it) },
                    onStop = { app.servers.stop(it) },
                    onCreate = { showCreate = true },
                    onGoEngine = { tab = 1 },
                    onGoUpdate = { tab = 3 },
                )
                tab == 1 -> EngineScreen(
                    state = engineState,
                    javaState = javaState,
                    supported = app.engine.supported,
                    onRefresh = {
                        app.engine.refresh()
                        app.java.refreshVersions()
                    },
                    onDownload = { app.engine.download(it) },
                    onDelete = { app.engine.delete(it) },
                    onDownloadJre = { app.java.downloadJre() },
                    onDeleteJre = { app.java.deleteJre() },
                    onDownloadJar = { app.java.downloadJar(it) },
                    onDeleteJar = { app.java.deleteJar(it) },
                    diagnostics = { app.java.diagnostics() },
                    onJreVariant = { app.java.setVariant(it) },
                )
                tab == 2 -> DeviceScreen(
                    host = host,
                    defaultMemoryMb = app.servers.defaultMemoryMb(),
                )
                else -> SettingsScreen(
                    appearance = appearance,
                    update = update,
                    onAccent = { app.appearance.setAccent(it) },
                    onBackground = { app.appearance.setBackground(it) },
                    onThemeMode = { app.appearance.setThemeMode(it) },
                    onCheckUpdate = { app.updates.check() },
                    onDownloadUpdate = { app.updates.download() },
                    onCustomBackground = { app.appearance.setCustomBackground(it) },
                    onBackgroundImage = { app.appearance.setBackgroundImage(it) },
                    onBackgroundVideo = { app.appearance.setBackgroundVideo(it) },
                    onScrim = { app.appearance.setScrimAlpha(it) },
                    onClearBackdrop = { app.appearance.clearBackdrop() },
                    sourceMode = sourceMode,
                    onSourceMode = { app.sources.setMode(it) },
                )
            }
        }
        }
    }

    if (showCreate) {
        CreateServerDialog(            defaultMemoryMb = app.servers.defaultMemoryMb(),
            engines = engineState.installed,
            javaState = javaState,
            onDismiss = { showCreate = false },
            onCreate = { name, port, players, motd, memory, viewDistance, onlineMode, engineId, kind, jar ->
                showCreate = false
                val profile = app.servers.create(
                    name = name,
                    port = port,
                    maxPlayers = players,
                    motd = motd,
                    memoryLimitMb = memory,
                    viewDistance = viewDistance,
                    onlineMode = onlineMode,
                    engineId = engineId,
                    engineKind = kind,
                    javaJar = jar,
                )
                openedId = profile.id
            },
        )
    }

    pendingDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除服务器") },
            text = { Text("将永久删除「${profile.name}」及其世界存档，无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    app.servers.delete(profile.id)
                    openedId = null
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
    }
}

@Composable
private fun ServersScreen(
    profiles: List<ServerProfile>,
    states: Map<String, RuntimeState>,
    engineState: EngineState,
    host: String?,
    updateVersion: String?,
    onOpen: (String) -> Unit,
    onStart: (String) -> Unit,
    onStop: (String) -> Unit,
    onCreate: () -> Unit,
    onGoEngine: () -> Unit,
    onGoUpdate: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text(
                    text = "PumpkinDroid",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "在手机上托管 Rust 编写的 Minecraft 服务端",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (host != null) "局域网地址 $host" else "未连接到 Wi-Fi",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (updateVersion != null) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "有新版本 $updateVersion",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "从 GitHub 下载并安装，更新不会影响已建好的服务器和存档。",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onGoUpdate) { Text("去更新") }
                    }
                }
            }
        }

        if (engineState.installed.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "还差一步",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "先下载 Pumpkin 引擎（官方 arm64 Android 构建），才能启动服务器。",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onGoEngine) { Text("去下载引擎") }
                    }
                }
            }
        }

        if (profiles.isEmpty()) {
            item {
                SectionCard {
                    Text("还没有服务器", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "点右下角新建一个。创建后世界会在第一次启动时生成。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(onClick = onCreate) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("新建服务器")
                    }
                }
            }
        }

        items(profiles, key = { it.id }) { profile ->
            val state = states[profile.id] ?: RuntimeState()
            ServerCard(
                profile = profile,
                state = state,
                host = host,
                onOpen = { onOpen(profile.id) },
                onStart = { onStart(profile.id) },
                onStop = { onStop(profile.id) },
            )
        }

        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun ServerCard(
    profile: ServerProfile,
    state: RuntimeState,
    host: String?,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    SectionCard(modifier = Modifier.clickable(onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(state.status)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    profile.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "${statusLabel(state.status)} · 端口 ${profile.port}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.isActive) {
                OutlinedButton(onClick = onStop) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("停止")
                }
            } else {
                FilledTonalButton(onClick = onStart) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("启动")
                }
            }
        }
        if (state.isActive) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LabeledValue("在线玩家", "${state.players}/${state.maxPlayers.coerceAtLeast(profile.maxPlayers)}")
                LabeledValue("内存", if (state.memoryMb > 0) formatMb(state.memoryMb) else "--")
                LabeledValue("运行时长", formatUptime(state.startedAt))
            }
            if (host != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "连接地址：$host:${profile.port}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        } else if (state.status == Status.Crashed) {
            Spacer(Modifier.height(8.dp))
            Text(
                state.error ?: "上次运行异常退出，可到详情页查看控制台。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun CreateServerDialog(
    defaultMemoryMb: Int,
    engines: List<InstalledEngine>,
    javaState: JavaState,
    onDismiss: () -> Unit,
    onCreate: (String, Int, Int, String, Int, Int, Boolean, String?, EngineKind, String?) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("我的世界") }
    var port by rememberSaveable { mutableStateOf("25565") }
    var players by rememberSaveable { mutableStateOf("20") }
    var motd by rememberSaveable { mutableStateOf("A Pumpkin server on Android") }
    var memory by rememberSaveable { mutableStateOf(defaultMemoryMb.toString()) }
    var viewDistance by rememberSaveable { mutableStateOf("8") }
    var onlineMode by rememberSaveable { mutableStateOf(true) }
    var engineId by rememberSaveable { mutableStateOf(engines.firstOrNull()?.id) }
    var kind by rememberSaveable { mutableStateOf(EngineKind.Pumpkin) }
    var jarId by rememberSaveable { mutableStateOf(javaState.installedJars.firstOrNull()?.id) }

    val portValue = port.toIntOrNull()
    val portError = portValue == null || portValue !in 1024..65535
    val engineReady = when (kind) {
        EngineKind.Pumpkin -> engines.isNotEmpty()
        EngineKind.Java -> javaState.jreReady && !jarId.isNullOrBlank()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建服务器") },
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
                    supportingText = if (portError) {
                        { Text("请输入 1024-65535 之间的端口") }
                    } else null,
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
                    value = memory,
                    onValueChange = { memory = it.filter(Char::isDigit).take(4) },
                    label = { Text("内存上限 (MB)") },
                    singleLine = true,
                    supportingText = {
                        Text(
                            if (kind == EngineKind.Java) {
                                "作为 Java 堆上限 (-Xmx)，建议 1024-2048"
                            } else {
                                "超过后会在控制台提示，不会强制结束"
                            }
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = viewDistance,
                    onValueChange = { viewDistance = it.filter(Char::isDigit).take(2) },
                    label = { Text("视距 (区块)") },
                    singleLine = true,
                    supportingText = { Text("手机建议 6-8，越高越吃内存") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = motd,
                    onValueChange = { motd = it.take(40) },
                    label = { Text("MOTD（服务器列表描述）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ToggleRow(
                    title = "正版验证",
                    subtitle = if (onlineMode) "只有正版账号能进，推荐开启" else "任何人都能用任意名字进服，仅限局域网使用",
                    checked = onlineMode,
                    onCheckedChange = { onlineMode = it },
                )
                if (kind == EngineKind.Pumpkin) {
                    Text(
                        "Pumpkin 只提供 Java 版服务，不支持基岩版客户端连接。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                Text(
                    if (kind == EngineKind.Pumpkin) {
                        "轻量、省内存，适合生存建造；红石时序与动画尚不完整。"
                    } else {
                        "Mojang 官方服务端，红石行为与动画完全一致；内存占用明显更高。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                when (kind) {
                    EngineKind.Pumpkin -> {
                        if (engines.isEmpty()) {
                            Text(
                                "还没有安装 Pumpkin 引擎，请先去「引擎」页下载。",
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
                                "还没有下载原版服务端 jar，请先去「引擎」页选择版本下载。",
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
            }
        },
        confirmButton = {
            TextButton(
                enabled = !portError && engineReady,
                onClick = {
                    onCreate(
                        name,
                        portValue ?: 25565,
                        players.toIntOrNull() ?: 20,
                        motd,
                        memory.toIntOrNull() ?: defaultMemoryMb,
                        viewDistance.toIntOrNull() ?: 8,
                        onlineMode,
                        engineId,
                        kind,
                        jarId,
                    )
                },
            ) { Text("创建") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
