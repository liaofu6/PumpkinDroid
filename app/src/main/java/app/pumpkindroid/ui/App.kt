package app.pumpkindroid.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import app.pumpkindroid.data.Lang
import app.pumpkindroid.data.Loc
import app.pumpkindroid.data.RuntimeState
import app.pumpkindroid.data.ServerProfile
import app.pumpkindroid.data.Status
import app.pumpkindroid.data.ThemeMode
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
    val customPrefix by app.sources.customPrefix.collectAsStateWithLifecycle()
    val threads by app.sources.threads.collectAsStateWithLifecycle()
    val lang by app.language.lang.collectAsStateWithLifecycle()
    val linkState by app.links.state.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openedId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var showDownloader by rememberSaveable { mutableStateOf(false) }
    var filesTick by remember { mutableIntStateOf(0) }
    var pendingDelete by remember { mutableStateOf<ServerProfile?>(null) }
    val host = remember { NetInfo.localIpv4() }
    val downloadedFiles = remember(filesTick, linkState.busy) { app.links.files() }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        notice?.let {
            snackbar.showSnackbar(it)
            app.servers.clearNotice()
        }
    }
    BackHandler(enabled = openedId != null) { openedId = null }
    BackHandler(enabled = showDownloader) { showDownloader = false }

    Box(Modifier.fillMaxSize()) {
        val dark = when (appearance.themeMode) {
            ThemeMode.System -> isSystemInDarkTheme()
            ThemeMode.Light -> false
            ThemeMode.Dark -> true
        }
        AppBackground(
            imageUri = appearance.backgroundImage,
            videoUri = appearance.backgroundVideo,
            scrimAlpha = appearance.scrimAlpha,
            fallback = MaterialTheme.colorScheme.background,
            glass = appearance.glass,
            accent = appearance.accent.color,
            dark = dark,
        )
        CompositionLocalProvider(
            LocalBackdrop provides appearance.hasBackdrop,
            LocalGlass provides appearance.glass,
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    if (openedId == null && !showDownloader) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface.copy(
                                alpha = when {
                                    appearance.glass -> 0.62f
                                    appearance.hasBackdrop -> 0.92f
                                    else -> 1f
                                }
                            ),
                        ) {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
                        label = { Text(Loc.t("tab.servers")) },
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Icon(Icons.Rounded.Memory, contentDescription = null) },
                        label = { Text(Loc.t("tab.engine")) },
                    )
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        icon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                        label = { Text(Loc.t("tab.device")) },
                    )
                    NavigationBarItem(
                        selected = tab == 3,
                        onClick = { tab = 3 },
                        icon = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                        label = { Text(Loc.t("tab.settings")) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (openedId == null && !showDownloader && tab == 0) {
                ExtendedFloatingActionButton(
                    onClick = { showCreate = true },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text(Loc.t("servers.new")) },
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
                showDownloader -> DownloaderScreen(
                    state = linkState,
                    files = downloadedFiles,
                    threads = threads,
                    onBack = { showDownloader = false },
                    onStart = { url, name -> app.links.start(url, name) },
                    onCancel = { app.links.cancel() },
                    onDelete = { file ->
                        app.links.delete(file)
                        filesTick++
                    },
                    onOpen = { file -> openDownloadedFile(context, file) },
                )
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
                    lang = lang,
                    onLang = { app.language.set(it) },
                    glass = appearance.glass,
                    customPrefix = customPrefix,
                    threads = threads,
                    onGlass = { app.appearance.setGlass(it) },
                    onCustomPrefix = { app.sources.setCustomPrefix(it) },
                    onThreads = { app.sources.setThreads(it) },
                    onOpenDownloader = { showDownloader = true },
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
            title = { Text(Loc.t("dialog.deleteTitle")) },
            text = { Text(Loc.t("dialog.deleteBody", profile.name)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    app.servers.delete(profile.id)
                    openedId = null
                }) {
                    Text(Loc.t("action.delete"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(Loc.t("action.cancel")) }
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
                    text = Loc.t("servers.subtitle"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (host != null) Loc.t("servers.lanAddress", host) else Loc.t("servers.noWifi"),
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
                            Loc.t("servers.updateTitle", updateVersion),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            Loc.t("servers.updateBody"),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onGoUpdate) { Text(Loc.t("servers.goUpdate")) }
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
                            Loc.t("servers.needEngineTitle"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            Loc.t("servers.needEngineBody"),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onGoEngine) { Text(Loc.t("servers.goEngine")) }
                    }
                }
            }
        }

        if (profiles.isEmpty()) {
            item {
                SectionCard {
                    Text(Loc.t("servers.emptyTitle"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Loc.t("servers.emptyBody"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(onClick = onCreate) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(Loc.t("servers.new"))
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
                    "${statusLabel(state.status)} · ${Loc.t("servers.port", profile.port)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.isActive) {
                OutlinedButton(onClick = onStop) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(Loc.t("action.stop"))
                }
            } else {
                FilledTonalButton(onClick = onStart) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(Loc.t("action.start"))
                }
            }
        }
        if (state.isActive) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LabeledValue(Loc.t("servers.players"), "${state.players}/${state.maxPlayers.coerceAtLeast(profile.maxPlayers)}")
                LabeledValue(Loc.t("servers.memory"), if (state.memoryMb > 0) formatMb(state.memoryMb) else "--")
                LabeledValue(Loc.t("servers.uptime"), formatUptime(state.startedAt))
            }
            if (host != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    Loc.t("servers.connect", host, profile.port),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        } else if (state.status == Status.Crashed) {
            Spacer(Modifier.height(8.dp))
            Text(
                state.error ?: Loc.t("servers.crashHint"),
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
        title = { Text(Loc.t("dialog.createTitle")) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(Loc.t("field.name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit).take(5) },
                    label = { Text(Loc.t("field.port")) },
                    singleLine = true,
                    isError = portError,
                    supportingText = if (portError) {
                        { Text(Loc.t("field.portError")) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = players,
                    onValueChange = { players = it.filter(Char::isDigit).take(3) },
                    label = { Text(Loc.t("field.players")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = memory,
                    onValueChange = { memory = it.filter(Char::isDigit).take(4) },
                    label = { Text(Loc.t("field.memory")) },
                    singleLine = true,
                    supportingText = {
                        Text(
                            if (kind == EngineKind.Java) {
                                Loc.t("field.memoryJava")
                            } else {
                                Loc.t("field.memoryPumpkin")
                            }
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = viewDistance,
                    onValueChange = { viewDistance = it.filter(Char::isDigit).take(2) },
                    label = { Text(Loc.t("field.viewDistance")) },
                    singleLine = true,
                    supportingText = { Text(Loc.t("field.viewDistanceHint")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = motd,
                    onValueChange = { motd = it.take(40) },
                    label = { Text(Loc.t("field.motd")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ToggleRow(
                    title = Loc.t("field.onlineMode"),
                    subtitle = if (onlineMode) Loc.t("field.onlineModeOn") else Loc.t("field.onlineModeOff"),
                    checked = onlineMode,
                    onCheckedChange = { onlineMode = it },
                )
                Text(
                    Loc.t("field.engineType"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == EngineKind.Pumpkin,
                        onClick = { kind = EngineKind.Pumpkin },
                        label = { Text(Loc.t("engine.pumpkinChip")) },
                    )
                    FilterChip(
                        selected = kind == EngineKind.Java,
                        onClick = { kind = EngineKind.Java },
                        label = { Text(Loc.t("engine.vanillaChip")) },
                    )
                }
                Text(
                    if (kind == EngineKind.Pumpkin) Loc.t("engine.pumpkinDesc") else Loc.t("engine.vanillaDesc"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                when (kind) {
                    EngineKind.Pumpkin -> {
                        if (engines.isEmpty()) {
                            Text(
                                Loc.t("engine.noEngine"),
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
                                            "${if (engine.channel.isBlank()) Loc.t("engine.customChannel") else Loc.t("engine.stable")} · ${formatSize(engine.sizeBytes)}",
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
                                Loc.t("engine.noJre"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (javaState.installedJars.isEmpty()) {
                            Text(
                                Loc.t("engine.noJar"),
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
                                            Loc.t("engine.vanillaJar", jar.id),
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
            ) { Text(Loc.t("action.create")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Loc.t("action.cancel")) }
        },
    )
}
