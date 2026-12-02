package app.pumpkindroid.engine

import android.content.Context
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
import java.util.zip.GZIPInputStream

data class VanillaVersion(val id: String, val releaseTime: String, val metaUrl: String)

data class InstalledJar(val id: String, val file: File, val sizeBytes: Long)

data class JavaState(
    val jreReady: Boolean = false,
    val jreBusy: Boolean = false,
    val jreProgress: Float = 0f,
    val jreStatus: String = "",
    val jreDetail: String = "",
    val versions: List<VanillaVersion> = emptyList(),
    val checkingVersions: Boolean = false,
    val downloadingJar: String? = null,
    val jarProgress: Float = 0f,
    val installedJars: List<InstalledJar> = emptyList(),
    val message: String? = null,
)

private data class TermuxPackage(
    val path: String,
    val size: Long,
    val depends: List<String>,
)

/**
 * Installs an Android-capable OpenJDK (Termux's openjdk-21 packages, extracted into app storage)
 * and downloads vanilla server jars from Mojang's version manifest.
 */
class JavaManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root = File(appContext.filesDir, "java").apply { mkdirs() }
    private val jreRoot = File(root, "jre")
    private val jarsRoot = File(root, "jars").apply { mkdirs() }
    private val cacheRoot = File(appContext.cacheDir, "java-deb").apply { mkdirs() }

    val javaHome: File get() = javaHomeRoot

    /** The JDK root inside the extracted Termux tree (`lib/jvm/openjdk-*`). */
    private val javaHomeRoot: File
        get() {
            val jvm = File(jreRoot, "lib/jvm")
            return jvm.listFiles()?.firstOrNull { File(it, "bin/java").isFile } ?: jreRoot
        }

    /** Termux can expose java as bin/java or under lib/jvm/<name>/bin/java. */
    val javaBin: File get() = findJavaBin() ?: File(jreRoot, "bin/java")

    private fun findJavaBin(): File? {
        File(jreRoot, "bin/java").takeIf { it.isFile }?.let { return it }
        val jvm = File(jreRoot, "lib/jvm")
        jvm.listFiles()
            ?.asSequence()
            ?.map { File(it, "bin/java") }
            ?.firstOrNull { it.isFile }
            ?.let { return it }
        // Last resort: the archive layout may differ from what we expect.
        return runCatching {
            java.nio.file.Files.walk(jreRoot.toPath(), 6).use { stream ->
                stream
                    .filter { java.nio.file.Files.isRegularFile(it) }
                    .filter {
                        it.fileName?.toString() == "java" && it.parent?.fileName?.toString() == "bin"
                    }
                    .findFirst()
                    .orElse(null)
                    ?.toFile()
            }
        }.getOrNull()
    }

    private fun extractedFileCount(): Int = runCatching {
        java.nio.file.Files.walk(jreRoot.toPath(), 6).use { stream ->
            stream.filter { java.nio.file.Files.isRegularFile(it) }.count().toInt()
        }
    }.getOrDefault(0)

    private val _state = MutableStateFlow(
        JavaState(jreReady = isJreReady(), installedJars = scanJars())
    )
    val state: StateFlow<JavaState> = _state.asStateFlow()

    fun isJreReady(): Boolean = File(jreRoot, ".ready").isFile && findJavaBin() != null

    fun refreshVersions() {
        if (_state.value.checkingVersions) return
        scope.launch {
            _state.update { it.copy(checkingVersions = true, message = null) }
            val versions = runCatching { fetchVersions() }.getOrDefault(emptyList())
            _state.update {
                it.copy(
                    checkingVersions = false,
                    versions = versions,
                    installedJars = scanJars(),
                    message = if (versions.isEmpty()) "无法获取原版版本列表，请检查网络" else it.message,
                )
            }
        }
    }

    fun downloadJre() {
        if (_state.value.jreBusy) return
        scope.launch {
            _state.update { it.copy(jreBusy = true, jreProgress = 0f, jreStatus = "读取软件源…", message = null) }
            try {
                val packages = fetchPackageIndex()
                val installOrder = resolveClosure(packages)
                require(installOrder.contains(ROOT_PACKAGE)) { "软件源里没有 $ROOT_PACKAGE" }

                jreRoot.deleteRecursively()
                jreRoot.mkdirs()

                val totalBytes = installOrder.sumOf { packages.getValue(it).size }.coerceAtLeast(1L)
                var doneBytes = 0L
                installOrder.forEach { name ->
                    val pkg = packages.getValue(name)
                    _state.update { it.copy(jreStatus = "下载 $name…", jreProgress = (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f)) }
                    val deb = File(cacheRoot, "$name.deb")
                    download("https://packages.termux.dev/apt/termux-main/${pkg.path}", deb) { fraction ->
                        val overall = (doneBytes + (pkg.size * fraction).toLong()).toFloat() / totalBytes
                        _state.update { it.copy(jreProgress = overall.coerceIn(0f, 1f)) }
                    }
                    _state.update { it.copy(jreStatus = "解包 $name…") }
                    DebExtractor.extract(deb, jreRoot)
                    doneBytes += pkg.size
                    deb.delete()
                    _state.update { it.copy(jreProgress = (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f)) }
                }

                makeExecutable(File(jreRoot, "bin"))
                makeExecutable(File(jreRoot, "lib"))
                val bin = findJavaBin()
                require(bin != null) {
                    val files = extractedFileCount()
                    val top = jreRoot.list()?.take(6)?.joinToString("/") ?: "空"
                    "解包完成但没有找到 java（文件 $files 个，顶层目录：$top）"
                }
                makeExecutable(bin.parentFile!!)
                bin!!.setExecutable(true, false)

                _state.update { it.copy(jreStatus = "自检中…") }
                val report = selfTest()
                File(jreRoot, ".ready").writeText(System.currentTimeMillis().toString())
                _state.update {
                    it.copy(
                        jreBusy = false,
                        jreReady = true,
                        jreProgress = 1f,
                        jreStatus = "已就绪",
                        jreDetail = report,
                    )
                }
            } catch (e: Exception) {
                jreRoot.deleteRecursively()
                _state.update {
                    it.copy(
                        jreBusy = false,
                        jreReady = false,
                        jreStatus = "",
                        jreDetail = "",
                        message = "JRE 安装失败：${e.message}",
                    )
                }
            }
        }
    }

    fun deleteJre() {
        if (_state.value.jreBusy) return
        jreRoot.deleteRecursively()
        _state.update { it.copy(jreReady = false, jreProgress = 0f, jreStatus = "") }
    }

    fun downloadJar(version: VanillaVersion) {
        if (version.id in _state.value.installedJars.map { it.id }) return
        if (_state.value.downloadingJar != null) return
        scope.launch {
            _state.update { it.copy(downloadingJar = version.id, jarProgress = 0f, message = null) }
            val target = File(jarsRoot, "${version.id}.jar")
            val part = File(jarsRoot, "${version.id}.jar.part")
            try {
                val meta = JSONObject(readText(version.metaUrl))
                val url = meta.getJSONObject("downloads").getJSONObject("server").getString("url")
                download(url, part) { fraction ->
                    _state.update { it.copy(jarProgress = fraction) }
                }
                check(part.renameTo(target)) { "无法保存 jar" }
                _state.update {
                    it.copy(downloadingJar = null, jarProgress = 1f, installedJars = scanJars())
                }
            } catch (e: Exception) {
                part.delete()
                _state.update { it.copy(downloadingJar = null, message = "服务端下载失败：${e.message}") }
            }
        }
    }

    fun deleteJar(id: String) {
        File(jarsRoot, "$id.jar").delete()
        _state.update { it.copy(installedJars = scanJars()) }
    }

    fun jarFile(id: String?): File? {
        if (id.isNullOrBlank()) return null
        return File(jarsRoot, "$id.jar").takeIf { it.isFile }
    }

    private fun fetchVersions(): List<VanillaVersion> {
        val json = JSONObject(readText("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"))
        val array = json.getJSONArray("versions")
        val result = mutableListOf<VanillaVersion>()
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            if (item.optString("type") != "release") continue
            result += VanillaVersion(
                id = item.getString("id"),
                releaseTime = item.optString("release_time").take(10),
                metaUrl = item.getString("url"),
            )
            if (result.size >= 8) break
        }
        return result
    }

    /** Package name -> path, size and dependencies from Termux's Packages index. */
    private fun fetchPackageIndex(): Map<String, TermuxPackage> {
        val conn = open("https://packages.termux.dev/apt/termux-main/dists/stable/main/binary-aarch64/Packages.gz")
        val text = GZIPInputStream(conn.inputStream).bufferedReader().use { it.readText() }
        val result = mutableMapOf<String, TermuxPackage>()
        text.split("\n\n").forEach { block ->
            var name: String? = null
            var filename: String? = null
            var size = 0L
            var depends = emptyList<String>()
            block.lineSequence().forEach { line ->
                when {
                    line.startsWith("Package: ") -> name = line.removePrefix("Package: ").trim()
                    line.startsWith("Filename: ") -> filename = line.removePrefix("Filename: ").trim()
                    line.startsWith("Size: ") -> size = line.removePrefix("Size: ").trim().toLongOrNull() ?: 0L
                    line.startsWith("Depends: ") -> depends = parseDepends(line.removePrefix("Depends: "))
                }
            }
            val key = name ?: return@forEach
            val path = filename ?: return@forEach
            result[key] = TermuxPackage(path = path, size = size, depends = depends)
        }
        return result
    }

    /** Walks Depends transitively so shared libraries the JDK links against are all installed. */
    private fun resolveClosure(index: Map<String, TermuxPackage>): List<String> {
        val ordered = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        val queue = ArrayDeque<String>().apply { add(ROOT_PACKAGE) }
        while (queue.isNotEmpty()) {
            val name = queue.removeFirst()
            if (!seen.add(name)) continue
            val pkg = index[name] ?: continue
            ordered += name
            pkg.depends.forEach { queue.addLast(it) }
        }
        return ordered
    }

    private fun parseDepends(raw: String): List<String> =
        raw.split(',').mapNotNull { part ->
            val first = part.substringBefore('|').trim()
            val name = first.substringBefore('(').trim()
            name.takeIf { it.isNotEmpty() }
        }

    private fun scanJars(): List<InstalledJar> =
        jarsRoot.listFiles { file -> file.isFile && file.name.endsWith(".jar") }.orEmpty()
            .sortedByDescending { it.name }
            .map { InstalledJar(id = it.name.removeSuffix(".jar"), file = it, sizeBytes = it.length()) }

    private fun makeExecutable(dir: File) {
        val files = dir.listFiles().orEmpty()
        files.forEach { file ->
            if (file.isDirectory) {
                makeExecutable(file)
            } else if (file.name.endsWith(".so") ||
                file.parentFile?.name == "bin" ||
                file.name == "jspawnhelper"
            ) {
                file.setExecutable(true, false)
            }
        }
    }

    /**
     * Runs `java -version` after installation. Termux's JDK needs its prefix libraries on
     * LD_LIBRARY_PATH, and on Android 10+ the process may have to go through the system linker.
     * Only a successful self-test marks the runtime as ready, and the raw output is kept for the UI.
     */
    private fun selfTest(): String {
        val bin = javaBin
        val (code, output) = runJava(bin, listOf("-version"))
        if (code != 0) {
            error("Java 自检失败（退出码 $code）：\n${output.trim().takeLast(700)}")
        }
        return output.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: "java -version 通过"
    }

    private fun runJava(bin: File, args: List<String>): Pair<Int, String> {
        val builder = ProcessBuilder(listOf(bin.absolutePath) + args)
            .directory(jreRoot)
            .redirectErrorStream(true)
        builder.environment().putAll(javaEnvironment())
        return try {
            execute(builder)
        } catch (e: Exception) {
            val linker = listOf("/system/bin/linker64", "/system/bin/linker")
                .firstOrNull { File(it).exists() } ?: throw e
            val fallback = ProcessBuilder(listOf(linker, bin.absolutePath) + args)
                .directory(jreRoot)
                .redirectErrorStream(true)
            fallback.environment().putAll(javaEnvironment())
            execute(fallback)
        }
    }

    private fun execute(builder: ProcessBuilder): Pair<Int, String> {
        val process = builder.start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        if (!process.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return -1 to "${text.trim()}\n(自检超时)".trim()
        }
        return process.exitValue() to text
    }

    /** Environment needed by the extracted Termux JDK (prefix libs + JDK libs on the loader path). */
    private fun javaEnvironment(workDir: File = jreRoot): Map<String, String> {
        val home = javaHomeRoot
        val libraryPath = listOf(
            File(jreRoot, "lib"),
            File(home, "lib"),
            File(home, "lib/jli"),
            File(home, "lib/server"),
        ).filter { it.isDirectory }.joinToString(":") { it.absolutePath }
        return mapOf(
            "JAVA_HOME" to home.absolutePath,
            "LD_LIBRARY_PATH" to libraryPath,
            "HOME" to workDir.absolutePath,
            "TMPDIR" to cacheRoot.absolutePath,
            "PATH" to "${File(home, "bin").absolutePath}:/system/bin:/system/xbin",
        )
    }

    private fun download(url: String, target: File, onProgress: (Float) -> Unit) {
        val conn = open(url)
        val total = conn.contentLengthLong
        target.parentFile?.mkdirs()
        var done = 0L
        var lastPublished = 0f
        conn.inputStream.use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(128 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    if (total > 0) {
                        val fraction = (done.toFloat() / total).coerceIn(0f, 1f)
                        if (fraction - lastPublished >= 0.01f) {
                            lastPublished = fraction
                            onProgress(fraction)
                        }
                    }
                }
            }
        }
    }

    private fun readText(url: String): String {
        val conn = open(url)
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    private fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "PumpkinDroid-Android")
        if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
        return conn
    }

    private companion object {
        /**
         * Root Termux package. Dependencies (including the shared libraries the JDK links
         * against) are resolved recursively from the repository index at install time.
         */
        const val ROOT_PACKAGE = "openjdk-21"
    }
}
