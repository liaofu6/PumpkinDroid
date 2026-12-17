package app.pumpkindroid.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import app.pumpkindroid.data.Loc
import app.pumpkindroid.data.SourceSettings
import app.pumpkindroid.net.MultiDownload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateState(
    val currentVersion: String = "",
    val checking: Boolean = false,
    val latestVersion: String? = null,
    val notes: String = "",
    val assetName: String? = null,
    val assetSize: Long = 0L,
    val downloadUrl: String? = null,
    val downloading: Boolean = false,
    val progress: Float = 0f,
    /** 实时下载速度，例如 “1.24 MB/s”。 */
    val speed: String = "",
    /** 当前正在使用的源，直连时是 GitHub，镜像时是域名。 */
    val sourceName: String = "",
    val available: Boolean = false,
    val message: String? = null,
)

private data class Release(
    val tag: String,
    val notes: String,
    val assetName: String,
    val assetSize: Long,
    val assetUrl: String,
)

/**
 * Checks the project's GitHub releases for a newer build, downloads the APK and hands it to the
 * system package installer.
 */
class UpdateManager(
    context: Context,
    private val repo: String,
    private val sources: SourceSettings,
) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cacheDir = File(appContext.cacheDir, "updates").apply { mkdirs() }

    private val _state = MutableStateFlow(UpdateState(currentVersion = currentVersion()))
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var checked = false

    fun currentVersion(): String = runCatching {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
    }.getOrNull().orEmpty()

    /** Silent check at startup: only flips [UpdateState.available] when a newer build exists. */
    fun checkSilently() {
        if (checked) return
        check(quiet = true)
    }

    fun check(quiet: Boolean = false) {
        if (_state.value.checking || _state.value.downloading) return
        checked = true
        scope.launch {
            _state.update { it.copy(checking = true, message = if (quiet) it.message else null) }
            try {
                val release = fetchLatest()
                val newer = isNewer(release.tag, currentVersion())
                _state.update {
                    it.copy(
                        checking = false,
                        latestVersion = release.tag.removePrefix("v"),
                        notes = release.notes.take(1200),
                        available = newer,
                        assetName = release.assetName,
                        assetSize = release.assetSize,
                        downloadUrl = release.assetUrl,
                        message = if (!quiet && !newer) Loc.t("settings.upToDate") else it.message,
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        checking = false,
                        message = if (quiet) it.message else Loc.t("msg.updateCheckFailed", e.message ?: ""),
                    )
                }
            }
        }
    }

    fun download() {
        val snapshot = _state.value
        val url = snapshot.downloadUrl ?: return
        if (snapshot.downloading) return
        scope.launch {
            _state.update { it.copy(downloading = true, progress = 0f, message = null) }
            val target = File(cacheDir, snapshot.assetName ?: "update.apk")
            val part = File(cacheDir, "${target.name}.part")
            var lastError: Exception? = null
            _state.update { it.copy(speed = "", sourceName = "") }
            // 多个源先并行测速，优先用最快的那一个，别一直卡在慢镜像上
            val prefixes = sources.downloadPrefixes()
            val ordered = if (prefixes.size > 1) {
                MultiDownload.rankSources(prefixes, url)
            } else {
                prefixes
            }
            for (prefix in ordered) {
                val candidate = prefix + url
                try {
                    _state.update { it.copy(sourceName = sourceLabel(prefix), speed = "") }
                    val startedAt = System.currentTimeMillis()
                    MultiDownload.download(
                        url = candidate,
                        target = part,
                        threads = sources.threads.value,
                        expected = snapshot.assetSize,
                        onProgress = { fraction ->
                            val elapsed = (System.currentTimeMillis() - startedAt) / 1000.0
                            val speed = if (elapsed > 1 && snapshot.assetSize > 0) {
                                String.format(
                                    "%.2f MB/s",
                                    fraction * snapshot.assetSize / elapsed / 1024 / 1024,
                                )
                            } else {
                                ""
                            }
                            _state.update { it.copy(progress = fraction, speed = speed) }
                        },
                    )
                    val size = part.length()
                    if (size < 1024 || (snapshot.assetSize > 0 && size < snapshot.assetSize * 0.9)) {
                        error("安装包不完整（$size 字节）")
                    }
                    check(part.renameTo(target)) { Loc.t("msg.cannotSaveEngine") }
                    _state.update { it.copy(downloading = false, progress = 1f, speed = "") }
                    install(target)
                    return@launch
                } catch (e: Exception) {
                    part.delete()
                    lastError = e
                }
            }
            _state.update {
                it.copy(
                    downloading = false,
                    message = Loc.t("settings.downloadFailed", lastError?.message ?: ""),
                )
            }
        }
    }

    /** 把下载前缀显示成简短名字，便于用户判断正在走哪个源。 */
    private fun sourceLabel(prefix: String): String =
        if (prefix.isBlank()) {
            "GitHub"
        } else {
            prefix.removePrefix("https://").removePrefix("http://").trimEnd('/')
        }

    fun install(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }.onFailure { e ->
            _state.update { it.copy(message = Loc.t("msg.installerFailed", e.message ?: "")) }
        }
    }

    /** Clears downloaded packages once an update has been installed. */
    fun clearDownloads() {
        cacheDir.listFiles().orEmpty().forEach { it.delete() }
    }

    private fun fetchLatest(): Release {
        var lastError: Exception? = null
        for (host in sources.apiHosts()) {
            try {
                val conn = open("$host/repos/$repo/releases/latest", "application/vnd.github+json")
                return parseRelease(JSONObject(conn.inputStream.bufferedReader().use { it.readText() }))
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("没有可用的更新源")
    }

    private fun parseRelease(json: JSONObject): Release {
        val assets = json.getJSONArray("assets")
        for (index in 0 until assets.length()) {
            val asset = assets.getJSONObject(index)
            val name = asset.getString("name")
            if (name.endsWith(".apk", ignoreCase = true)) {
                return Release(
                    tag = json.getString("tag_name"),
                    notes = json.optString("body"),
                    assetName = name,
                    assetSize = asset.optLong("size"),
                    assetUrl = asset.getString("browser_download_url"),
                )
            }
        }
        error(Loc.t("msg.noApkInRelease"))
    }

    private fun open(url: String, accept: String = "application/octet-stream"): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Accept", accept)
        conn.setRequestProperty("User-Agent", "PumpkinDroid-Android")
        if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
        return conn
    }

    private companion object {
        fun isNewer(latest: String, current: String): Boolean {
            val a = latest.trim().removePrefix("v").split('.', '-')
            val b = current.trim().removePrefix("v").split('.', '-')
            for (index in 0 until maxOf(a.size, b.size)) {
                val left = a.getOrNull(index)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0
                val right = b.getOrNull(index)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0
                if (left != right) return left > right
            }
            return false
        }
    }
}
