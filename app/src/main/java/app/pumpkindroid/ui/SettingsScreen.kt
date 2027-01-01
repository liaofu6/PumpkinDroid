package app.pumpkindroid.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pumpkindroid.data.AccentPreset
import app.pumpkindroid.data.Accents
import app.pumpkindroid.data.Appearance
import app.pumpkindroid.data.BackgroundPreset
import app.pumpkindroid.data.Backgrounds
import app.pumpkindroid.data.Lang
import app.pumpkindroid.data.Loc
import app.pumpkindroid.data.SourceMode
import app.pumpkindroid.data.ThemeMode
import app.pumpkindroid.shizuku.ShizukuState
import app.pumpkindroid.update.UpdateState

@Composable
fun SettingsScreen(
    appearance: Appearance,
    update: UpdateState,
    sourceMode: SourceMode,
    lang: Lang,
    onAccent: (String) -> Unit,
    onBackground: (String) -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onCustomBackground: (Int?) -> Unit,
    onBackgroundImage: (String?) -> Unit,
    onBackgroundVideo: (String?) -> Unit,
    onScrim: (Float) -> Unit,
    onClearBackdrop: () -> Unit,
    onSourceMode: (SourceMode) -> Unit,
    onLang: (Lang) -> Unit,
    glass: Boolean,
    customPrefix: String,
    threads: Int,
    onGlass: (Boolean) -> Unit,
    onCustomPrefix: (String) -> Unit,
    onThreads: (Int) -> Unit,
    onOpenDownloader: () -> Unit,
    shizuku: ShizukuState,
    onShizukuRefresh: () -> Unit,
    onShizukuOpen: () -> Unit,
    onShizukuRequest: () -> Unit,
    onShizukuKeepAlive: () -> Unit,
) {
    val context = LocalContext.current
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            onBackgroundImage(uri.toString())
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            onBackgroundVideo(uri.toString())
        }
    }
    var showCustom by remember { mutableStateOf(false) }
    var showPrefix by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text(
                    Loc.t("settings.title"),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    Loc.t("settings.subtitle"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 软件更新
        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            Loc.t("settings.update"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            Loc.t("settings.currentVersion", update.currentVersion.ifBlank { "?" }),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (update.checking) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        OutlinedButton(onClick = onCheckUpdate, enabled = !update.downloading) {
                            Text(Loc.t("settings.check"))
                        }
                    }
                }

                if (update.available) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        Loc.t("settings.newVersion", update.latestVersion ?: ""),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (update.notes.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            update.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 10,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onDownloadUpdate, enabled = !update.downloading) {
                        Text(
                            when {
                                update.downloading -> Loc.t(
                                    "settings.downloadingPct",
                                    (update.progress * 100).toInt(),
                                )
                                update.assetSize > 0 -> Loc.t(
                                    "settings.downloadInstallSize",
                                    formatSize(update.assetSize),
                                )
                                else -> Loc.t("settings.downloadInstall")
                            }
                        )
                    }
                    if (update.downloading) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { update.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (update.sourceName.isBlank()) "" else
                                    Loc.t("settings.sourceNow", update.sourceName),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                update.speed,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else if (update.pageUrl != null) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(update.pageUrl))
                                    )
                                }
                            },
                        ) { Text(Loc.t("settings.browserDownload")) }
                    }
                }

                update.message?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    Loc.t("settings.source"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    Loc.t(
                        when (sourceMode) {
                            SourceMode.Auto -> "source.autoBlurb"
                            SourceMode.GitHub -> "source.githubBlurb"
                            SourceMode.Mirror -> "source.mirrorBlurb"
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SourceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = sourceMode == mode,
                            onClick = { onSourceMode(mode) },
                            label = {
                                Text(
                                    Loc.t(
                                        when (mode) {
                                            SourceMode.Auto -> "source.auto"
                                            SourceMode.GitHub -> "source.github"
                                            SourceMode.Mirror -> "source.mirror"
                                        }
                                    )
                                )
                            },
                        )
                    }
                }
            }
        }

        // Shizuku 增强
        item {
            ShizukuCard(
                state = shizuku,
                onRefresh = onShizukuRefresh,
                onOpen = onShizukuOpen,
                onRequest = onShizukuRequest,
                onKeepAlive = onShizukuKeepAlive,
            )
        }

        // 下载设置：链接下载入口、线程数与 GitHub 加速前缀
        item {
            SectionCard {
                Text(
                    Loc.t("settings.download"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    Loc.t("settings.downloadHint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            Loc.t("dl.title"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            Loc.t("dl.entryHint"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(onClick = onOpenDownloader) { Text(Loc.t("dl.enter")) }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    Loc.t("settings.threads", threads),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    Loc.t("settings.threadsHint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 4, 8).forEach { count ->
                        FilterChip(
                            selected = threads == count,
                            onClick = { onThreads(count) },
                            label = { Text("$count") },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            Loc.t("settings.customPrefix"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            customPrefix.ifBlank { Loc.t("settings.customLinksNone") },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    OutlinedButton(onClick = { showPrefix = true }) {
                        Text(Loc.t("settings.customLinksEdit"))
                    }
                }
            }
        }

        // 液态玻璃
        item {
            SectionCard {
                ToggleRow(
                    title = Loc.t("settings.glass"),
                    subtitle = Loc.t("settings.glassHint"),
                    checked = glass,
                    onCheckedChange = onGlass,
                )
            }
        }

        // 界面语言
        item {
            SectionCard {
                Text(
                    Loc.t("settings.language"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    Loc.t("settings.languageHint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Lang.entries.forEach { item ->
                        FilterChip(
                            selected = lang == item,
                            onClick = { onLang(item) },
                            label = {
                                Text(
                                    when (item) {
                                        Lang.System -> Loc.t("lang.system")
                                        Lang.Chinese -> Loc.t("lang.zh")
                                        Lang.English -> Loc.t("lang.en")
                                    }
                                )
                            },
                        )
                    }
                }
            }
        }

        // 背景图片 / 视频
        item {
            SectionCard {
                Text(
                    Loc.t("settings.media"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    Loc.t("settings.mediaHint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { imagePicker.launch(arrayOf("image/*")) }) {
                        Text(Loc.t("settings.pickImage"))
                    }
                    OutlinedButton(onClick = { videoPicker.launch(arrayOf("video/*")) }) {
                        Text(Loc.t("settings.pickVideo"))
                    }
                }
                val usingImage = appearance.backgroundImage != null
                val usingVideo = appearance.backgroundVideo != null
                if (usingImage || usingVideo) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (usingImage) Loc.t("settings.usingImage") else Loc.t("settings.usingVideo"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onClearBackdrop) { Text(Loc.t("action.clear")) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    Loc.t("settings.scrim", (appearance.scrimAlpha * 100).toInt()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = appearance.scrimAlpha,
                    onValueChange = onScrim,
                    valueRange = 0f..0.95f,
                )
                Text(
                    Loc.t("settings.scrimHint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 主色调
        item {
            SectionCard {
                Text(
                    Loc.t("settings.accent"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    Loc.t("settings.accentHint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Accents.all.chunked(5).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { preset ->
                            AccentSwatch(
                                preset = preset,
                                selected = appearance.accentId == preset.id,
                                modifier = Modifier.weight(1f),
                                onClick = { onAccent(preset.id) },
                            )
                        }
                        repeat(5 - row.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }

        // 背景预设
        item {
            SectionCard {
                Text(
                    Loc.t("settings.background"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    Loc.t("settings.backgroundHint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Backgrounds.all.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { preset ->
                            BackgroundSwatch(
                                preset = preset,
                                selected = appearance.customBackground == null &&
                                    appearance.backgroundId == preset.id,
                                modifier = Modifier.weight(1f),
                                onClick = { onBackground(preset.id) },
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(4.dp))
                CustomBackgroundRow(
                    selected = appearance.customBackground != null,
                    swatch = appearance.customBackground?.let { Color(it) } ?: Color(0xFFBFD8C2),
                    onClick = { showCustom = true },
                    onClear = { onCustomBackground(null) },
                )
            }
        }

        // 显示模式
        item {
            SectionCard {
                Text(
                    Loc.t("settings.displayMode"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = appearance.themeMode == mode,
                            onClick = { onThemeMode(mode) },
                            label = {
                                Text(
                                    when (mode) {
                                        ThemeMode.System -> Loc.t("lang.system")
                                        ThemeMode.Light -> Loc.t("mode.light")
                                        ThemeMode.Dark -> Loc.t("mode.dark")
                                    }
                                )
                            },
                        )
                    }
                }
            }
        }

        // 预览
        item {
            SectionCard {
                Text(
                    Loc.t("settings.preview"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.primaryContainer,
                            CutCornerShape(topStart = 0.dp, topEnd = 11.dp, bottomEnd = 0.dp, bottomStart = 11.dp),
                        )
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CutCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomEnd = 0.dp, bottomStart = 8.dp))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            Loc.t("settings.previewBoxTitle"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            Loc.t("settings.previewBoxBody"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { }) { Text(Loc.t("settings.sampleButton")) }
                    OutlinedButton(onClick = { }) { Text(Loc.t("settings.sampleSecondary")) }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    Loc.t(
                        "settings.current",
                        Loc.t("accent.${appearance.accentId}"),
                        if (appearance.customBackground != null) Loc.t("settings.customBgName")
                        else Loc.t("bg.${appearance.backgroundId}"),
                        appearance.themeMode.label,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showCustom) {
        CustomBackgroundDialog(
            initial = appearance.customBackground ?: 0xFFF6F1EA.toInt(),
            onDismiss = { showCustom = false },
            onConfirm = {
                showCustom = false
                onCustomBackground(it)
            },
        )
    }
    if (showPrefix) {
        PrefixDialog(
            initial = customPrefix,
            onDismiss = { showPrefix = false },
            onConfirm = {
                showPrefix = false
                onCustomPrefix(it)
            },
        )
    }
}

@Composable
private fun PrefixDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Loc.t("settings.customPrefix")) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.trim() },
                label = { Text(Loc.t("settings.customPrefix")) },
                supportingText = { Text(Loc.t("settings.customPrefixHint")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value) }) { Text(Loc.t("settings.apply")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Loc.t("action.cancel")) }
        },
    )
}

@Composable
private fun ShizukuCard(
    state: ShizukuState,
    onRefresh: () -> Unit,
    onOpen: () -> Unit,
    onRequest: () -> Unit,
    onKeepAlive: () -> Unit,
) {
    SectionCard {
        Text(
            Loc.t("shizuku.title"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            Loc.t("shizuku.hint"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        val statusText = when {
            !state.installed -> Loc.t("shizuku.stateNotInstalled")
            !state.running -> Loc.t("shizuku.stateNotRunning")
            !state.granted -> Loc.t("shizuku.stateNotGranted")
            state.isRoot -> Loc.t("shizuku.stateRoot")
            else -> Loc.t("shizuku.stateShell")
        }
        val ready = state.running && state.granted
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (ready) RunningGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRefresh) { Text(Loc.t("shizuku.refresh")) }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                !state.installed -> Button(onClick = onOpen) { Text(Loc.t("shizuku.get")) }
                !state.running -> Button(onClick = onOpen) { Text(Loc.t("shizuku.open")) }
                !state.granted -> Button(onClick = onRequest) { Text(Loc.t("shizuku.authorize")) }
                else -> {
                    Button(onClick = onKeepAlive) { Text(Loc.t("shizuku.keepAlive")) }
                    OutlinedButton(onClick = onOpen) { Text(Loc.t("shizuku.open")) }
                }
            }
        }
        state.message?.let { message ->
            Spacer(Modifier.height(8.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun CustomBackgroundRow(
    selected: Boolean,
    swatch: Color,
    onClick: () -> Unit,
    onClear: () -> Unit,
) {
    val shape = CutCornerShape(topStart = 0.dp, topEnd = 11.dp, bottomEnd = 0.dp, bottomStart = 11.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(CutCornerShape(topStart = 0.dp, topEnd = 6.dp, bottomEnd = 0.dp, bottomStart = 6.dp))
                .background(swatch)
                .border(1.dp, MaterialTheme.colorScheme.outline, CutCornerShape(topStart = 0.dp, topEnd = 6.dp, bottomEnd = 0.dp, bottomStart = 6.dp))
        )
        Spacer(Modifier.width(10.dp))
        Text(
            if (selected) Loc.t("settings.customBgOn") else Loc.t("settings.customBg"),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            TextButton(onClick = onClear) { Text(Loc.t("action.clear")) }
        }
    }
}

@Composable
private fun CustomBackgroundDialog(
    initial: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val start = Color(initial)
    var red by remember { mutableStateOf((start.red * 255).toInt()) }
    var green by remember { mutableStateOf((start.green * 255).toInt()) }
    var blue by remember { mutableStateOf((start.blue * 255).toInt()) }
    val color = Color(red, green, blue)

    fun updateFromHex(text: String) {
        val clean = text.trim().removePrefix("#")
        if (clean.length == 6 && clean.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            val value = clean.toLongOrNull(16) ?: return
            red = ((value shr 16) and 0xFF).toInt()
            green = ((value shr 8) and 0xFF).toInt()
            blue = (value and 0xFF).toInt()
        }
    }

    var hex by remember { mutableStateOf(String.format("#%02X%02X%02X", red, green, blue)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Loc.t("settings.customBgTitle")) },
        text = {
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(CutCornerShape(topStart = 0.dp, topEnd = 11.dp, bottomEnd = 0.dp, bottomStart = 11.dp))
                        .background(color)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CutCornerShape(topStart = 0.dp, topEnd = 11.dp, bottomEnd = 0.dp, bottomStart = 11.dp))
                )
                Spacer(Modifier.height(14.dp))
                ChannelSlider(Loc.t("settings.red"), red) {
                    red = it
                    hex = String.format("#%02X%02X%02X", red, green, blue)
                }
                ChannelSlider(Loc.t("settings.green"), green) {
                    green = it
                    hex = String.format("#%02X%02X%02X", red, green, blue)
                }
                ChannelSlider(Loc.t("settings.blue"), blue) {
                    blue = it
                    hex = String.format("#%02X%02X%02X", red, green, blue)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = hex,
                    onValueChange = {
                        hex = it.take(7)
                        updateFromHex(it)
                    },
                    label = { Text(Loc.t("settings.hex")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    Loc.t("settings.darkDerive"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(color.toArgb()) }) { Text(Loc.t("settings.apply")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Loc.t("action.cancel")) }
        },
    )
}

@Composable
private fun ChannelSlider(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(18.dp),
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            modifier = Modifier.weight(1f),
        )
        Text(
            value.toString(),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.width(34.dp),
        )
    }
}

@Composable
private fun AccentSwatch(
    preset: AccentPreset,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = CutCornerShape(topStart = 0.dp, topEnd = 10.dp, bottomEnd = 0.dp, bottomStart = 10.dp)
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(shape)
                .background(preset.color)
                .then(
                    if (selected) {
                        Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, shape)
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = if (preset.color.luminance() > 0.55f) Color(0xFF231A12) else Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            Loc.t("accent.${preset.id}"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun BackgroundSwatch(
    preset: BackgroundPreset,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = CutCornerShape(topStart = 0.dp, topEnd = 11.dp, bottomEnd = 0.dp, bottomStart = 11.dp)
    Column(modifier.clickable(onClick = onClick)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(shape)
                .background(preset.lightBackground)
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else preset.lightVariant,
                    shape,
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                Loc.t("bg.${preset.id}"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = Color(0xFF1F1B17),
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(18.dp)
                    .clip(CutCornerShape(topStart = 0.dp, topEnd = 5.dp, bottomEnd = 0.dp, bottomStart = 5.dp))
                    .background(preset.darkBackground)
                    .border(1.dp, preset.darkVariant, CutCornerShape(topStart = 0.dp, topEnd = 5.dp, bottomEnd = 0.dp, bottomStart = 5.dp))
            )
            if (selected) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
