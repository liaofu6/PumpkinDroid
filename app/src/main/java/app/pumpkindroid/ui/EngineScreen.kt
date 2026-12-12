package app.pumpkindroid.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pumpkindroid.data.Loc
import app.pumpkindroid.engine.EngineState
import app.pumpkindroid.engine.JavaState
import app.pumpkindroid.engine.RemoteEngine
import app.pumpkindroid.engine.VanillaVersion

@Composable
fun EngineScreen(
    state: EngineState,
    javaState: JavaState,
    supported: Boolean,
    onRefresh: () -> Unit,
    onDownload: (RemoteEngine) -> Unit,
    onDelete: (String) -> Unit,
    onDownloadJre: () -> Unit,
    onDeleteJre: () -> Unit,
    onDownloadJar: (VanillaVersion) -> Unit,
    onDeleteJar: (String) -> Unit,
    diagnostics: () -> String,
    onJreVariant: (Int) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        Loc.t("engine.title"),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        Loc.t("engine.subtitle"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.checking) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = Loc.t("engine.refresh"))
                    }
                }
            }
        }

        if (!supported) {
            item {
                SectionCard {
                    Text(
                        Loc.t("engine.notArm64Title"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Loc.t("engine.notArm64Body"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        state.message?.let { message ->
            item {
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (state.remote.isEmpty() && !state.checking) {
            item {
                SectionCard {
                    Text(
                        Loc.t("engine.noVersionsTitle"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Loc.t("engine.noVersionsBody"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        items(state.remote, key = { it.id }) { remote ->
            val downloading = state.downloadingId == remote.id
            val installed = state.installed.any { it.id == remote.id }
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            Loc.t("engine.stable"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            Loc.t("engine.stableBlurb"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${remote.tag} · ${formatSize(remote.size)} · ${remote.updated.take(10)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    if (installed) {
                        OutlinedButton(onClick = { }, enabled = false) { Text(Loc.t("action.installed")) }
                    } else {
                        Button(
                            onClick = { onDownload(remote) },
                            enabled = supported && state.downloadingId == null,
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (downloading) Loc.t("action.downloading") else Loc.t("action.download")
                            )
                        }
                    }
                }
                if (downloading) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${(state.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text(
                Loc.t("engine.installedSection"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (state.installed.isEmpty()) {
            item {
                Text(
                    Loc.t("engine.noInstalled"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        items(state.installed, key = { "installed-${it.id}" }) { engine ->
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            engine.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "${if (engine.channel.isBlank()) Loc.t("engine.customChannel") else Loc.t("engine.stable")} · ${formatSize(engine.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onDelete(engine.id) }) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = Loc.t("action.delete"),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(12.dp))
            Text(
                Loc.t("java.title"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                Loc.t("java.subtitle"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(21, 25).forEach { version ->
                    val recommended = version == 21
                    FilterChip(
                        selected = javaState.variant == version,
                        onClick = { onJreVariant(version) },
                        label = { Text("Java $version${if (recommended) "" else " +" }") },
                    )
                }
            }
            if (javaState.installedVariant != null && javaState.installedVariant != javaState.variant) {
                Spacer(Modifier.height(6.dp))
                Text(
                    Loc.t("java.mismatch", javaState.installedVariant),
                    style = MaterialTheme.typography.bodySmall,
                    color = WarnAmber,
                )
            }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (javaState.jreReady) Loc.t("java.ready") else Loc.t("java.notInstalled"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (javaState.jreReady) RunningGreen else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            if (javaState.jreBusy) javaState.jreStatus
                            else if (javaState.jreReady && javaState.jreDetail.isNotBlank()) javaState.jreDetail
                            else Loc.t("java.hint"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (javaState.jreReady) {
                        OutlinedButton(onClick = onDeleteJre, enabled = !javaState.jreBusy) {
                            Text(Loc.t("action.delete"))
                        }
                    } else {
                        Button(onClick = onDownloadJre, enabled = !javaState.jreBusy) {
                            Text(if (javaState.jreBusy) Loc.t("java.installing") else Loc.t("java.install"))
                        }
                    }
                }
                if (javaState.jreBusy) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { javaState.jreProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        buildString {
                            append("${(javaState.jreProgress * 100).toInt()}%")
                            if (javaState.jreSpeed.isNotBlank()) append(" · ${javaState.jreSpeed}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                javaState.message?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(10.dp))
                val clipboard = LocalClipboardManager.current
                OutlinedButton(
                    onClick = {
                        val text = diagnostics().ifBlank { "—" }
                        clipboard.setText(AnnotatedString(text))
                    },
                ) { Text(Loc.t("java.diagnostics")) }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text(
                Loc.t("vanilla.title"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                Loc.t("vanilla.subtitle"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (javaState.versions.isEmpty()) {
            item {
                Text(
                    if (javaState.checkingVersions) Loc.t("vanilla.fetching")
                    else Loc.t("vanilla.refreshHint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        items(javaState.versions, key = { "java-${it.id}" }) { version ->
            val installed = javaState.installedJars.any { jar -> jar.id == version.id }
            val downloading = javaState.downloadingJar == version.id
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            version.id,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            Loc.t("vanilla.published", version.releaseTime),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (installed) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                Loc.t("vanilla.downloaded"),
                                style = MaterialTheme.typography.labelMedium,
                                color = RunningGreen,
                            )
                            IconButton(onClick = { onDeleteJar(version.id) }) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = Loc.t("action.delete"),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    } else {
                        Button(
                            onClick = { onDownloadJar(version) },
                            enabled = javaState.downloadingJar == null,
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (downloading) Loc.t("action.downloading") else Loc.t("action.download")
                            )
                        }
                    }
                }
                if (downloading) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { javaState.jarProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Text(
                Loc.t("engine.footer"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
