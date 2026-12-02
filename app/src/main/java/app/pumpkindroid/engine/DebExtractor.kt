package app.pumpkindroid.engine

import org.tukaani.xz.XZInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.GZIPInputStream

/**
 * Minimal .deb reader: ar container -> data.tar.{xz,gz} -> tar entries.
 *
 * Termux packages store files under `data/data/com.termux/files/usr/`; that prefix is stripped so
 * the tree can be unpacked into an app-private directory and used as JAVA_HOME.
 */
object DebExtractor {

    private const val TERMUX_PREFIX = "data/data/com.termux/files/usr/"
    private const val AR_MAGIC = "!<arch>\n"

    fun extract(deb: File, dest: File) {
        dest.mkdirs()
        RandomAccessFile(deb, "r").use { raf ->
            val magic = ByteArray(8)
            raf.readFully(magic)
            require(String(magic, Charsets.US_ASCII) == AR_MAGIC) { "不是有效的 deb 文件" }

            while (raf.filePointer + 60 <= raf.length()) {
                val header = ByteArray(60)
                raf.readFully(header)
                // ar pads names with spaces and terminates them with '/', e.g. "data.tar.xz/".
                val name = String(header, 0, 16, Charsets.US_ASCII).trim().trimEnd('/')
                val size = String(header, 48, 10, Charsets.US_ASCII).trim().toLongOrNull() ?: break
                val start = raf.filePointer
                if (name.startsWith("data.tar")) {
                    val limited = LimitedInputStream(raf, size)
                    val payload: InputStream = when {
                        name.endsWith(".xz") -> XZInputStream(limited)
                        name.endsWith(".gz") -> GZIPInputStream(limited)
                        else -> error("不支持的压缩格式：$name")
                    }
                    payload.use { extractTar(it, dest) }
                    return
                }
                raf.seek(start + size + (size % 2))
            }
            error("deb 里没有找到 data.tar")
        }
    }

    private fun extractTar(input: InputStream, dest: File) {
        val root = dest.canonicalFile
        val header = ByteArray(512)
        var pendingName: String? = null
        var pendingLink: String? = null

        while (readFully(input, header)) {
            if (header.all { it == 0.toByte() }) break

            val rawName = String(header, 0, 100, Charsets.UTF_8).trimEnd('\u0000')
            val prefix = String(header, 345, 155, Charsets.UTF_8).trimEnd('\u0000')
            val headerName = if (prefix.isEmpty()) rawName else "$prefix/$rawName"
            val headerLink = String(header, 157, 100, Charsets.UTF_8).trimEnd('\u0000')

            val size = String(header, 124, 12, Charsets.US_ASCII)
                .trim { it == ' ' || it == '\u0000' }
                .toLongOrNull(8) ?: 0L
            val type = header[156].toInt().toChar()
            val padded = (size + 511) / 512 * 512

            when (type) {
                // GNU long name / long link, and PAX headers: the real path is stored in the
                // payload, and the following header only carries a truncated name.
                'L' -> {
                    pendingName = readText(input, size)
                    skipFully(input, padded - size)
                }
                'K' -> {
                    pendingLink = readText(input, size)
                    skipFully(input, padded - size)
                }
                'x', 'X' -> {
                    val pax = parsePax(readText(input, size))
                    pax["path"]?.let { pendingName = it }
                    pax["linkpath"]?.let { pendingLink = it }
                    skipFully(input, padded - size)
                }
                'g' -> skipFully(input, padded)
                else -> {
                    val name = pendingName ?: headerName
                    val linkName = pendingLink ?: headerLink
                    pendingName = null
                    pendingLink = null

                    val relative = normalize(name)
                    if (relative == null) {
                        skipFully(input, padded)
                        continue
                    }

                    when (type) {
                        '0', '\u0000', '7' -> {
                            val target = File(root, relative)
                            if (!target.canonicalPath.startsWith(root.canonicalPath + File.separator)) {
                                skipFully(input, padded)
                                continue
                            }
                            target.parentFile?.mkdirs()
                            if (java.nio.file.Files.isSymbolicLink(target.toPath())) {
                                runCatching { java.nio.file.Files.delete(target.toPath()) }
                            }
                            target.outputStream().use { out ->
                                copyLimited(input, out, size)
                            }
                            skipFully(input, padded - size)
                        }
                        '5' -> {
                            File(root, relative).mkdirs()
                            skipFully(input, padded)
                        }
                        '2' -> {
                            runCatching {
                                val target = File(root, relative)
                                target.parentFile?.mkdirs()
                                // Termux packages mix absolute (/data/data/com.termux/files/usr/...)
                                // and relative (../lib/jvm/...) links. A relative link must stay
                                // relative, otherwise it resolves outside the extracted tree.
                                val linkPath = if (linkName.startsWith("/")) {
                                    val stripped = normalize(linkName)
                                    if (stripped == null) target.toPath() else File(root, stripped).toPath()
                                } else {
                                    java.nio.file.Paths.get(linkName)
                                }
                                if (java.nio.file.Files.exists(
                                        target.toPath(),
                                        java.nio.file.LinkOption.NOFOLLOW_LINKS,
                                    )
                                ) {
                                    java.nio.file.Files.delete(target.toPath())
                                }
                                Files.createSymbolicLink(target.toPath(), linkPath)
                            }
                            skipFully(input, padded)
                        }
                        '1' -> {
                            runCatching {
                                val target = File(root, relative)
                                target.parentFile?.mkdirs()
                                val existing = if (linkName.startsWith("/")) {
                                    File(root, normalize(linkName) ?: linkName)
                                } else {
                                    File(target.parentFile, linkName)
                                }
                                if (existing.exists()) Files.createLink(target.toPath(), existing.toPath())
                            }
                            skipFully(input, padded)
                        }
                        else -> skipFully(input, padded)
                    }
                }
            }
        }
    }

    private fun readText(input: InputStream, size: Long): String {
        if (size <= 0) return ""
        val bytes = ByteArray(size.toInt())
        readFully(input, bytes)
        return String(bytes, Charsets.UTF_8).trimEnd('\u0000')
    }

    /** Parses PAX extended header records: "<length> <key>=<value>\n". */
    private fun parsePax(text: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var index = 0
        while (index < text.length) {
            val space = text.indexOf(' ', index)
            if (space < 0) break
            val length = text.substring(index, space).toIntOrNull() ?: break
            if (length <= 0) break
            val end = minOf(index + length, text.length)
            val record = text.substring(space + 1, end).trimEnd('\n')
            val equals = record.indexOf('=')
            if (equals > 0) result[record.substring(0, equals)] = record.substring(equals + 1)
            index = end
        }
        return result
    }

    /** Returns the path relative to the Termux prefix, or null when the entry must be skipped. */
    private fun normalize(raw: String): String? {
        var path = raw.replace('\\', '/')
        while (path.startsWith("./")) path = path.removePrefix("./")
        path = path.removePrefix("/")
        if (!path.startsWith(TERMUX_PREFIX)) return null
        path = path.removePrefix(TERMUX_PREFIX)
        val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." }) return null
        return parts.joinToString(File.separator)
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Boolean {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read < 0) return false
            offset += read
        }
        return true
    }

    private fun copyLimited(input: InputStream, out: java.io.OutputStream, size: Long) {
        val buffer = ByteArray(64 * 1024)
        var remaining = size
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) throw IOException("tar 数据意外结束")
            out.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun skipFully(input: InputStream, count: Long) {
        var remaining = count
        val buffer = ByteArray(8192)
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) return
            remaining -= read
        }
    }

    private class LimitedInputStream(
        private val raf: RandomAccessFile,
        private var remaining: Long,
    ) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val value = raf.read()
            if (value >= 0) remaining--
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (remaining <= 0) return -1
            val toRead = minOf(length.toLong(), remaining).toInt()
            val read = raf.read(buffer, offset, toRead)
            if (read > 0) remaining -= read
            return read
        }
    }
}
