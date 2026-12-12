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
import app.pumpkindroid.engine.EngineState
import app.pumpkindroid.engine.InstalledJar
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
                        "引擎",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Pumpkin 官方 Android 构建，下载后保存在应用私有目录",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.checking) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新版本")
                    }
                }
            }
        }

        if (!supported) {
            item {
                SectionCard {
                    Text(
                        "此设备不是 arm64",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Pumpkin 官方只发布了 arm64 的 Android 二进制，32 位设备无法运行。",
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
                        "尚未获取版本列表",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "点右上角刷新，会从 GitHub Releases 读取最新的 Android 构建。",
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
                            remote.channel.label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            remote.channel.blurb,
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
                        OutlinedButton(onClick = { }, enabled = false) { Text("已安装") }
                    } else {
                        Button(
                            onClick = { onDownload(remote) },
                            enabled = supported && state.downloadingId == null,
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (downloading) "下载中" else "下载")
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
                "已安装",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (state.installed.isEmpty()) {
            item {
                Text(
                    "还没有安装任何引擎。",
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
                            "${engine.channel.ifBlank { "自定义" }} · ${formatSize(engine.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onDelete(engine.id) }) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "删除引擎",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(12.dp))
            Text(
                "Java 运行时",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "新版服务端需要更高的 Java；装好后无法启动就换一个版本重试",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(21, 25).forEach { version ->
                    FilterChip(
                        selected = javaState.variant == version,
                        onClick = { onJreVariant(version) },
                        label = { Text("Java $version") },
                    )
                }
            }
            if (javaState.installedVariant != null && javaState.installedVariant != javaState.variant) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "当前已安装 Java ${javaState.installedVariant}，切换后需要重新下载安装。",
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
                            if (javaState.jreReady) "已就绪" else "未安装",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (javaState.jreReady) RunningGreen else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            if (javaState.jreBusy) javaState.jreStatus
                            else if (javaState.jreReady && javaState.jreDetail.isNotBlank()) javaState.jreDetail
                            else "解包到应用私有目录，不依赖 Termux",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (javaState.jreReady) {
                        OutlinedButton(onClick = onDeleteJre, enabled = !javaState.jreBusy) { Text("删除") }
                    } else {
                        Button(onClick = onDownloadJre, enabled = !javaState.jreBusy) {
                            Text(if (javaState.jreBusy) "安装中" else "下载安装")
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
                        "${(javaState.jreProgress * 100).toInt()}%",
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
                        val text = diagnostics().ifBlank { "还没有安装记录" }
                        clipboard.setText(AnnotatedString(text))
                    },
                ) { Text("复制诊断信息") }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text(
                "原版服务端",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Mojang 官方 server.jar，红石行为与原版完全一致（生电首选）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (javaState.versions.isEmpty()) {
            item {
                Text(
                    if (javaState.checkingVersions) "正在获取版本列表…" else "点右上角刷新获取版本列表",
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
                            "发布于 ${version.releaseTime}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (installed) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "已下载",
                                style = MaterialTheme.typography.labelMedium,
                                color = RunningGreen,
                            )
                            IconButton(onClick = { onDeleteJar(version.id) }) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = "删除 jar",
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
                            Text(if (downloading) "下载中" else "下载")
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
                "Pumpkin 轻、省内存；Java 引擎红石准确但吃内存，8 GB 手机建议 2-4 人、视距 6。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
