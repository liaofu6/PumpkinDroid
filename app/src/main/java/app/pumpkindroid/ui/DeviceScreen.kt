package app.pumpkindroid.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pumpkindroid.data.Loc

@Composable
fun DeviceScreen(host: String?, defaultMemoryMb: Int) {
    val context = LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }

    val snapshot = remember(refreshKey) { deviceSnapshot(context) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text(
                    Loc.t("device.title"),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    Loc.t("device.subtitle"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        Loc.t("device.background"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (snapshot.ignoringBattery) Loc.t("device.allowed") else Loc.t("device.restricted"),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (snapshot.ignoringBattery) RunningGreen else WarnAmber,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (snapshot.ignoringBattery) {
                        Loc.t("device.allowedBody")
                    } else {
                        Loc.t("device.restrictedBody")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}"),
                                )
                            )
                        }.onFailure {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        }
                    }) { Text(Loc.t("device.disableBattery")) }
                    OutlinedButton(onClick = { refreshKey++ }) { Text(Loc.t("device.recheck")) }
                }
            }
        }

        item {
            SectionCard {
                Text(
                    Loc.t("device.hardware"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                KeyValueRow(Loc.t("device.totalRam"), formatMb(snapshot.totalRamMb))
                KeyValueRow(Loc.t("device.availableRam"), formatMb(snapshot.availableRamMb))
                KeyValueRow(Loc.t("device.cores"), Loc.t("device.coresValue", snapshot.cores))
                KeyValueRow(
                    Loc.t("device.system"),
                    "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                )
                KeyValueRow(Loc.t("device.abi"), Build.SUPPORTED_ABIS.joinToString(", "))
                KeyValueRow(Loc.t("device.storage"), formatSize(snapshot.freeStorageBytes))
                KeyValueRow(Loc.t("device.recommendedMemory"), "${defaultMemoryMb} MB")
            }
        }

        item {
            SectionCard {
                Text(
                    Loc.t("device.network"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                KeyValueRow(Loc.t("device.lan"), host ?: Loc.t("servers.noWifi"))
                KeyValueRow(Loc.t("field.port"), Loc.t("device.portHint"))
                Spacer(Modifier.height(8.dp))
                Text(
                    Loc.t("device.lanTip"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard {
                Text(
                    Loc.t("device.tipsTitle"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                Tip(Loc.t("device.tip1"))
                Tip(Loc.t("device.tip2"))
                Tip(Loc.t("device.tip3"))
                Tip(Loc.t("device.tip4"))
                Tip(Loc.t("device.tip5"))
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun Tip(text: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text("·  ", color = MaterialTheme.colorScheme.primary)
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class DeviceSnapshot(
    val totalRamMb: Int,
    val availableRamMb: Int,
    val cores: Int,
    val freeStorageBytes: Long,
    val ignoringBattery: Boolean,
)

private fun deviceSnapshot(context: Context): DeviceSnapshot {
    val activity = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val info = ActivityManager.MemoryInfo()
    activity.getMemoryInfo(info)
    val totalMb = (info.totalMem / 1024 / 1024).toInt()
    val availableMb = (info.availMem / 1024 / 1024).toInt()

    val storage = runCatching {
        StatFs(context.filesDir.absolutePath).availableBytes
    }.getOrDefault(0L)

    val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val ignoring = runCatching {
        power.isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(false)

    return DeviceSnapshot(
        totalRamMb = totalMb,
        availableRamMb = availableMb,
        cores = Runtime.getRuntime().availableProcessors(),
        freeStorageBytes = storage,
        ignoringBattery = ignoring,
    )
}
