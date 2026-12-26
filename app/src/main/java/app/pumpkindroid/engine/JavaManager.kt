package app.pumpkindroid.engine

import android.content.Context
import app.pumpkindroid.data.Loc
import app.pumpkindroid.data.SourceSettings
import app.pumpkindroid.net.MultiDownload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    val jreSpeed: String = "",
    val variant: Int = 21,
    val installedVariant: Int? = null,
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
class JavaManager(context: Context, private val sources: SourceSettings) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root = File(appContext.filesDir, "java").apply { mkdirs() }
    private val jreRoot = File(root, "jre")
    private val jarsRoot = File(root, "jars").apply { mkdirs() }
    private val cacheRoot = File(appContext.cacheDir, "java-deb").apply { mkdirs() }
    private val logFile = File(root, "install.log")
    private val prefs = appContext.getSharedPreferences("java_runtime", Context.MODE_PRIVATE)

    /** 当前选择的 JDK 大版本；新版 Minecraft 服务端需要更新的 Java。 */
    fun variant(): Int = prefs.getInt(KEY_VARIANT, 21)

    fun setVariant(value: Int) {
        prefs.edit().putInt(KEY_VARIANT, value).apply()
        _state.update {
            it.copy(
                variant = value,
                jreReady = isJreReady(),
                installedVariant = installedVariant(),
            )
        }
    }

    private fun installedVariant(): Int? = runCatching {
        File(jreRoot, ".ready").takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull()
    }.getOrNull()

    /** Mirror picked when the package index was last read successfully. */
    private var activeBase: String = MIRRORS.first()

    val javaHome: File get() = javaHomeRoot

    /** The JDK root inside the extracted Termux tree (`lib/jvm/openjdk-*`). */
    private val javaHomeRoot: File
        get() {
            val preferred = File(jreRoot, "lib/jvm/openjdk-${variant()}")
            if (File(preferred, "bin/java").isFile) return preferred
            val jvm = File(jreRoot, "lib/jvm")
            return jvm.listFiles()?.firstOrNull { File(it, "bin/java").isFile } ?: jreRoot
        }

    /** Termux can expose java as bin/java or under lib/jvm/<name>/bin/java. */
    val javaBin: File get() = findJavaBin() ?: File(jreRoot, "bin/java")

    private fun findJavaBin(): File? {
        val candidates = buildList {
            val preferred = File(jreRoot, "lib/jvm/openjdk-${variant()}")
            add(File(preferred, "bin/java"))
            File(jreRoot, "lib/jvm").listFiles()?.forEach { jvm ->
                add(File(jvm, "bin/java"))
                add(File(jvm, "jre/bin/java"))
            }
            add(File(jreRoot, "bin/java"))
        }.filter { it.isFile }

        // `bin/java` is sometimes a wrapper script; exec() of a script fails because Android has
        // no /bin/sh, so an ELF binary is always preferred.
        candidates.firstOrNull { isElf(it) }?.let { return it }

        runCatching {
            java.nio.file.Files.walk(jreRoot.toPath(), 6).use { stream ->
                stream
                    .filter { java.nio.file.Files.isRegularFile(it) }
                    .filter {
                        it.fileName?.toString() == "java" && it.parent?.fileName?.toString() == "bin"
                    }
                    .map { it.toFile() }
                    .filter { isElf(it) }
                    .findFirst()
                    .orElse(null)
            }
        }.getOrNull()?.let { return it }

        return candidates.firstOrNull()
    }

    private fun isElf(file: File): Boolean = runCatching {
        file.inputStream().use { stream ->
            val magic = ByteArray(4)
            if (stream.read(magic) < 4) return@runCatching false
            magic[0] == 0x7F.toByte() && magic[1] == 'E'.code.toByte() &&
                magic[2] == 'L'.code.toByte() && magic[3] == 'F'.code.toByte()
        }
    }.getOrDefault(false)

    /** Every directory holding a shared library, so the JVM can resolve its native deps. */
    fun libraryPath(): String {
        val dirs = LinkedHashSet<String>()
        File(jreRoot, "lib").takeIf { it.isDirectory }?.let { dirs += it.absolutePath }
        File(jreRoot, "lib/jvm").listFiles()?.forEach { jvm ->
            listOf("lib", "lib/jli", "lib/server", "lib/client").forEach { sub ->
                File(jvm, sub).takeIf { it.isDirectory }?.let { dirs += it.absolutePath }
            }
        }
        fun scan(dir: File, depth: Int) {
            if (depth > 4) return
            val children = dir.listFiles().orEmpty()
            if (children.any { it.isFile && it.name.endsWith(".so") }) dirs += dir.absolutePath
            children.filter { it.isDirectory }.forEach { scan(it, depth + 1) }
        }
        scan(jreRoot, 1)
        return dirs.joinToString(":")
    }

    private fun extractedFileCount(): Int = runCatching {
        java.nio.file.Files.walk(jreRoot.toPath(), 6).use { stream ->
            stream.filter { java.nio.file.Files.isRegularFile(it) }.count().toInt()
        }
    }.getOrDefault(0)

    private val _state = MutableStateFlow(
        JavaState(
            jreReady = isJreReady(),
            installedJars = scanJars(),
            variant = variant(),
            installedVariant = installedVariant(),
        )
    )
    val state: StateFlow<JavaState> = _state.asStateFlow()

    fun isJreReady(): Boolean = installedVariant() == variant() && findJavaBin() != null

    /** Log of the last install attempt, used by the “复制诊断信息” button. */
    fun diagnostics(): String = runCatching {
        if (logFile.isFile) logFile.readText().takeLast(4000) else ""
    }.getOrDefault("")

    private fun log(line: String) {
        runCatching { logFile.appendText("$line\n") }
    }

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
                    message = if (versions.isEmpty()) Loc.t("msg.noVersionList") else it.message,
                )
            }
        }
    }

    fun downloadJre() {
        if (_state.value.jreBusy) return
        scope.launch {
            _state.update { it.copy(jreBusy = true, jreProgress = 0f, jreStatus = Loc.t("java.readingSource"), message = null) }
            runCatching { logFile.writeText("") }
            log("== 安装开始 ${java.util.Date()} ==")
            try {
                val packages = fetchPackageIndex()
                log("软件源：$activeBase（${packages.size} 个包）")
                val rootPackage = "openjdk-${variant()}"
                val installOrder = resolveClosure(packages, rootPackage)
                log("安装顺序：${installOrder.joinToString()}")
                require(installOrder.contains(rootPackage)) { "软件源里没有 $rootPackage" }

                jreRoot.deleteRecursively()
                jreRoot.mkdirs()

                val totalBytes = installOrder.sumOf { packages.getValue(it).size }.coerceAtLeast(1L)
                val doneBytes = java.util.concurrent.atomic.AtomicLong(0)
                val startedAt = System.currentTimeMillis()
                val base = activeBase

                // 并发下载+解包，最多 3 个同时进行；主包通常最大，放前面先跑起来
                installOrder.sortedByDescending { packages.getValue(it).size }
                    .chunked(3)
                    .forEach { chunk ->
                        chunk.map { name ->
                            async(Dispatchers.IO) {
                                val pkg = packages.getValue(name)
                                val deb = File(cacheRoot, "$name.deb")
                                MultiDownload.download(
                                    url = "$base/${pkg.path}",
                                    target = deb,
                                    // 大包多开几路，小包保持单连接，避免同时占满连接数
                                    threads = if (pkg.size > 6L * 1024 * 1024) 2 else 1,
                                    expected = pkg.size,
                                    userAgent = "Debian APT-HTTP/1.3 (2.4.12) PumpkinDroid",
                                    onProgress = { fraction ->
                                        val downloaded = (pkg.size * fraction).toLong()
                                        val prior = doneBytes.get()
                                        val elapsed = (System.currentTimeMillis() - startedAt) / 1000.0
                                        val speed = if (elapsed > 2) prior / elapsed / 1024 / 1024 else 0.0
                                        _state.update {
                                            it.copy(
                                                jreStatus = Loc.t("java.downloadingPkg", name),
                                                jreProgress = ((prior + downloaded).toFloat() / totalBytes).coerceIn(0f, 1f),
                                                jreSpeed = if (speed > 0) String.format("%.2f MB/s", speed) else "",
                                            )
                                        }
                                    },
                                )
                                doneBytes.addAndGet(pkg.size)
                                DebExtractor.extract(deb, jreRoot)
                                deb.delete()
                                _state.update {
                                    it.copy(jreProgress = (doneBytes.get().toFloat() / totalBytes).coerceIn(0f, 1f))
                                }
                            }
                        }.awaitAll()
                    }

                makeExecutable(File(jreRoot, "bin"))
                makeExecutable(File(jreRoot, "lib"))
                val bin = findJavaBin()
                require(bin != null) {
                    val files = extractedFileCount()
                    val top = jreRoot.list()?.take(6)?.joinToString("/") ?: "空"
                    log("✖ 未找到 java（文件 $files 个，顶层：$top）")
                    "解包完成但没有找到 java（文件 $files 个，顶层目录：$top）"
                }
                makeExecutable(bin.parentFile!!)
                bin!!.setExecutable(true, false)
                log("java 可执行文件：${bin.absolutePath}（ELF=${isElf(bin)}）")
                log("JAVA_HOME：${javaHomeRoot.absolutePath}")
                log("LD_LIBRARY_PATH：${libraryPath()}")

                _state.update { it.copy(jreStatus = Loc.t("java.selfTesting")) }
                val report = selfTest()
                log("✔ 自检通过：$report")
                File(jreRoot, ".ready").writeText(variant().toString())
                _state.update {
                    it.copy(
                        jreBusy = false,
                        jreReady = true,
                        jreProgress = 1f,
                        jreStatus = Loc.t("java.ready"),
                        jreDetail = report,
                        installedVariant = variant(),
                    )
                }
            } catch (e: Exception) {
                log("✖ 安装失败：${e.message}")
                // 失败时清掉已选镜像，下次重新探测，避免一直卡在被限流的源上
                prefs.edit().remove(KEY_MIRROR).apply()
                jreRoot.deleteRecursively()
                _state.update {
                    it.copy(
                        jreBusy = false,
                        jreReady = false,
                        jreStatus = "",
                        jreDetail = "",
                        message = Loc.t("msg.jreInstallFailed", e.message ?: ""),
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

    /**
     * 在指定服务器目录里安装 Fabric 服务端：下载官方安装器并执行
     * `server -mcversion <game> -downloadMinecraft -dir <dir>`，生成 fabric-server-launch.jar
     * 与 libraries 依赖。已经装过就直接复用。
     */
    suspend fun ensureFabricServer(
        gameVersion: String,
        serverDir: File,
        onLine: (String) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        serverDir.mkdirs()
        val launchJar = File(serverDir, "fabric-server-launch.jar")
        if (launchJar.isFile && File(serverDir, "libraries").isDirectory) {
            return@withContext launchJar
        }

        val installerVersion = resolveInstallerVersion()
        val installerJar = File(cacheRoot, "fabric-installer-$installerVersion.jar")
        if (!installerJar.isFile || installerJar.length() < 100_000) {
            var lastError: Exception? = null
            for (base in MAVEN_BASES) {
                try {
                    val url = "$base/net/fabricmc/fabric-installer/$installerVersion/" +
                        "fabric-installer-$installerVersion.jar"
                    MultiDownload.download(
                        url = url,
                        target = installerJar,
                        threads = sources.threads.value.coerceAtLeast(2),
                        onProgress = { },
                    )
                    if (installerJar.length() > 100_000) {
                        lastError = null
                        break
                    }
                } catch (e: Exception) {
                    lastError = e
                    installerJar.delete()
                }
            }
            if (lastError != null) throw lastError
        }

        onLine(Loc.t("msg.fabricInstaller", installerVersion))
        val command = listOf(
            javaBin.absolutePath,
            "-jar", installerJar.absolutePath,
            "server",
            "-mcversion", gameVersion,
            "-downloadMinecraft",
            "-dir", serverDir.absolutePath,
        )
        val code = runJavaStreaming(command, serverDir, onLine)
        if (code != 0 || !launchJar.isFile) {
            error(Loc.t("msg.fabricInstallCode", code))
        }
        launchJar
    }

    /** 从 Fabric 官方或 BMCLAPI 镜像读取最新稳定安装器版本。 */
    private fun resolveInstallerVersion(): String {
        for (url in INSTALLER_META) {
            val version = runCatching {
                val array = org.json.JSONArray(readText(url))
                (0 until array.length())
                    .map { array.getJSONObject(it) }
                    .firstOrNull { it.optBoolean("stable", true) }
                    ?.optString("version")
                    ?.takeIf { it.isNotBlank() }
            }.getOrNull()
            if (!version.isNullOrBlank()) return version
        }
        return "1.0.1"
    }

    /** 运行 Java 并把输出逐行转给控制台，安装器下载依赖时会打印进度。 */
    private fun runJavaStreaming(command: List<String>, workDir: File, onLine: (String) -> Unit): Int {
        val builder = ProcessBuilder(command)
            .directory(workDir)
            .redirectErrorStream(true)
        builder.environment().putAll(javaEnvironment(workDir))
        val process = try {
            builder.start()
        } catch (e: Exception) {
            val linker = listOf("/system/bin/linker64", "/system/bin/linker")
                .firstOrNull { File(it).exists() } ?: throw e
            val fallback = ProcessBuilder(listOf(linker) + command)
                .directory(workDir)
                .redirectErrorStream(true)
            fallback.environment().putAll(javaEnvironment(workDir))
            fallback.start()
        }
        process.inputStream.bufferedReader().use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                val clean = line.trim()
                if (clean.isNotEmpty()) onLine(clean.take(300))
            }
        }
        return process.waitFor()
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
                MultiDownload.download(
                    url = url,
                    target = part,
                    threads = sources.threads.value,
                    expected = meta.getJSONObject("downloads").getJSONObject("server").optLong("size"),
                    onProgress = { fraction ->
                        _state.update { it.copy(jarProgress = fraction) }
                    },
                )
                check(part.renameTo(target)) { "无法保存 jar" }
                _state.update {
                    it.copy(downloadingJar = null, jarProgress = 1f, installedJars = scanJars())
                }
            } catch (e: Exception) {
                part.delete()
                _state.update { it.copy(downloadingJar = null, message = Loc.t("msg.jarDownloadFailed", e.message ?: "")) }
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
    private suspend fun fetchPackageIndex(): Map<String, TermuxPackage> {
        val base = pickFastestMirror()
        log("选用软件源：$base")
        val conn = open("$base/$INDEX_PATH")
        val text = GZIPInputStream(conn.inputStream).bufferedReader().use { it.readText() }
        val parsed = parseIndex(text)
        if (parsed.isEmpty()) error("索引为空")
        activeBase = base
        return parsed
    }

    /** 并行测速各个镜像，直接选最快的一个，而不是“第一个能连上的”。 */
    private suspend fun pickFastestMirror(): String = coroutineScope {
        val ordered = MultiDownload.rankSources(
            prefixes = MIRRORS,
            url = INDEX_PATH,
            userAgent = "Debian APT-HTTP/1.3 (2.4.12) PumpkinDroid",
            probeBytes = 128L * 1024,
        )
        val chosen = ordered.first()
        prefs.edit().putString(KEY_MIRROR, chosen).apply()
        chosen
    }

    private fun parseIndex(text: String): Map<String, TermuxPackage> {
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
    private fun resolveClosure(index: Map<String, TermuxPackage>, rootPackage: String): List<String> {
        val ordered = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        // libc++ 没有被写进 openjdk 的 Depends，但 libandroid-spawn 等库运行时需要 libc++_shared.so
        val queue = ArrayDeque<String>().apply {
            add(rootPackage)
            EXTRA_PACKAGES.forEach { add(it) }
        }
        while (queue.isNotEmpty()) {
            val name = queue.removeFirst()
            if (!seen.add(name)) continue
            if (name in SKIP_PACKAGES) continue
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
        log("自检命令：${bin.absolutePath} -version")
        val (code, output) = runJava(bin, listOf("-version"))
        log("自检退出码 $code\n$output")
        if (code != 0) {
            error(Loc.t("msg.javaSelfTestFailed", code, output.trim().takeLast(700)))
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
        return mapOf(
            "JAVA_HOME" to home.absolutePath,
            "LD_LIBRARY_PATH" to libraryPath(),
            "HOME" to workDir.absolutePath,
            "TMPDIR" to cacheRoot.absolutePath,
            "PATH" to "${File(home, "bin").absolutePath}:/system/bin:/system/xbin",
        )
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
        // 用 apt 风格的 UA，部分镜像会拦截未知客户端的批量请求
        conn.setRequestProperty("User-Agent", "Debian APT-HTTP/1.3 (2.4.12) PumpkinDroid")
        conn.setRequestProperty("Accept", "*/*")
        if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
        return conn
    }

    private companion object {
        /** 国内源优先，实际会并行探测取最快；均可提供 Termux 包。 */
        val MIRRORS = listOf(
            "https://mirrors.tuna.tsinghua.edu.cn/termux/apt/termux-main",
            "https://mirrors.bfsu.edu.cn/termux/apt/termux-main",
            "https://mirror.nju.edu.cn/termux/apt/termux-main",
            "https://mirrors.ustc.edu.cn/termux/apt/termux-main",
            "https://packages.termux.dev/apt/termux-main",
        )

        const val INDEX_PATH = "dists/stable/main/binary-aarch64/Packages.gz"

        /** 服务端用不到声音，跳过音频插件可少下十几 MB。 */
        val SKIP_PACKAGES = setOf("alsa-plugins", "pulseaudio")

        /** Termux 基础环境默认有、但不会出现在 openjdk 依赖里的包。 */
        val EXTRA_PACKAGES = listOf("libc++", "libandroid-support")

        const val KEY_VARIANT = "jre_variant"
        const val KEY_MIRROR = "jre_mirror"

        /** Fabric 安装器元数据，官方优先，国内走 BMCLAPI 镜像。 */
        val INSTALLER_META = listOf(
            "https://meta.fabricmc.net/v2/versions/installer",
            "https://bmclapi2.bangbang93.com/fabric-meta/v2/versions/installer",
        )

        val MAVEN_BASES = listOf(
            "https://maven.fabricmc.net",
            "https://bmclapi2.bangbang93.com/maven",
        )
    }
}
