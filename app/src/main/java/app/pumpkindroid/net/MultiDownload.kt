package app.pumpkindroid.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.RandomAccessFile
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
    private const val PROBE_BYTES = 256L * 1024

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

    /**
     * 分源断点续传下载：某个源中途变慢或断开时保留已下载部分，换下一个源从断点继续。
     * 服务器支持 Range 时真正续传，不支持则重新开始。任一源跑完就结束。
     */
    suspend fun downloadResumable(
        urls: List<String>,
        target: File,
        expected: Long = 0L,
        userAgent: String = "PumpkinDroid-Android",
        minRate: Long = 40L * 1024,
        stallWindowMs: Long = 6000,
        onProgress: (Float) -> Unit = {},
        onRate: (Long) -> Unit = {},
        onSource: (String) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        if (!target.exists()) target.createNewFile()
        var total = expected
        var lastError: Exception? = null
        for (url in urls) {
            if (total <= 0) total = probe(url, userAgent).total
            var offset = target.length()
            if (total > 0 && offset >= total) break
            try {
                onSource(url)
                val conn = open(url, userAgent, if (offset > 0) "bytes=$offset-" else null)
                val partial = conn.responseCode == HttpURLConnection.HTTP_PARTIAL
                if (offset > 0 && !partial) {
                    // 这个源不懂断点续传，只能从头来
                    target.delete()
                    target.createNewFile()
                    offset = 0
                }
                try {
                    conn.inputStream.use { input ->
                        RandomAccessFile(target, "rw").use { out ->
                            out.seek(offset)
                            val buffer = ByteArray(BUFFER_SIZE)
                            var done = offset
                            var windowStart = System.currentTimeMillis()
                            var windowBytes = 0L
                            var slowSeconds = 0
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                                done += read
                                windowBytes += read
                                if (total > 0) {
                                    onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                                }
                                val elapsed = System.currentTimeMillis() - windowStart
                                if (elapsed >= 1000) {
                                    val rate = windowBytes * 1000 / elapsed
                                    onRate(rate)
                                    windowStart = System.currentTimeMillis()
                                    windowBytes = 0
                                    slowSeconds = if (rate < minRate) slowSeconds + 1 else 0
                                    if (slowSeconds * 1000 >= stallWindowMs) {
                                        throw StalledSourceException("$url 速度过低（${rate / 1024} KB/s）")
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
                if (total <= 0 || target.length() >= total) {
                    onProgress(1f)
                    return@withContext
                }
            } catch (e: StalledSourceException) {
                // 保留已下载部分，交给下一个源续传
                lastError = e
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                lastError = e
            }
        }
        if (total > 0 && target.length() < total) {
            error("下载不完整（${target.length()}/$total 字节）：${lastError?.message ?: "所有源都不可用"}")
        }
        onProgress(1f)
    }

    private data class SourceProbe(
        val url: String,
        val total: Long,
        val speed: Long,
        val rangeable: Boolean,
    )

    /**
     * 多源分段下载：把文件切成若干段，按各镜像的实测速度分配段数，不同镜像同时下载不同段，
     * 某一段的源变慢就换下一个源从该段断点继续。只有支持 Range 的源才会参与。
     */
    suspend fun multiSourceDownload(
        urls: List<String>,
        target: File,
        expected: Long = 0L,
        chunks: Int = 8,
        userAgent: String = "PumpkinDroid-Android",
        onProgress: (Float) -> Unit = {},
        onRate: (Long) -> Unit = {},
        onSource: (String) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        val probes = probeSources(urls, userAgent)
        val usable = probes.filter { it.rangeable && it.total > 0 }
        val total = usable.maxOfOrNull { it.total }?.takeIf { it > 0 } ?: expected
        if (usable.isEmpty() || total <= 0 || total < MIN_PARALLEL_BYTES) {
            // 没有支持分段的源，退回“单连接 + 换源续传”
            downloadResumable(
                urls = urls,
                target = target,
                expected = expected,
                userAgent = userAgent,
                onProgress = onProgress,
                onRate = onRate,
            )
            return@withContext
        }

        val partCount = chunks.coerceIn(2, 16)
        val chunkSize = (total + partCount - 1) / partCount

        // 按测速结果分配：越快的镜像分到越多段
        val weights = usable.map { maxOf(1L, it.speed / (64 * 1024)) }
        val pool = weights.toMutableList()
        val schedule = IntArray(partCount)
        for (index in 0 until partCount) {
            val pick = pool.indices.maxByOrNull { pool[it] } ?: 0
            schedule[index] = pick
            pool[pick] = pool[pick] - 1
        }

        val partFiles = (0 until partCount).map { File(target.parentFile, "${target.name}.c$it") }
        partFiles.forEach { it.delete() }
        if (target.exists()) target.delete()

        val done = AtomicLong(0)
        val lastPercent = AtomicInteger(-1)

        fun publishProgress() {
            val percent = (done.get() * 100 / total).toInt().coerceIn(0, 100)
            if (lastPercent.getAndSet(percent) != percent) onProgress(percent / 100f)
        }

        suspend fun fetchPart(index: Int) {
            val start = index.toLong() * chunkSize
            val end = minOf(total - 1, start + chunkSize - 1)
            if (start > end) return
            val file = partFiles[index]
            val need = end - start + 1
            var attempt = 0
            var lastError: Exception? = null
            while (file.length() < need) {
                val source = usable[(schedule[index] + attempt) % usable.size]
                val from = start + file.length()
                if (from > end) break
                val before = file.length()
                try {
                    onSource(source.url)
                    val conn = open(source.url, userAgent, "bytes=$from-$end")
                    if (conn.responseCode != HttpURLConnection.HTTP_PARTIAL) {
                        error("HTTP ${conn.responseCode}")
                    }
                    try {
                        conn.inputStream.use { input ->
                            RandomAccessFile(file, "rw").use { out ->
                                out.seek(out.length())
                                val buffer = ByteArray(64 * 1024)
                                var windowStart = System.currentTimeMillis()
                                var windowBytes = 0L
                                var slowSeconds = 0
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    out.write(buffer, 0, read)
                                    done.addAndGet(read.toLong())
                                    publishProgress()
                                    windowBytes += read
                                    val elapsed = System.currentTimeMillis() - windowStart
                                    if (elapsed >= 1000) {
                                        val rate = windowBytes * 1000 / elapsed
                                        windowStart = System.currentTimeMillis()
                                        windowBytes = 0
                                        slowSeconds = if (rate < 30 * 1024) slowSeconds + 1 else 0
                                        if (slowSeconds >= 5) error("这个源太慢，换一个")
                                    }
                                }
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    lastError = e
                    attempt++
                    if (attempt > usable.size + 2) throw e
                }
                if (file.length() <= before) {
                    attempt++
                    if (attempt > usable.size + 2) {
                        error("分段 ${index + 1} 无法继续：${lastError?.message ?: "没有收到数据"}")
                    }
                }
            }
            if (file.length() < need) {
                error("分段 ${index + 1} 下载不完整：${lastError?.message ?: ""}")
            }
        }

        val ticker = launch {
            var last = 0L
            while (isActive) {
                delay(1000)
                val current = done.get()
                onRate(current - last)
                last = current
            }
        }
        try {
            coroutineScope {
                (0 until partCount).map { index -> async { fetchPart(index) } }.awaitAll()
            }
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
        } finally {
            ticker.cancel()
        }
    }

    /** 并行探测每个源：总大小、是否支持 Range、前 256 KB 的实测速度。 */
    private suspend fun probeSources(urls: List<String>, userAgent: String): List<SourceProbe> = coroutineScope {
        urls.distinct().map { url ->
            async(Dispatchers.IO) {
                withTimeoutOrNull(9000) {
                    runCatching {
                        val started = System.currentTimeMillis()
                        val conn = open(url, userAgent, "bytes=0-${PROBE_BYTES - 1}")
                        if (conn.responseCode != HttpURLConnection.HTTP_PARTIAL) {
                            conn.disconnect()
                            return@runCatching SourceProbe(url, 0, 0, false)
                        }
                        val total = parseContentRange(conn.getHeaderField("Content-Range"))
                        var received = 0L
                        try {
                            conn.inputStream.use { input ->
                                val buffer = ByteArray(32 * 1024)
                                while (received < PROBE_BYTES) {
                                    val want = minOf(buffer.size.toLong(), PROBE_BYTES - received).toInt()
                                    val read = input.read(buffer, 0, want)
                                    if (read < 0) break
                                    received += read
                                }
                            }
                        } finally {
                            conn.disconnect()
                        }
                        val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1)
                        SourceProbe(url, total, received * 1000 / elapsed, total > 0)
                    }.getOrDefault(SourceProbe(url, 0, 0, false))
                } ?: SourceProbe(url, 0, 0, false)
            }
        }.awaitAll()
    }

    private class StalledSourceException(message: String) : Exception(message)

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
