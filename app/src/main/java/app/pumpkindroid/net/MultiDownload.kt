package app.pumpkindroid.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * 多线程下载器：先探测服务器是否支持 Range，支持就切成若干段并发下载再合并，
 * 不支持（或文件太小）时退回单连接流式下载。进度回调在 0..1 之间。
 */
object MultiDownload {

    private const val MIN_PARALLEL_BYTES = 1024L * 1024L
    private const val BUFFER_SIZE = 128 * 1024

    /**
     * 并行给每个源发一个小请求，比较前 [probeBytes] 字节的耗时，按速度从快到慢返回。
     * 全部失败时原样返回，交给后面的重试逻辑。
     */
    suspend fun rankSources(
        prefixes: List<String>,
        url: String,
        userAgent: String = "PumpkinDroid-Android",
        probeBytes: Long = 256L * 1024,
        budgetMs: Long = 8000,
    ): List<String> = coroutineScope {
        val results = prefixes.distinct().map { prefix ->
            async(Dispatchers.IO) {
                val speed = withTimeoutOrNull(budgetMs) {
                    runCatching {
                        val started = System.currentTimeMillis()
                        val conn = open(prefix + url, userAgent, "bytes=0-${probeBytes - 1}")
                        var received = 0L
                        try {
                            conn.inputStream.use { input ->
                                val buffer = ByteArray(32 * 1024)
                                while (received < probeBytes) {
                                    val want = minOf(buffer.size.toLong(), probeBytes - received).toInt()
                                    val read = input.read(buffer, 0, want)
                                    if (read < 0) break
                                    received += read
                                }
                            }
                        } finally {
                            conn.disconnect()
                        }
                        val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1)
                        received * 1000 / elapsed
                    }.getOrDefault(0L)
                } ?: 0L
                prefix to speed
            }
        }.awaitAll()
        val ranked = results.filter { it.second > 0 }.sortedByDescending { it.second }
        if (ranked.isEmpty()) prefixes else ranked.map { it.first }
    }

    suspend fun download(
        url: String,
        target: File,
        threads: Int,
        expected: Long = 0L,
        userAgent: String = "PumpkinDroid-Android",
        onProgress: (Float) -> Unit = {},
        onRate: (Long) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        val probe = probe(url, userAgent)
        val total = probe.total.takeIf { it > 0 } ?: expected
        val parts = when {
            !probe.rangeable -> 1
            threads <= 1 -> 1
            total in 1L until MIN_PARALLEL_BYTES -> 1
            else -> threads.coerceIn(1, 8)
        }
        if (parts <= 1) {
            stream(url, target, userAgent, onProgress, onRate)
        } else {
            downloadParts(url, target, parts, total, userAgent, onProgress, onRate)
        }
    }

    private data class Probe(val total: Long, val rangeable: Boolean)

    /** 用 `Range: bytes=0-0` 试探，206 说明服务器愿意分段传。 */
    private fun probe(url: String, userAgent: String): Probe {
        var conn: HttpURLConnection? = null
        return try {
            conn = open(url, userAgent, "bytes=0-0")
            val total = if (conn.responseCode == HttpURLConnection.HTTP_PARTIAL) {
                parseContentRange(conn.getHeaderField("Content-Range"))
            } else {
                0L
            }
            Probe(total, total > 0)
        } catch (e: Exception) {
            Probe(0L, false)
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseContentRange(value: String?): Long {
        if (value == null) return 0L
        val slash = value.lastIndexOf('/')
        if (slash < 0) return 0L
        return value.substring(slash + 1).trim().toLongOrNull() ?: 0L
    }

    private fun stream(
        url: String,
        target: File,
        userAgent: String,
        onProgress: (Float) -> Unit,
        onRate: (Long) -> Unit,
    ) {
        val conn = open(url, userAgent, null)
        val startedAt = System.currentTimeMillis()
        try {
            val total = conn.contentLengthLong
            var done = 0L
            val lastPercent = AtomicInteger(-1)
            target.outputStream().use { output ->
                conn.inputStream.use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent.get() && lastPercent.getAndSet(percent) != percent) {
                                onProgress(percent / 100f)
                                val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1)
                                onRate(done * 1000 / elapsed)
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        onProgress(1f)
    }

    private suspend fun downloadParts(
        url: String,
        target: File,
        parts: Int,
        total: Long,
        userAgent: String,
        onProgress: (Float) -> Unit,
        onRate: (Long) -> Unit,
    ) = coroutineScope {
        val chunk = (total + parts - 1) / parts
        val done = AtomicLong(0)
        val startedAt = System.currentTimeMillis()
        val lastPercent = AtomicInteger(-1)
        val partFiles = (0 until parts).map { File(target.parentFile, "${target.name}.p$it") }

        fun publish() {
            val percent = (done.get() * 100 / total).toInt().coerceIn(0, 100)
            if (percent != lastPercent.get() && lastPercent.getAndSet(percent) != percent) {
                onProgress(percent / 100f)
                val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1)
                onRate(done.get() * 1000 / elapsed)
            }
        }

        try {
            (0 until parts).map { index ->
                async(Dispatchers.IO) {
                    val start = index * chunk
                    val end = minOf(total - 1, start + chunk - 1)
                    if (start > end) return@async
                    val conn = open(url, userAgent, "bytes=$start-$end")
                    try {
                        if (conn.responseCode != HttpURLConnection.HTTP_PARTIAL) {
                            error("服务器不支持分片下载（HTTP ${conn.responseCode}）")
                        }
                        conn.inputStream.use { input ->
                            partFiles[index].outputStream().use { output ->
                                val buffer = ByteArray(BUFFER_SIZE)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                    done.addAndGet(read.toLong())
                                    publish()
                                }
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                }
            }.awaitAll()

            target.outputStream().use { output ->
                partFiles.forEach { part ->
                    part.inputStream().use { it.copyTo(output, BUFFER_SIZE) }
                    part.delete()
                }
            }
            if (target.length() < total) error("文件不完整（${target.length()}/$total 字节）")
            onProgress(1f)
        } catch (e: Exception) {
            partFiles.forEach { it.delete() }
            target.delete()
            throw e
        }
    }

    private fun open(url: String, userAgent: String, range: String?): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", userAgent)
        conn.setRequestProperty("Accept", "*/*")
        conn.setRequestProperty("Accept-Encoding", "identity")
        if (range != null) conn.setRequestProperty("Range", range)
        if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
        return conn
    }
}
