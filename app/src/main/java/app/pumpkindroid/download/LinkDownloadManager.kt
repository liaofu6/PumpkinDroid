package app.pumpkindroid.download

import android.content.Context
import app.pumpkindroid.data.Loc
import app.pumpkindroid.data.SourceSettings
import app.pumpkindroid.net.MultiDownload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.net.URLDecoder

data class LinkDownloadState(
    val busy: Boolean = false,
    val progress: Float = 0f,
    val speed: String = "",
    val fileName: String = "",
    val message: String? = null,
    /** 最近一次下载完成的文件路径。 */
    val savedFile: String? = null,
)

/**
 * 通用链接下载：把用户粘贴的任意 http(s) 地址当普通文件下载下来，
 * 不做软件包识别，也不经过任何加速前缀。
 */
class LinkDownloadManager(context: Context, private val sources: SourceSettings) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = File(
        appContext.getExternalFilesDir(null) ?: appContext.filesDir,
        "downloads",
    ).apply { mkdirs() }

    private val _state = MutableStateFlow(LinkDownloadState())
    val state: StateFlow<LinkDownloadState> = _state.asStateFlow()

    private var job: Job? = null

    /** 下载目录里已有的文件，最新的在前。 */
    fun files(): List<File> = dir.listFiles { file -> file.isFile }
        .orEmpty()
        .sortedByDescending { it.lastModified() }

    fun downloadDir(): File = dir

    fun start(rawUrl: String, rawName: String) {
        if (_state.value.busy) return
        val url = rawUrl.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            _state.update { it.copy(message = Loc.t("dl.badUrl")) }
            return
        }
        val name = sanitize(rawName.ifBlank { nameFromUrl(url) })
        job = scope.launch {
            _state.update {
                LinkDownloadState(busy = true, fileName = name, message = null)
            }
            val target = uniqueFile(name)
            val part = File(dir, "${name}.part")
            try {
                MultiDownload.download(
                    url = url,
                    target = part,
                    threads = sources.threads.value,
                    onProgress = { fraction ->
                        _state.update { it.copy(progress = fraction) }
                    },
                    onRate = { bytesPerSecond ->
                        _state.update { it.copy(speed = formatSpeed(bytesPerSecond)) }
                    },
                )
                check(part.renameTo(target)) { Loc.t("msg.cannotSaveEngine") }
                _state.update {
                    it.copy(
                        busy = false,
                        progress = 1f,
                        speed = "",
                        savedFile = target.absolutePath,
                        message = Loc.t("dl.done", target.name),
                    )
                }
            } catch (e: CancellationException) {
                part.delete()
                _state.update { it.copy(busy = false, speed = "", message = Loc.t("dl.cancelled")) }
                throw e
            } catch (e: Exception) {
                part.delete()
                _state.update {
                    it.copy(busy = false, speed = "", message = Loc.t("dl.failed", e.message ?: ""))
                }
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    fun delete(file: File) {
        file.delete()
        _state.update {
            if (it.savedFile == file.absolutePath) it.copy(savedFile = null) else it
        }
    }

    private fun uniqueFile(name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($index)$ext")
            index++
        }
        return candidate
    }

    private fun sanitize(name: String): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), "_").trim().take(80)
        return cleaned.ifBlank { "download.bin" }
    }

    private fun nameFromUrl(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val last = path.substringAfterLast('/')
        return runCatching { URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
            .ifBlank { "download.bin" }
    }
}

internal fun formatSpeed(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1024L * 1024L -> String.format("%.2f MB/s", bytesPerSecond / 1024f / 1024f)
    bytesPerSecond >= 1024L -> String.format("%.0f KB/s", bytesPerSecond / 1024f)
    else -> "$bytesPerSecond B/s"
}
