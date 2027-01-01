package app.pumpkindroid.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CutCornerShape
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import app.pumpkindroid.data.Loc
import app.pumpkindroid.data.ModLoader
import app.pumpkindroid.data.RuntimeState
import app.pumpkindroid.data.ServerProfile
import app.pumpkindroid.engine.InstalledEngine
import app.pumpkindroid.engine.JavaState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerDetailScreen(
    profile: ServerProfile,
    state: RuntimeState,
    logs: List<String>,
    engineLabel: String,
    engines: List<InstalledEngine>,
    javaState: JavaState,
    mods: List<File>,
    worldStatus: String,
    worldSizeProvider: () -> Long,
    host: String?,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onCommand: (String) -> Unit,
    onImportMods: (List<Uri>) -> Unit,
    onToggleMod: (File) -> Unit,
    onDeleteMod: (File) -> Unit,
    onImportWorldZip: (Uri) -> Unit,
    onImportWorldFolder: (Uri) -> Unit,
    onExportWorld: (Uri) -> Unit,
    onDelete: () -> Unit,
    onSave: (ServerProfile) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val address = if (host != null) "$host:${profile.port}" else Loc.t("servers.noWifi")
    var showEdit by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(profile.name, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = Loc.t("action.cancel"))
                    }
                },
                actions = {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = Loc.t("action.delete"))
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
                                Loc.t("detail.engineLabel", engineLabel),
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
                                    Text(Loc.t("action.stop"))
                                }
                            } else {
                                Button(onClick = onStart) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(Loc.t("action.start"))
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
                                CutCornerShape(topStart = 0.dp, topEnd = 9.dp, bottomEnd = 0.dp, bottomStart = 9.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                Loc.t("detail.address"),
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
                            Icon(Icons.Rounded.ContentCopy, contentDescription = Loc.t("detail.copyAddress"))
                        }
                    }

                    if (state.isActive) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            LabeledValue(Loc.t("detail.online"), "${state.players}/${state.maxPlayers.coerceAtLeast(profile.maxPlayers)}")
                            LabeledValue(Loc.t("servers.memory"), if (state.memoryMb > 0) formatMb(state.memoryMb) else "--")
                            LabeledValue(Loc.t("detail.uptimeShort"), formatUptime(state.startedAt))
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
                ModsCard(
                    profile = profile,
                    mods = mods,
                    onImport = onImportMods,
                    onToggle = onToggleMod,
                    onDelete = onDeleteMod,
                )
            }

            item {
                WorldCard(
                    status = worldStatus,
                    sizeProvider = worldSizeProvider,
                    onImportZip = onImportWorldZip,
                    onImportFolder = onImportWorldFolder,
                    onExport = onExportWorld,
                )
            }

            item {
                SectionCard {
                    Text(
                        Loc.t("detail.params"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    KeyValueRow(
                        Loc.t("detail.engineRow"),
                        if (profile.engineKind == EngineKind.Java) Loc.t("engine.vanillaChip")
                        else "Pumpkin (Rust)",
                    )
                    KeyValueRow(
                        Loc.t("detail.loaderRow"),
                        if (profile.engineKind == EngineKind.Java) {
                            if (profile.modLoader == ModLoader.Fabric) "Fabric" else Loc.t("loader.vanilla")
                        } else {
                            "—"
                        },
                    )
                    KeyValueRow(Loc.t("detail.port"), "${profile.port}")
                    KeyValueRow(Loc.t("detail.maxPlayers"), "${profile.maxPlayers}")
                    KeyValueRow(Loc.t("detail.viewDistance"), Loc.t("detail.viewDistanceValue", profile.viewDistance))
                    KeyValueRow(
                        Loc.t("detail.onlineMode"),
                        if (profile.onlineMode) Loc.t("detail.onlineModeOn") else Loc.t("detail.onlineModeOff"),
                    )
                    KeyValueRow(
                        Loc.t("detail.autoRestart"),
                        if (profile.autoRestart) Loc.t("on") else Loc.t("off"),
                    )
                    KeyValueRow(Loc.t("detail.motd"), profile.motd)
                    KeyValueRow(Loc.t("detail.memory"), formatMb(profile.memoryLimitMb))
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text(
                        Loc.t("detail.paramsHint"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(onClick = { showEdit = true }) {
                        Text(Loc.t("detail.edit"))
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
        shape = CutCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomEnd = 0.dp, bottomStart = 16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0D0F11)),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Loc.t("console.title"),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFFE8DED3),
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    Loc.t("console.lines", logs.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF7C7268),
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(
                        Color(0xFF131618),
                        CutCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomEnd = 0.dp, bottomStart = 8.dp),
                    )
            ) {
                if (logs.isEmpty()) {
                    Text(
                        Loc.t("console.empty"),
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
                    placeholder = { Text(Loc.t("console.placeholder")) },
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
                    Icon(Icons.Rounded.Send, contentDescription = Loc.t("console.send"), tint = PumpkinOrange)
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
private fun ModsCard(
    profile: ServerProfile,
    mods: List<File>,
    onImport: (List<Uri>) -> Unit,
    onToggle: (File) -> Unit,
    onDelete: (File) -> Unit,
) {
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImport(uris)
    }

    SectionCard {
        Text(
            Loc.t("mods.title"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            Loc.t("mods.hint"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val fabric = profile.engineKind == EngineKind.Java && profile.modLoader == ModLoader.Fabric
        if (!fabric) {
            Spacer(Modifier.height(6.dp))
            Text(
                if (profile.engineKind == EngineKind.Java) Loc.t("mods.vanillaWarn")
                else Loc.t("mods.pumpkinWarn"),
                style = MaterialTheme.typography.bodySmall,
                color = WarnAmber,
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = {
            picker.launch(arrayOf("application/java-archive", "application/octet-stream", "*/*"))
        }) { Text(Loc.t("mods.import")) }

        if (mods.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                Loc.t("mods.empty"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Spacer(Modifier.height(6.dp))
            mods.forEach { file ->
                val disabled = file.name.endsWith(".disabled")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            file.name.removeSuffix(".disabled"),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            color = if (disabled) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        Text(
                            buildString {
                                append(formatSize(file.length()))
                                if (disabled) append(" · ").append(Loc.t("mods.disabled"))
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = !disabled, onCheckedChange = { onToggle(file) })
                    IconButton(onClick = { onDelete(file) }) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = Loc.t("action.delete"),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorldCard(
    status: String,
    sizeProvider: () -> Long,
    onImportZip: (Uri) -> Unit,
    onImportFolder: (Uri) -> Unit,
    onExport: (Uri) -> Unit,
) {
    val zipPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportZip(uri) }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) onImportFolder(uri) }
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) onExport(uri) }

    val worldSize by produceState(initialValue = 0L, status) {
        value = withContext(Dispatchers.IO) { sizeProvider() }
    }

    SectionCard {
        Text(
            Loc.t("world.title"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            Loc.t("world.hint"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            Loc.t("world.size", formatSize(worldSize)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    zipPicker.launch(
                        arrayOf(
                            "application/zip",
                            "application/x-zip-compressed",
                            "application/octet-stream",
                            "*/*",
                        )
                    )
                },
                enabled = status.isEmpty(),
            ) { Text(Loc.t("world.importZip"), maxLines = 1) }
            OutlinedButton(
                onClick = { folderPicker.launch(null) },
                enabled = status.isEmpty(),
            ) { Text(Loc.t("world.importFolder"), maxLines = 1) }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { exportPicker.launch("world-save.zip") },
            enabled = status.isEmpty(),
        ) { Text(Loc.t("world.export")) }
        if (status.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                status,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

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
    var loader by rememberSaveable(profile.id) { mutableStateOf(profile.modLoader) }
    var jarId by rememberSaveable(profile.id) { mutableStateOf(profile.javaJar) }

    val portValue = port.toIntOrNull()
    val portError = portValue == null || portValue !in 1024..65535

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Loc.t("dialog.editTitle")) },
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
                    supportingText = {
                        Text(if (portError) Loc.t("field.portError") else Loc.t("field.portHint"))
                    },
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
                    value = viewDistance,
                    onValueChange = { viewDistance = it.filter(Char::isDigit).take(2) },
                    label = { Text(Loc.t("field.viewDistance")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = memory,
                    onValueChange = { memory = it.filter(Char::isDigit).take(4) },
                    label = { Text(Loc.t("field.memory")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = motd,
                    onValueChange = { motd = it.take(40) },
                    label = { Text(Loc.t("detail.motd")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ToggleRow(
                    title = Loc.t("field.onlineMode"),
                    subtitle = if (onlineMode) Loc.t("field.onlineModeOn") else Loc.t("field.onlineModeOff"),
                    checked = onlineMode,
                    onCheckedChange = { onlineMode = it },
                )
                ToggleRow(
                    title = Loc.t("detail.autoRestart"),
                    subtitle = Loc.t("detail.autoRestartHint"),
                    checked = autoRestart,
                    onCheckedChange = { autoRestart = it },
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
                if (kind == EngineKind.Java) {
                    Text(
                        Loc.t("field.loader"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = loader == ModLoader.Vanilla,
                            onClick = { loader = ModLoader.Vanilla },
                            label = { Text(Loc.t("loader.vanilla")) },
                        )
                        FilterChip(
                            selected = loader == ModLoader.Fabric,
                            onClick = { loader = ModLoader.Fabric },
                            label = { Text("Fabric") },
                        )
                    }
                    if (loader == ModLoader.Fabric) {
                        Text(
                            Loc.t("field.fabricHint"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                when (kind) {
                    EngineKind.Pumpkin -> {
                        if (engines.isEmpty()) {
                            Text(
                                Loc.t("engine.noEngineShort"),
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
                                Loc.t("engine.noJarShort"),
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
                if (isRunning) {
                    Text(
                        Loc.t("dialog.runningHint"),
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
                            modLoader = loader,
                            javaJar = jarId,
                        )
                    )
                },
            ) { Text(Loc.t("action.save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Loc.t("action.cancel")) }
        },
    )
}
