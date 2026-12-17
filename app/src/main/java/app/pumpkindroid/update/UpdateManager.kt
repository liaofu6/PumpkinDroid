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
    val available: Boolean = false,
    val message: String? = null,
)

private data class Release(
    val tag: String,
    val notes: String,
    val assetName: String,
    val assetSize: Long,
    val assetUrl: String,
    /** 自定义清单没写版本号时，直接视为有新版本。 */
    val forced: Boolean = false,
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
                val newer = release.forced || isNewer(release.tag, currentVersion())
                _state.update {
                    it.copy(
                        checking = false,
                        latestVersion = release.tag.removePrefix("v").ifBlank { "custom" },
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
            for (prefix in sources.downloadPrefixes()) {
                val candidate = prefix + url
                try {
                    MultiDownload.download(
                        url = candidate,
                        target = part,
                        threads = sources.threads.value,
                        expected = snapshot.assetSize,
                        onProgress = { fraction ->
                            _state.update { it.copy(progress = fraction) }
                        },
                    )
                    val size = part.length()
                    if (size < 1024 || (snapshot.assetSize > 0 && size < snapshot.assetSize * 0.9)) {
                        error("安装包不完整（$size 字节）")
                    }
                    check(part.renameTo(target)) { Loc.t("msg.cannotSaveEngine") }
                    _state.update { it.copy(downloading = false, progress = 1f) }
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

    /** 优先用用户自定义的更新清单，失败再走 GitHub 与镜像。 */
    private fun fetchLatest(): Release {
        var lastError: Exception? = null
        val manifestUrl = sources.customManifest.value.trim()
        if (manifestUrl.isNotEmpty()) {
            try {
                val text = open(manifestUrl, "application/json").inputStream
                    .bufferedReader().use { it.readText() }
                return parseManifest(JSONObject(text))
            } catch (e: Exception) {
                lastError = e
            }
        }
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

    /**
     * 自定义清单格式：{"version":"0.9.1","notes":"...","url":"https://.../app.apk","size":123}
     * 其中 version、notes、size 可省略；省略 version 时直接当作有新版本。
     */
    private fun parseManifest(json: JSONObject): Release {
        val url = json.optString("url").ifBlank { json.optString("apk") }
        require(url.isNotBlank()) { "自定义清单缺少 url 字段" }
        val version = json.optString("version").ifBlank { json.optString("tag") }
        return Release(
            tag = version,
            notes = json.optString("notes").ifBlank { json.optString("body") },
            assetName = json.optString("name").ifBlank { url.substringAfterLast('/').substringBefore('?') }
                .ifBlank { "update.apk" },
            assetSize = json.optLong("size"),
            assetUrl = url,
            forced = version.isBlank(),
        )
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
