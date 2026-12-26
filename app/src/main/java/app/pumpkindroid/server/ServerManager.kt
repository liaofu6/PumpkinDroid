package app.pumpkindroid.server

import android.app.ActivityManager
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import app.pumpkindroid.data.EngineKind
import app.pumpkindroid.data.Loc
import app.pumpkindroid.data.ModLoader
import app.pumpkindroid.data.RuntimeState
import app.pumpkindroid.data.ServerProfile
import app.pumpkindroid.service.ServerService
import app.pumpkindroid.engine.EngineManager
import app.pumpkindroid.engine.JavaManager
import app.pumpkindroid.shizuku.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Owns every saved profile, all live server processes, and the shared console buffers.
 * Several servers may run at once as long as their ports differ; memory is shared and the UI
 * warns when the combined heap gets too large for the device.
 */
class ServerManager(
    context: Context,
    private val engine: EngineManager,
    private val javaManager: JavaManager,
    private val shizuku: ShizukuManager,
) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storeFile = File(appContext.filesDir, "servers.json")
    private val serversRoot = File(appContext.filesDir, "servers").apply { mkdirs() }

    private val _profiles = MutableStateFlow(loadProfiles())
    val profiles: StateFlow<List<ServerProfile>> = _profiles.asStateFlow()

    private val _states = MutableStateFlow<Map<String, RuntimeState>>(emptyMap())
    val states: StateFlow<Map<String, RuntimeState>> = _states.asStateFlow()

    private val _logs = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val logs: StateFlow<Map<String, List<String>>> = _logs.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    /** 每个服务器 mods 目录里的 jar，启用中的和 .disabled 的都会列出来。 */
    private val _mods = MutableStateFlow<Map<String, List<File>>>(emptyMap())
    val mods: StateFlow<Map<String, List<File>>> = _mods.asStateFlow()

    /** 存档导入/导出的进行中状态文本，空字符串表示空闲。 */
    private val _worldStatus = MutableStateFlow<Map<String, String>>(emptyMap())
    val worldStatus: StateFlow<Map<String, String>> = _worldStatus.asStateFlow()

    private val runtimes = HashMap<String, ServerRuntime>()
    private val crashHistory = HashMap<String, ArrayDeque<Long>>()
    /** 正在准备（例如安装 Fabric）的服务器，停止或删除时可以取消。 */
    private val preparing = mutableSetOf<String>()

    init {
        _profiles.value.forEach { refreshMods(it.id) }
    }

    fun clearNotice() {
        _notice.value = null
    }

    fun create(
        name: String,
        port: Int,
        maxPlayers: Int,
        motd: String,
        memoryLimitMb: Int,
        viewDistance: Int,
        onlineMode: Boolean = true,
        engineId: String? = null,
        engineKind: EngineKind = EngineKind.Pumpkin,
        modLoader: ModLoader = ModLoader.Vanilla,
        javaJar: String? = null,
    ): ServerProfile {
        val profile = ServerProfile(
            id = UUID.randomUUID().toString().take(8),
            name = name.trim().ifBlank { "Pumpkin 服务器" },
            port = port,
            maxPlayers = maxPlayers.coerceIn(1, 200),
            motd = motd.ifBlank { "A Pumpkin server on Android" },
            memoryLimitMb = memoryLimitMb,
            viewDistance = viewDistance.coerceIn(2, 16),
            onlineMode = onlineMode,
            engineId = engineId ?: engine.state.value.installed.firstOrNull()?.id,
            engineKind = engineKind,
            modLoader = modLoader,
            javaJar = javaJar,
        )
        _profiles.update { it + profile }
        saveProfiles()
        serverDir(profile.id).mkdirs()
        _states.update { it + (profile.id to RuntimeState()) }
        refreshMods(profile.id)
        return profile
    }

    fun update(profile: ServerProfile) {
        _profiles.update { list -> list.map { if (it.id == profile.id) profile else it } }
        saveProfiles()
        _notice.value = if (_states.value[profile.id]?.isActive == true) {
            Loc.t("msg.paramsSavedRestart")
        } else {
            Loc.t("msg.paramsSaved")
        }
    }

    fun delete(id: String) {
        preparing.remove(id)
        val runtime = runtimes.remove(id)
        runtime?.stop()
        _profiles.update { list -> list.filterNot { it.id == id } }
        _states.update { it - id }
        _logs.update { it - id }
        _mods.update { it - id }
        saveProfiles()
        scope.launch {
            delay(1500)
            serverDir(id).deleteRecursively()
            refreshService()
        }
    }

    // ---- 模组管理 ----

    fun modsFor(id: String): List<File> = _mods.value[id].orEmpty()

    /** 把系统文件选择器给的 jar 复制进服务器的 mods 目录。 */
    fun importMods(id: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val dir = modsDir(id).apply { mkdirs() }
            var added = 0
            uris.forEach { uri ->
                runCatching {
                    val raw = resolveFileName(uri) ?: "mod-${System.currentTimeMillis()}.jar"
                    val target = uniqueFile(dir, sanitizeFileName(raw))
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output, 128 * 1024) }
                    }
                    added++
                }
            }
            refreshMods(id)
            _notice.value = Loc.t("mods.imported", added)
        }
    }

    /** 改名加/去 .disabled 后缀来启用或禁用模组。 */
    fun toggleMod(id: String, file: File) {
        val renamed = if (file.name.endsWith(".disabled")) {
            File(file.parentFile, file.name.removeSuffix(".disabled"))
        } else {
            File(file.parentFile, "${file.name}.disabled")
        }
        if (!file.renameTo(renamed)) {
            _notice.value = Loc.t("mods.importFailed", file.name)
        }
        refreshMods(id)
    }

    fun deleteMod(id: String, file: File) {
        file.delete()
        refreshMods(id)
    }

    private fun modsDir(id: String): File = File(serverDir(id), "mods")

    private fun refreshMods(id: String) {
        val list = modsDir(id)
            .listFiles { file ->
                file.isFile && (file.name.endsWith(".jar") || file.name.endsWith(".jar.disabled"))
            }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        _mods.update { it + (id to list) }
    }

    private fun resolveFileName(uri: Uri): String? {
        var name: String? = null
        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) name = cursor.getString(0)
            }
        }
        return name ?: uri.lastPathSegment
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), "_").take(100).ifBlank { "mod.jar" }

    private fun uniqueFile(dir: File, name: String): File {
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

    fun start(id: String) {
        val profile = _profiles.value.firstOrNull { it.id == id } ?: return
        if (_states.value[id]?.isActive == true || preparing.contains(id)) return

        val portConflict = _profiles.value.firstOrNull { other ->
            other.id != id && other.port == profile.port &&
                _states.value[other.id]?.isActive == true
        }
        if (portConflict != null) {
            _notice.value = Loc.t("msg.portBusy", portConflict.name, profile.port)
            return
        }

        // 多开时内存是共享的，超出机身内存太多会被系统直接杀掉，先提醒一下
        val runningMemory = _profiles.value
            .filter { it.id != id && _states.value[it.id]?.isActive == true }
            .sumOf { it.memoryLimitMb }
        val totalMb = totalMemoryMb()
        val planned = runningMemory + profile.memoryLimitMb
        if (runningMemory > 0 && planned > totalMb * 0.65) {
            _notice.value = Loc.t("msg.memoryTotal", planned, totalMb)
        }

        val dir = serverDir(profile.id).apply { mkdirs() }
        val action: () -> Unit = when (profile.engineKind) {
            EngineKind.Pumpkin -> {
                if (!engine.supported) {
                    _notice.value = Loc.t("msg.onlyArm64")
                    return
                }
                val installed = engine.resolve(profile.engineId)
                if (installed == null) {
                    _notice.value = Loc.t("msg.needEngine")
                    return
                }
                { launchRuntime(profile, LaunchSpec.Pumpkin(installed.file)) }
            }
            EngineKind.Java -> {
                if (!javaManager.isJreReady() || !javaManager.javaBin.isFile) {
                    _notice.value = Loc.t("msg.needJre")
                    return
                }
                val jar = javaManager.jarFile(profile.javaJar)
                if (jar == null) {
                    _notice.value = Loc.t("msg.needJar")
                    return
                }
                if (profile.modLoader == ModLoader.Fabric) {
                    { startFabric(profile, dir) }
                } else {
                    {
                        launchRuntime(
                            profile,
                            LaunchSpec.Java(javaManager.javaHome, javaManager.javaBin, jar, javaManager.libraryPath()),
                        )
                    }
                }
            }
        }
        withPortCheck(profile, action)
    }

    /** 启动前检查端口是否被其他进程监听：直接尝试 bind 一下，不依赖 Shizuku。 */
    private fun withPortCheck(profile: ServerProfile, action: () -> Unit) {
        val id = profile.id
        preparing += id
        scope.launch {
            val busy = isPortOccupied(profile.port)
            if (!preparing.remove(id)) return@launch
            if (busy == true) {
                _notice.value = Loc.t("msg.portBusyExternal", profile.port)
            } else {
                action()
            }
        }
    }

    /** 返回 true 表示端口被占，false 表示可用，null 表示无法判断（放行）。 */
    private fun isPortOccupied(port: Int): Boolean? = runCatching {
        java.net.ServerSocket().use { socket ->
            socket.reuseAddress = true
            socket.bind(java.net.InetSocketAddress(port))
            false
        }
    }.getOrElse { e ->
        if (e is java.net.BindException) true else null
    }

    /** Fabric 首次启动前要先跑官方安装器，把加载器和依赖库下载到服务器目录。 */
    private fun startFabric(profile: ServerProfile, dir: File) {
        val id = profile.id
        preparing += id
        _states.update { it + (id to RuntimeState(status = app.pumpkindroid.data.Status.Starting, startedAt = System.currentTimeMillis())) }
        _logs.update { it + (id to emptyList()) }
        appendLog(id, Loc.t("msg.fabricInstalling"))
        refreshService()
        scope.launch {
            try {
                javaManager.ensureFabricServer(profile.javaJar ?: "1.21.1", dir) { line ->
                    appendLog(id, line)
                }
            } catch (e: Exception) {
                if (preparing.remove(id)) {
                    appendLog(id, Loc.t("msg.fabricFailed", e.message ?: ""))
                    _states.update {
                        it + (id to RuntimeState(
                            status = app.pumpkindroid.data.Status.Crashed,
                            error = e.message,
                        ))
                    }
                    refreshService()
                }
                return@launch
            }
            if (!preparing.remove(id)) return@launch
            if (_profiles.value.none { it.id == id }) return@launch
            val launchJar = File(dir, "fabric-server-launch.jar")
            launchRuntime(
                profile,
                LaunchSpec.Java(javaManager.javaHome, javaManager.javaBin, launchJar, javaManager.libraryPath()),
            )
        }
    }

    private fun launchRuntime(profile: ServerProfile, launchSpec: LaunchSpec) {
        val id = profile.id
        val dir = serverDir(id).apply { mkdirs() }
        // 有 Shizuku 授权时顺手做一次保活加固（白名单 / appops / 待机桶）
        if (shizuku.state.value.granted) {
            scope.launch { runCatching { shizuku.applyKeepAlive() } }
        }
        val runtime = ServerRuntime(
            context = appContext,
            profile = profile,
            launch = launchSpec,
            dir = dir,
            scope = scope,
            onState = { state ->
                _states.update { it + (id to state) }
            },
            onLog = { line -> appendLog(id, line) },
            onExit = { crashed -> handleExit(profile, crashed) },
        )
        runtimes[id] = runtime
        _states.update { it + (id to RuntimeState()) }
        _logs.update { it + (id to emptyList()) }
        runtime.start()
        refreshService()
    }

    fun stop(id: String) {
        if (preparing.remove(id)) {
            _states.update { it + (id to RuntimeState()) }
            appendLog(id, Loc.t("msg.stopped"))
            refreshService()
            return
        }
        runtimes[id]?.stop()
    }

    fun restart(id: String) {
        val runtime = runtimes[id] ?: return
        runtime.stop()
        scope.launch {
            delay(2000)
            start(id)
        }
    }

    fun sendCommand(id: String, command: String) {
        runtimes[id]?.sendCommand(command)
    }

    fun engineFor(id: String) = engine.resolve(_profiles.value.firstOrNull { it.id == id }?.engineId)

    private fun handleExit(profile: ServerProfile, crashed: Boolean) {
        runtimes.remove(profile.id)?.let { /* runtime is done */ }
        refreshService()
        if (!crashed || !profile.autoRestart) return

        val history = crashHistory.getOrPut(profile.id) { ArrayDeque() }
        val now = System.currentTimeMillis()
        history.addLast(now)
        while (history.isNotEmpty() && now - history.first() > FIVE_MINUTES) history.removeFirst()
        if (history.size > MAX_AUTO_RESTARTS) {
            appendLog(profile.id, Loc.t("msg.crashLimit", MAX_AUTO_RESTARTS))
            return
        }
        appendLog(profile.id, Loc.t("msg.autoRestarting", history.size, MAX_AUTO_RESTARTS))
        scope.launch {
            delay(5000)
            if (_states.value[profile.id]?.isActive != true) start(profile.id)
        }
    }

    private fun refreshService() {
        val activeNames = _profiles.value
            .filter { profile ->
                _states.value[profile.id]?.isActive == true || runtimes[profile.id]?.isRunning == true
            }
            .map { it.name }
        if (activeNames.isEmpty()) {
            ServerService.stop(appContext)
            return
        }
        val text = if (activeNames.size == 1) {
            Loc.t("service.single", activeNames.first())
        } else {
            Loc.t("service.multi", activeNames.size)
        }
        ServerService.start(appContext, text)
    }

    private fun appendLog(id: String, line: String) {
        _logs.update { current ->
            val existing = current[id].orEmpty()
            val next = if (existing.size >= MAX_LOG_LINES) {
                existing.subList(existing.size - MAX_LOG_LINES + 1, existing.size) + line
            } else {
                existing + line
            }
            current + (id to next)
        }
    }

    private fun serverDir(id: String): File = File(serversRoot, id)

    private fun saveProfiles() {
        val array = JSONArray()
        _profiles.value.forEach { profile ->
            array.put(
                JSONObject()
                    .put("id", profile.id)
                    .put("name", profile.name)
                    .put("port", profile.port)
                    .put("maxPlayers", profile.maxPlayers)
                    .put("motd", profile.motd)
                    .put("memoryLimitMb", profile.memoryLimitMb)
                    .put("cpuThreads", profile.cpuThreads)
                    .put("viewDistance", profile.viewDistance)
                    .put("onlineMode", profile.onlineMode)
                    .put("autoRestart", profile.autoRestart)
                    .put("engineId", profile.engineId)
                    .put("engineKind", profile.engineKind.name)
                    .put("modLoader", profile.modLoader.name)
                    .put("javaJar", profile.javaJar)
                    .put("createdAt", profile.createdAt)
            )
        }
        storeFile.writeText(array.toString())
    }

    private fun loadProfiles(): List<ServerProfile> = runCatching {
        if (!storeFile.exists()) return emptyList()
        val array = JSONArray(storeFile.readText())
        (0 until array.length()).map { index ->
            val json = array.getJSONObject(index)
            ServerProfile(
                id = json.getString("id"),
                name = json.getString("name"),
                port = json.optInt("port", 25565),
                maxPlayers = json.optInt("maxPlayers", 20),
                motd = json.optString("motd", "A Pumpkin server on Android"),
                memoryLimitMb = json.optInt("memoryLimitMb", defaultMemoryMb()),
                cpuThreads = json.optInt("cpuThreads", 0),
                viewDistance = json.optInt("viewDistance", 8),
                onlineMode = json.optBoolean("onlineMode", true),
                autoRestart = json.optBoolean("autoRestart", true),
                engineId = json.optString("engineId").takeIf { it.isNotBlank() },
                engineKind = runCatching {
                    EngineKind.valueOf(json.optString("engineKind", EngineKind.Pumpkin.name))
                }.getOrDefault(EngineKind.Pumpkin),
                modLoader = runCatching {
                    ModLoader.valueOf(json.optString("modLoader", ModLoader.Vanilla.name))
                }.getOrDefault(ModLoader.Vanilla),
                javaJar = json.optString("javaJar").takeIf { it.isNotBlank() },
                createdAt = json.optLong("createdAt", System.currentTimeMillis()),
            )
        }
    }.getOrDefault(emptyList())

    // ---- 存档导入 / 导出 ----

    /** 当前存档目录 `<serverDir>/<level-name>`，兼容 Java 的 server.properties 和 Pumpkin 的 pumpkin.toml。 */
    fun worldDir(id: String): File = File(serverDir(id), levelName(id))

    fun worldSize(id: String): Long {
        val dir = worldDir(id)
        if (!dir.isDirectory) return 0L
        return runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    fun levelName(id: String): String {
        val dir = serverDir(id)
        val profile = _profiles.value.firstOrNull { it.id == id }
        if (profile?.engineKind == EngineKind.Java) {
            val name = runCatching {
                File(dir, "server.properties").takeIf { it.isFile }?.readLines().orEmpty()
                    .firstOrNull { it.trim().startsWith("level-name=") }
                    ?.substringAfter('=')
                    ?.trim()
            }.getOrNull()
            if (!name.isNullOrBlank() && isSafeLevelName(name)) return name
        } else {
            val name = runCatching {
                val text = File(dir, "pumpkin.toml").takeIf { it.isFile }?.readText().orEmpty()
                Regex("(?m)^\\s*default_level_name\\s*=\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1)
            }.getOrNull()
            if (!name.isNullOrBlank() && isSafeLevelName(name)) return name
        }
        return "world"
    }

    private fun isSafeLevelName(name: String): Boolean =
        name.isNotBlank() && !name.contains('/') && !name.contains('\\') && name != "." && name != ".."

    /** 导入 zip 存档（支持 level.dat 在根目录、world/ 内或任意单层目录内）。 */
    fun importWorldZip(id: String, uri: Uri) {
        if (!beginWorldOp(id)) return
        scope.launch {
            val cacheZip = File(appContext.cacheDir, "world_import_$id.zip")
            val temp = File(serverDir(id), "world_importing")
            try {
                setWorldStatus(id, Loc.t("world.importing"))
                cacheZip.delete()
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    cacheZip.outputStream().use { output -> input.copyTo(output, 128 * 1024) }
                } ?: error(Loc.t("world.importFailed", "无法读取所选文件"))
                temp.deleteRecursively()
                temp.mkdirs()
                extractZipWorld(cacheZip, temp)
                finishWorldImport(id, temp)
                setWorldStatus(id, "")
                _notice.value = Loc.t("world.imported")
            } catch (e: Exception) {
                setWorldStatus(id, "")
                _notice.value = Loc.t("world.importFailed", e.message ?: "")
            } finally {
                cacheZip.delete()
                temp.deleteRecursively()
            }
        }
    }

    /** 导入文件夹存档（系统文件选择器里选中存档文件夹，里面应有 level.dat）。 */
    fun importWorldFolder(id: String, uri: Uri) {
        if (!beginWorldOp(id)) return
        scope.launch {
            val temp = File(serverDir(id), "world_importing")
            try {
                setWorldStatus(id, Loc.t("world.importing"))
                temp.deleteRecursively()
                temp.mkdirs()
                copyDocumentTree(uri, temp)
                finishWorldImport(id, temp)
                setWorldStatus(id, "")
                _notice.value = Loc.t("world.imported")
            } catch (e: Exception) {
                setWorldStatus(id, "")
                _notice.value = Loc.t("world.importFailed", e.message ?: "")
            } finally {
                temp.deleteRecursively()
            }
        }
    }

    /** 把当前存档打包成 zip 写到用户选择的 Uri。 */
    fun exportWorld(id: String, uri: Uri) {
        if (!beginWorldOp(id)) return
        scope.launch {
            try {
                setWorldStatus(id, Loc.t("world.exporting"))
                val dir = worldDir(id)
                require(dir.isDirectory && File(dir, "level.dat").isFile) { Loc.t("world.noWorld") }
                appContext.contentResolver.openOutputStream(uri)?.use { raw ->
                    ZipOutputStream(BufferedOutputStream(raw)).use { zos ->
                        dir.walkTopDown().forEach { file ->
                            if (!file.isFile) return@forEach
                            val relative = file.relativeTo(dir).path.replace('\\', '/')
                            zos.putNextEntry(ZipEntry(relative))
                            file.inputStream().use { it.copyTo(zos, 128 * 1024) }
                            zos.closeEntry()
                        }
                    }
                } ?: error("无法写入目标文件")
                setWorldStatus(id, "")
                _notice.value = Loc.t("world.exported")
            } catch (e: Exception) {
                setWorldStatus(id, "")
                _notice.value = Loc.t("world.exportFailed", e.message ?: "")
            }
        }
    }

    private fun beginWorldOp(id: String): Boolean {
        if (worldStatus.value[id].orEmpty().isNotEmpty()) {
            _notice.value = Loc.t("world.busy")
            return false
        }
        if (_states.value[id]?.isActive == true || preparing.contains(id)) {
            _notice.value = Loc.t("world.stopFirst")
            return false
        }
        if (_profiles.value.none { it.id == id }) return false
        return true
    }

    private fun setWorldStatus(id: String, text: String) {
        _worldStatus.update { current -> current + (id to text) }
    }

    /** 从 zip 里定位 level.dat，把它所在目录作为存档根解压到 [dest]。 */
    private fun extractZipWorld(zipFile: File, dest: File) {
        ZipFile(zipFile).use { zip ->
            val entries = zip.entries().toList().filter { !it.isDirectory }
            val normalized = entries.map { it to it.name.replace('\\', '/') }
            val levelEntry = normalized
                .filter { (_, name) -> name == "level.dat" || name.endsWith("/level.dat") }
                .minByOrNull { (_, name) -> name.length }
                ?.second
                ?: error(Loc.t("world.noLevelDat"))
            val rootPrefix = levelEntry.removeSuffix("level.dat")
            normalized.forEach { (entry, name) ->
                if (!name.startsWith(rootPrefix)) return@forEach
                val relative = name.removePrefix(rootPrefix)
                if (relative.isBlank()) return@forEach
                if (relative.split('/').any { it.isEmpty() || it == "." || it == ".." }) return@forEach
                val out = File(dest, relative)
                if (!out.canonicalPath.startsWith(dest.canonicalPath + File.separator)) return@forEach
                out.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    out.outputStream().use { output -> input.copyTo(output, 128 * 1024) }
                }
            }
        }
    }

    /** 把系统文件夹树递归复制到 [dest]。 */
    private fun copyDocumentTree(treeUri: Uri, dest: File) {
        val resolver = appContext.contentResolver
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: error("无法读取所选文件夹")
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
        copyDocument(resolver, treeUri, rootDocUri, dest)
    }

    private fun copyDocument(resolver: ContentResolver, treeUri: Uri, docUri: Uri, dest: File) {
        val docId = DocumentsContract.getDocumentId(docUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val cursor = resolver.query(childrenUri, projection, null, null, null)
            ?: error("无法读取文件夹内容")
        cursor.use {
            while (it.moveToNext()) {
                val childId = it.getString(0) ?: continue
                val name = it.getString(1) ?: continue
                val mime = it.getString(2)
                val safeName = name.replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), "_").ifBlank { "file" }
                val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    val sub = File(dest, safeName).apply { mkdirs() }
                    copyDocument(resolver, treeUri, childUri, sub)
                } else {
                    resolver.openInputStream(childUri)?.use { input ->
                        File(dest, safeName).outputStream().use { output ->
                            input.copyTo(output, 128 * 1024)
                        }
                    }
                }
            }
        }
    }

    /**
     * 导入收尾：如果解压出来的是单层目录（例如选了包含 world/ 的父目录），下钻到含 level.dat 的那层；
     * 然后把现有存档改名为 `<level>.bak` 备份，再把新存档换上去。
     */
    private fun finishWorldImport(id: String, tempRoot: File) {
        var root = tempRoot
        if (!File(root, "level.dat").isFile) {
            val candidate = root.listFiles()
                ?.filter { it.isDirectory && it.name != "__MACOSX" }
                ?.firstOrNull { File(it, "level.dat").isFile }
                ?: error(Loc.t("world.noLevelDat"))
            root = candidate
        }
        val levelDat = File(root, "level.dat")
        require(levelDat.isFile && levelDat.length() > 0) { Loc.t("world.noLevelDat") }

        val target = worldDir(id)
        val backup = File(target.parentFile, "${target.name}.bak")
        if (target.exists()) {
            backup.deleteRecursively()
            if (!target.renameTo(backup)) {
                target.copyRecursively(backup, overwrite = true)
                target.deleteRecursively()
            }
        }
        if (!root.renameTo(target)) {
            root.copyRecursively(target, overwrite = true)
            root.deleteRecursively()
        }
        setWorldStatus(id, "")
    }

    fun defaultMemoryMb(): Int {
        val activity = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        activity.getMemoryInfo(info)
        val totalMb = (info.totalMem / 1024 / 1024).toInt()
        return (totalMb / 4).coerceIn(512, 2048)
    }

    fun totalMemoryMb(): Int {
        val activity = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        activity.getMemoryInfo(info)
        return (info.totalMem / 1024 / 1024).toInt()
    }

    private companion object {
        const val MAX_LOG_LINES = 800
        const val MAX_AUTO_RESTARTS = 3
        const val FIVE_MINUTES = 5 * 60 * 1000L
    }
}
