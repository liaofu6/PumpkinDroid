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
 * 多线程下载器。
 *
 * - 先探测每个源是否支持 Range 以及大约速度；
 * - 支持 Range 的源按速度分配分段并发下载，某一段的源变慢或断开就保留进度换下一个源续传；
 * - 没有支持 Range 的源时，退回单连接 + 换源续传；
 * - 单源多线程（链接下载、Java 包等）同样支持分片和失败回退。
 */
object MultiDownload {

    private const val MIN_PARALLEL_BYTES = 1024L * 1024L
    private const val MIN_CHUNK_BYTES = 512L * 1024L
    private const val BUFFER_SIZE = 128 * 1024
    private const val CHUNK_BUFFER_SIZE = 64 * 1024
    private const val PROBE_BYTES = 256L * 1024
    private const val PROBE_CONNECT_MS = 8_000
    private const val PROBE_READ_MS = 8_000
    private const val CONNECT_TIMEOUT_MS = 20_000
    private const val READ_TIMEOUT_MS = 30_000

    /** 每个源的探测结果。 */
    private data class SourceInfo(
        val url: String,
        val total: Long,
        val speed: Long,
        val rangeable: Boolean,
    )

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
                        val conn = request(
                            prefix + url,
                            userAgent,
                            "bytes=0-${probeBytes - 1}",
                            budgetMs.toInt().coerceAtLeast(3_000),
                            budgetMs.toInt().coerceAtLeast(3_000),
                        )
                        try {
                            if (conn.responseCode !in 200..299) return@runCatching 0L
                            if (looksLikeHtml(conn)) return@runCatching 0L
                            var received = 0L
                            conn.inputStream.use { input ->
                                val buffer = ByteArray(32 * 1024)
                                while (received < probeBytes) {
                                    val want = minOf(buffer.size.toLong(), probeBytes - received).toInt()
                                    val read = input.read(buffer, 0, want)
                                    if (read < 0) break
                                    received += read
                                }
                            }
                            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1)
                            received * 1000 / elapsed
                        } finally {
                            runCatching { conn.disconnect() }
                        }
                    }.getOrDefault(0L)
                } ?: 0L
                prefix to speed
            }
        }.awaitAll()
        val ranked = results.filter { it.second > 0 }.sortedByDescending { it.second }
        if (ranked.isEmpty()) prefixes else ranked.map { it.first }
    }

    /**
     * 单链接下载：探测支持 Range 就分片并发，否则单连接流式。
     * 分片失败时会自动退回单连接整文件下载。
     */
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
        val info = runCatching { probeOne(url, userAgent) }.getOrNull()
            ?: SourceInfo(url, 0, 0, false)
        val total = if (info.total > 0) info.total else expected
        val maxPartsBySize = maxOf(1L, total / MIN_CHUNK_BYTES).toInt().coerceAtMost(8)
        val parts = when {
            !info.rangeable -> 1
            threads <= 1 -> 1
            total in 1L until MIN_PARALLEL_BYTES -> 1
            else -> threads.coerceIn(1, 8).coerceAtMost(maxPartsBySize)
        }
        if (parts <= 1) {
            stream(url, target, userAgent, onProgress, onRate, total)
        } else {
            try {
                downloadParts(url, target, parts, total, userAgent, onProgress, onRate)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 分片可能被镜像打断，退回单连接整文件下载
                target.delete()
                stream(url, target, userAgent, onProgress, onRate, total)
            }
        }
    }

    /**
     * 多源下载：先并行探测所有源，支持 Range 的源按速度分配分段同时下载；
     * 没有支持 Range 的源（或分片失败）时退回“单连接 + 换源续传”。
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
        val distinct = urls.distinct()
        val infos = probeSources(distinct, userAgent)
        val total = chooseTotal(expected, infos)
        val rangeable = infos
            .filter { it.rangeable && it.total > 0 && (total <= 0 || it.total == total) }
            .sortedByDescending { it.speed }
        val others = infos
            .filter { info -> rangeable.none { it.url == info.url } }
            .sortedByDescending { it.speed }
            .map { it.url }

        if (rangeable.isNotEmpty() && total >= MIN_PARALLEL_BYTES) {
            try {
                chunkedDownload(rangeable, total, target, chunks, userAgent, onProgress, onRate, onSource)
                return@withContext
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 分片失败：清理后走单连接续传兜底
                target.delete()
            }
        }

        val fallbackUrls = (rangeable.map { it.url } + others).ifEmpty { distinct }
        downloadResumable(
            urls = fallbackUrls,
            target = target,
            expected = total,
            userAgent = userAgent,
            onProgress = onProgress,
            onRate = onRate,
            onSource = onSource,
        )
    }

    /**
     * 单连接多源续传：某个源中途变慢或断开就保留已下载部分，换下一个源从断点继续。
     * 源不支持续传时先下到临时文件，成功后再替换，绝不会把已有进度清空。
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
        var total = expected
        val failures = mutableListOf<String>()
        val fresh = File(target.parentFile, "${target.name}.fresh")

        for (rawUrl in urls.distinct()) {
            if (total <= 0) {
                total = runCatching { probeOne(rawUrl, userAgent).total }.getOrDefault(0L)
            }
            val offset = if (target.isFile) target.length() else 0L
            if (total > 0 && offset >= total) {
                onProgress(1f)
                return@withContext
            }
            fresh.delete()
            try {
                onSource(rawUrl)
                val conn = request(rawUrl, userAgent, if (offset > 0) "bytes=$offset-" else null)
                try {
                    if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                    if (looksLikeHtml(conn)) error("该源返回了网页，可能被拦截")

                    val partial = conn.responseCode == HttpURLConnection.HTTP_PARTIAL
                    val rangeStart = if (partial) {
                        parseContentRange(conn.getHeaderField("Content-Range"))?.first
                    } else {
                        null
                    }
                    // 只有服务器明确从 offset 开始返回 206 才接着写，否则下到临时文件避免破坏已有进度
                    val append = offset > 0 && partial && rangeStart == offset
                    val sink = if (append) target else fresh
                    val startOffset = if (append) offset else 0L

                    RandomAccessFile(sink, "rw").use { out ->
                        out.setLength(startOffset)
                        out.seek(startOffset)
                        conn.inputStream.use { input ->
                            val buffer = ByteArray(BUFFER_SIZE)
                            var done = startOffset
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
                                        error("速度过低（${rate / 1024} KB/s）")
                                    }
                                }
                            }
                        }
                    }

                    if (sink == fresh) {
                        if (target.exists()) target.delete()
                        if (!fresh.renameTo(target)) {
                            fresh.inputStream().use { input ->
                                target.outputStream().use { output -> input.copyTo(output, BUFFER_SIZE) }
                            }
                            fresh.delete()
                        }
                    }
                    val length = if (target.isFile) target.length() else 0L
                    if (total <= 0 || length >= total) {
                        onProgress(1f)
                        return@withContext
                    }
                    failures += "${hostOf(rawUrl)}: 只收到 $length/$total 字节"
                } finally {
                    runCatching { conn.disconnect() }
                }
            } catch (e: CancellationException) {
                fresh.delete()
                throw e
            } catch (e: Exception) {
                fresh.delete()
                failures += "${hostOf(rawUrl)}: ${e.message ?: e.javaClass.simpleName}"
            }
        }

        val length = if (target.isFile) target.length() else 0L
        val detail = failures.joinToString("；").ifBlank { "所有源都不可用" }
        if (total > 0) error("下载不完整（$length/$total 字节）：$detail")
        error("下载失败：$detail")
    }

    /** 多源分段下载：按测速分配段数，不同源同时下载不同段，段内失败自动换源续传。 */
    private suspend fun chunkedDownload(
        sources: List<SourceInfo>,
        total: Long,
        target: File,
        desiredChunks: Int,
        userAgent: String,
        onProgress: (Float) -> Unit,
        onRate: (Long) -> Unit,
        onSource: (String) -> Unit,
    ) = coroutineScope {
        val maxPartsBySize = (total / MIN_CHUNK_BYTES).coerceAtLeast(1L).toInt()
        val partCount = desiredChunks.coerceIn(2, 16).coerceAtMost(maxPartsBySize)
        val chunkCount = partCount.coerceAtLeast(1)
        val chunkSize = (total + chunkCount - 1) / chunkCount

        // 按速度权重分配段数：越快的源分到的段越多
        val weights = sources.map { maxOf(1L, it.speed / (64 * 1024)) }
        val assigned = IntArray(sources.size)
        val schedule = IntArray(chunkCount)
        for (i in 0 until chunkCount) {
            var best = 0
            var bestScore = -1.0
            for (j in sources.indices) {
                val score = weights[j].toDouble() / (assigned[j] + 1)
                if (score > bestScore) {
                    bestScore = score
                    best = j
                }
            }
            schedule[i] = best
            assigned[best]++
        }

        val partFiles = (0 until chunkCount).map { File(target.parentFile, "${target.name}.c$it") }
        partFiles.forEach { it.delete() }
        target.delete()

        val done = AtomicLong(0)
        val lastPercent = AtomicInteger(-1)

        fun publish() {
            val percent = (done.get() * 100 / total).toInt().coerceIn(0, 100)
            if (lastPercent.getAndSet(percent) != percent) onProgress(percent / 100f)
        }

        suspend fun fetchPart(index: Int) {
            val start = index.toLong() * chunkSize
            val end = minOf(total - 1, start + chunkSize - 1)
            if (start > end) return
            val need = end - start + 1
            val file = partFiles[index]
            val maxAttempts = sources.size + 3
            var attempt = 0
            var lastMessage = ""
            while (file.length() < need && attempt < maxAttempts) {
                val source = sources[(schedule[index] + attempt) % sources.size]
                val have = file.length()
                val from = start + have
                val want = need - have
                try {
                    onSource(source.url)
                    val conn = request(source.url, userAgent, "bytes=$from-$end")
                    try {
                        if (conn.responseCode != HttpURLConnection.HTTP_PARTIAL) {
                            error("HTTP ${conn.responseCode}")
                        }
                        if (looksLikeHtml(conn)) error("该源返回了网页，可能被拦截")
                        val range = parseContentRange(conn.getHeaderField("Content-Range"))
                        if (range != null && range.first != from) {
                            error("Content-Range 起点不一致（${range.first} != $from）")
                        }
                        conn.inputStream.use { input ->
                            RandomAccessFile(file, "rw").use { out ->
                                out.seek(have)
                                val buffer = ByteArray(CHUNK_BUFFER_SIZE)
                                var written = 0L
                                var windowStart = System.currentTimeMillis()
                                var windowBytes = 0L
                                var slowSeconds = 0
                                while (written < want) {
                                    val wantRead = minOf(buffer.size.toLong(), want - written).toInt()
                                    val read = input.read(buffer, 0, wantRead)
                                    if (read < 0) break
                                    out.write(buffer, 0, read)
                                    written += read
                                    done.addAndGet(read.toLong())
                                    publish()
                                    windowBytes += read
                                    val elapsed = System.currentTimeMillis() - windowStart
                                    if (elapsed >= 1000) {
                                        val rate = windowBytes * 1000 / elapsed
                                        windowStart = System.currentTimeMillis()
                                        windowBytes = 0
                                        slowSeconds = if (rate < 30 * 1024) slowSeconds + 1 else 0
                                        if (slowSeconds >= 5) error("速度过低（${rate / 1024} KB/s）")
                                    }
                                }
                            }
                        }
                    } finally {
                        runCatching { conn.disconnect() }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastMessage = e.message ?: e.javaClass.simpleName
                }
                attempt++
            }
            if (file.length() < need) {
                error("分段 ${index + 1} 不完整（${file.length()}/$need 字节）：$lastMessage")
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
            (0 until chunkCount).map { index -> async { fetchPart(index) } }.awaitAll()
            target.outputStream().use { output ->
                partFiles.forEach { part ->
                    part.inputStream().use { it.copyTo(output, BUFFER_SIZE) }
                    part.delete()
                }
            }
            if (target.length() != total) error("文件不完整（${target.length()}/$total 字节）")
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
    private suspend fun probeSources(urls: List<String>, userAgent: String): List<SourceInfo> = coroutineScope {
        urls.distinct().map { url ->
            async(Dispatchers.IO) {
                withTimeoutOrNull(PROBE_CONNECT_MS.toLong() + PROBE_READ_MS + 4_000) {
                    runCatching { probeOne(url, userAgent) }.getOrNull()
                } ?: SourceInfo(url, 0, 0, false)
            }
        }.awaitAll()
    }

    private fun probeOne(url: String, userAgent: String): SourceInfo {
        val started = System.currentTimeMillis()
        val conn = request(
            url,
            userAgent,
            "bytes=0-${PROBE_BYTES - 1}",
            PROBE_CONNECT_MS,
            PROBE_READ_MS,
        )
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_PARTIAL && code != HttpURLConnection.HTTP_OK) {
                return SourceInfo(url, 0, 0, false)
            }
            if (looksLikeHtml(conn)) return SourceInfo(url, 0, 0, false)

            val range = if (code == HttpURLConnection.HTTP_PARTIAL) {
                parseContentRange(conn.getHeaderField("Content-Range"))
            } else {
                null
            }
            val total = when {
                range != null && range.second > 0 -> range.second
                code == HttpURLConnection.HTTP_OK && conn.contentLengthLong > 0 -> conn.contentLengthLong
                else -> 0L
            }
            val rangeable = code == HttpURLConnection.HTTP_PARTIAL &&
                range != null && range.first == 0L && range.second > 0

            var received = 0L
            conn.inputStream.use { input ->
                val buffer = ByteArray(32 * 1024)
                while (received < PROBE_BYTES) {
                    val want = minOf(buffer.size.toLong(), PROBE_BYTES - received).toInt()
                    val read = input.read(buffer, 0, want)
                    if (read < 0) break
                    received += read
                }
            }
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1)
            return SourceInfo(url, total, received * 1000 / elapsed, rangeable)
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun chooseTotal(expected: Long, infos: List<SourceInfo>): Long {
        if (expected > 0) return expected
        return infos.map { it.total }.filter { it > 0 }.maxOrNull() ?: 0L
    }

    /** 解析 `Content-Range: bytes start-end/total`，返回 (start, total)，total 未知为 -1。 */
    private fun parseContentRange(value: String?): Pair<Long, Long>? {
        if (value == null) return null
        val body = value.trim().removePrefix("bytes").trim()
        val slash = body.lastIndexOf('/')
        if (slash < 0) return null
        val rangePart = body.substring(0, slash).trim()
        val totalPart = body.substring(slash + 1).trim()
        val start = rangePart.substringBefore('-').trim().toLongOrNull() ?: return null
        val total = totalPart.toLongOrNull() ?: -1L
        return start to total
    }

    private fun stream(
        url: String,
        target: File,
        userAgent: String,
        onProgress: (Float) -> Unit,
        onRate: (Long) -> Unit,
        expected: Long = 0L,
    ) {
        val conn = open(url, userAgent, null)
        val startedAt = System.currentTimeMillis()
        try {
            if (looksLikeHtml(conn) && !isHtmlTarget(target)) {
                error("服务器返回了网页而不是文件（可能被镜像拦截）")
            }
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: expected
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
            if (total > 0 && done < total) error("下载不完整（$done/$total 字节）")
        } finally {
            runCatching { conn.disconnect() }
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
        val lastPercent = AtomicInteger(-1)
        val partFiles = (0 until parts).map { File(target.parentFile, "${target.name}.p$it") }
        partFiles.forEach { it.delete() }
        target.delete()

        fun publish() {
            val percent = (done.get() * 100 / total).toInt().coerceIn(0, 100)
            if (lastPercent.getAndSet(percent) != percent) onProgress(percent / 100f)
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
            (0 until parts).map { index ->
                async(Dispatchers.IO) {
                    val start = index.toLong() * chunk
                    val end = minOf(total - 1, start + chunk - 1)
                    if (start > end) return@async
                    val need = end - start + 1
                    val file = partFiles[index]
                    val conn = open(url, userAgent, "bytes=$start-$end")
                    try {
                        if (conn.responseCode != HttpURLConnection.HTTP_PARTIAL) {
                            error("服务器不支持分片下载（HTTP ${conn.responseCode}）")
                        }
                        if (looksLikeHtml(conn)) error("服务器返回了网页而不是文件")
                        val range = parseContentRange(conn.getHeaderField("Content-Range"))
                        if (range != null && range.first != start) {
                            error("Content-Range 起点不一致（${range.first} != $start）")
                        }
                        conn.inputStream.use { input ->
                            RandomAccessFile(file, "rw").use { out ->
                                out.setLength(0)
                                out.seek(0)
                                val buffer = ByteArray(CHUNK_BUFFER_SIZE)
                                var written = 0L
                                while (written < need) {
                                    val wantRead = minOf(buffer.size.toLong(), need - written).toInt()
                                    val read = input.read(buffer, 0, wantRead)
                                    if (read < 0) break
                                    out.write(buffer, 0, read)
                                    written += read
                                    done.addAndGet(read.toLong())
                                    publish()
                                }
                            }
                        }
                        if (file.length() != need) {
                            error("分段 ${index + 1} 下载不完整（${file.length()}/$need 字节）")
                        }
                    } finally {
                        runCatching { conn.disconnect() }
                    }
                }
            }.awaitAll()

            target.outputStream().use { output ->
                partFiles.forEach { part ->
                    part.inputStream().use { it.copyTo(output, BUFFER_SIZE) }
                    part.delete()
                }
            }
            if (target.length() != total) error("文件不完整（${target.length()}/$total 字节）")
            onProgress(1f)
        } catch (e: Exception) {
            partFiles.forEach { it.delete() }
            target.delete()
            throw e
        } finally {
            ticker.cancel()
        }
    }

    private fun request(
        url: String,
        userAgent: String,
        range: String?,
        connectMs: Int = CONNECT_TIMEOUT_MS,
        readMs: Int = READ_TIMEOUT_MS,
    ): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = connectMs
        conn.readTimeout = readMs
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", userAgent)
        conn.setRequestProperty("Accept", "*/*")
        conn.setRequestProperty("Accept-Encoding", "identity")
        if (range != null) conn.setRequestProperty("Range", range)
        return conn
    }

    private fun open(url: String, userAgent: String, range: String?): HttpURLConnection {
        val conn = request(url, userAgent, range)
        val code = runCatching { conn.responseCode }.getOrElse {
            runCatching { conn.disconnect() }
            throw it
        }
        if (code !in 200..299) {
            runCatching { conn.disconnect() }
            error("HTTP $code")
        }
        return conn
    }

    private fun looksLikeHtml(conn: HttpURLConnection): Boolean {
        val type = conn.contentType?.lowercase() ?: return false
        return type.startsWith("text/html")
    }

    private fun isHtmlTarget(file: File): Boolean {
        val name = file.name.lowercase()
        return name.endsWith(".html") || name.endsWith(".htm")
    }

    private fun hostOf(url: String): String =
        runCatching { URL(url).host }.getOrDefault(url).removePrefix("www.")
}
