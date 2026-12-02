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
                    "设备",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "开服前先看看这几项",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "后台运行",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (snapshot.ignoringBattery) "已放行" else "受限",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (snapshot.ignoringBattery) RunningGreen else WarnAmber,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (snapshot.ignoringBattery) {
                        "系统不会因省电策略冻结应用，息屏后服务器可以继续运行。"
                    } else {
                        "未关闭电池优化时，息屏后服务器可能被系统冻结，玩家会掉线。"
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
                    }) { Text("关闭电池优化") }
                    OutlinedButton(onClick = { refreshKey++ }) { Text("重新检测") }
                }
            }
        }

        item {
            SectionCard {
                Text("硬件", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                KeyValueRow("内存总量", formatMb(snapshot.totalRamMb))
                KeyValueRow("当前可用", formatMb(snapshot.availableRamMb))
                KeyValueRow("CPU 核心", "${snapshot.cores} 核")
                KeyValueRow("系统版本", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                KeyValueRow("ABI", Build.SUPPORTED_ABIS.joinToString(", "))
                KeyValueRow("可用存储", formatSize(snapshot.freeStorageBytes))
                KeyValueRow("推荐内存上限", "${defaultMemoryMb} MB")
            }
        }

        item {
            SectionCard {
                Text("网络", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                KeyValueRow("局域网地址", host ?: "未连接 Wi-Fi")
                KeyValueRow("Java 端口", "创建服务器时指定，默认 25565")
                Spacer(Modifier.height(8.dp))
                Text(
                    "电脑和手机连同一个 Wi-Fi，在 Java 版多人游戏里填「地址:端口」即可加入。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard {
                Text("手机开服建议", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Tip("先建小视距（6-8），卡顿再降")
                Tip("同时开多个服务器会抢端口和内存，当前版本只允许运行一个")
                Tip("首次生成世界较慢，属正常现象")
                Tip("插电、别开省电模式，避免 CPU 降频")
                Tip("外网联机建议用 Tailscale 之类的免费组网工具，不要直接暴露端口")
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
