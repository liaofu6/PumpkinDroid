package app.pumpkindroid.engine

import android.content.Context
import android.os.Build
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

enum class EngineChannel(val label: String, val tag: String?, val blurb: String) {
    Stable("稳定版", null, "最新正式发布，推荐使用"),
}

data class InstalledEngine(
    val id: String,
    val label: String,
    val channel: String,
    val sizeBytes: Long,
    val file: File,
)

data class RemoteEngine(
    val channel: EngineChannel,
    val tag: String,
    val label: String,
    val assetName: String,
    val url: String,
    val size: Long,
    val updated: String,
) {
    val id: String
        get() = if (channel == EngineChannel.Stable) tag.sanitized()
        else "${channel.name.lowercase()}-" + updated.filter { it.isLetterOrDigit() }
}

data class EngineState(
    val installed: List<InstalledEngine> = emptyList(),
    val remote: List<RemoteEngine> = emptyList(),
    val checking: Boolean = false,
    val downloadingId: String? = null,
    val progress: Float = 0f,
    val message: String? = null,
)

private fun String.sanitized(): String = replace(Regex("[^A-Za-z0-9._-]"), "_")

/**
 * Downloads official Pumpkin builds from GitHub releases. The asset name is discovered from the
 * release itself (anything containing "android"), so upstream renames do not break the app.
 */
class EngineManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root = File(appContext.filesDir, "engine").apply { mkdirs() }

    private val _state = MutableStateFlow(EngineState(installed = scanInstalled()))
    val state: StateFlow<EngineState> = _state.asStateFlow()

    /** Upstream only ships an arm64 Android build. */
    val supported: Boolean = Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")

    fun resolve(id: String?): InstalledEngine? {
        val list = _state.value.installed
        return list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }

    fun refresh() {
        if (_state.value.checking) return
        scope.launch {
            _state.update { it.copy(checking = true, message = null) }
            val found = listOfNotNull(runCatching { fetch() }.getOrNull())
            _state.update {
                it.copy(
                    checking = false,
                    remote = found,
                    message = if (found.isEmpty()) "没有找到 Android 构建，请检查网络后重试" else null,
                )
            }
        }
    }

    fun download(remote: RemoteEngine) {
        if (_state.value.downloadingId != null) return
        scope.launch {
            _state.update { it.copy(downloadingId = remote.id, progress = 0f, message = null) }
            val dir = File(root, remote.id).apply { mkdirs() }
            try {
                val part = File(dir, "pumpkin.part")
                var lastError: Exception? = null
                for (prefix in DOWNLOAD_PROXIES) {
                    try {
                        val connection = open(prefix + remote.url, "application/octet-stream")
                        val total = connection.contentLengthLong.takeIf { it > 0 } ?: remote.size
                        var done = 0L
                        var published = 0f
                        connection.inputStream.use { input ->
                            part.outputStream().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                    done += read
                                    if (total > 0) {
                                        val progress = (done.toFloat() / total).coerceIn(0f, 1f)
                                        if (progress - published >= 0.01f) {
                                            published = progress
                                            _state.update { it.copy(progress = progress) }
                                        }
                                    }
                                }
                            }
                        }
                        val magic = part.inputStream().use { stream -> ByteArray(4).also { stream.read(it) } }
                        require(magic.contentEquals(ELF_MAGIC)) { "下载到的文件不是可执行程序" }
                        val binary = File(dir, "pumpkin")
                        binary.delete()
                        check(part.renameTo(binary)) { "无法保存引擎文件" }
                        binary.setExecutable(true, false)
                        File(dir, "meta.json").writeText(
                            JSONObject()
                                .put("label", remote.label)
                                .put("channel", remote.channel.label)
                                .toString()
                        )
                        _state.update { it.copy(installed = scanInstalled(), downloadingId = null, progress = 1f) }
                        return@launch
                    } catch (e: Exception) {
                        part.delete()
                        lastError = e
                    }
                }
                dir.deleteRecursively()
                _state.update {
                    it.copy(downloadingId = null, message = "下载失败（已尝试直连与镜像）：${lastError?.message}")
                }
            } catch (e: Exception) {
                dir.deleteRecursively()
                _state.update { it.copy(downloadingId = null, message = "下载失败：${e.message}") }
            }
        }
    }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
        _state.update { it.copy(installed = scanInstalled()) }
    }

    private fun fetch(): RemoteEngine? {
        var lastError: Exception? = null
        for (host in API_HOSTS) {
            try {
                val connection = open(
                    "$host/repos/Pumpkin-MC/Pumpkin/releases/latest",
                    "application/vnd.github+json",
                )
                val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                val assets = json.getJSONArray("assets")
                val tag = json.getString("tag_name")
                for (index in 0 until assets.length()) {
                    val asset = assets.getJSONObject(index)
                    val name = asset.getString("name")
                    if (name.contains("android", ignoreCase = true) &&
                        !name.endsWith(".sig") &&
                        !name.endsWith(".sha256")
                    ) {
                        return RemoteEngine(
                            channel = EngineChannel.Stable,
                            tag = tag,
                            label = tag,
                            assetName = name,
                            url = asset.getString("browser_download_url"),
                            size = asset.optLong("size"),
                            updated = asset.optString("updated_at", json.optString("published_at")),
                        )
                    }
                }
                return null
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("没有可用的更新源")
    }

    private fun open(url: String, accept: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", accept)
        connection.setRequestProperty("User-Agent", "PumpkinDroid-Android")
        if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
        return connection
    }

    private fun scanInstalled(): List<InstalledEngine> =
        root.listFiles { file -> file.isDirectory }.orEmpty()
            .filter { File(it, "pumpkin").isFile }
            .sortedByDescending { File(it, "pumpkin").lastModified() }
            .map { dir ->
                val meta = runCatching { JSONObject(File(dir, "meta.json").readText()) }.getOrNull()
                val binary = File(dir, "pumpkin")
                InstalledEngine(
                    id = dir.name,
                    label = meta?.optString("label").orEmpty().ifBlank { dir.name },
                    channel = meta?.optString("channel").orEmpty(),
                    sizeBytes = binary.length(),
                    file = binary,
                )
            }

    private companion object {
        val ELF_MAGIC = byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte())

        /** 国内直连 api.github.com 经常失败，按顺序尝试镜像。 */
        val API_HOSTS = listOf(
            "https://api.github.com",
            "https://api.kkgithub.com",
            "https://gh-proxy.com/https://api.github.com",
            "https://ghfast.top/https://api.github.com",
        )

        /** 空字符串代表直连，其余为加速前缀。 */
        val DOWNLOAD_PROXIES = listOf(
            "",
            "https://gh-proxy.com/",
            "https://ghfast.top/",
            "https://ghproxy.net/",
        )
    }
}
