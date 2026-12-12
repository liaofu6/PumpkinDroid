package app.pumpkindroid.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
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
class UpdateManager(context: Context, private val repo: String) {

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
                        message = if (!quiet && !newer) "已经是最新版本" else it.message,
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        checking = false,
                        message = if (quiet) it.message else "检查更新失败：${e.message}",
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
            try {
                val conn = open(url)
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: snapshot.assetSize
                var done = 0L
                var published = 0f
                conn.inputStream.use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            done += read
                            if (total > 0) {
                                val fraction = (done.toFloat() / total).coerceIn(0f, 1f)
                                if (fraction - published >= 0.01f) {
                                    published = fraction
                                    _state.update { it.copy(progress = fraction) }
                                }
                            }
                        }
                    }
                }
                check(part.renameTo(target)) { "无法保存安装包" }
                _state.update { it.copy(downloading = false, progress = 1f) }
                install(target)
            } catch (e: Exception) {
                part.delete()
                _state.update { it.copy(downloading = false, message = "下载更新失败：${e.message}") }
            }
        }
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
            _state.update { it.copy(message = "无法拉起安装器：${e.message}") }
        }
    }

    /** Clears downloaded packages once an update has been installed. */
    fun clearDownloads() {
        cacheDir.listFiles().orEmpty().forEach { it.delete() }
    }

    private fun fetchLatest(): Release {
        val conn = open(
            "https://api.github.com/repos/$repo/releases/latest",
            "application/vnd.github+json",
        )
        val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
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
        error("这个版本没有附带 APK")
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
