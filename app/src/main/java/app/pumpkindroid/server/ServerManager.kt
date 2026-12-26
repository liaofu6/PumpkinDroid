package app.pumpkindroid.server

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import app.pumpkindroid.data.EngineKind
import app.pumpkindroid.data.Loc
import app.pumpkindroid.data.ModLoader
import app.pumpkindroid.data.RuntimeState
import app.pumpkindroid.data.ServerProfile
import app.pumpkindroid.service.ServerService
import app.pumpkindroid.engine.EngineManager
import app.pumpkindroid.engine.JavaManager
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
import java.io.File
import java.util.UUID

/**
 * Owns every saved profile, all live server processes, and the shared console buffers.
 * Several servers may run at once as long as their ports differ; memory is shared and the UI
 * warns when the combined heap gets too large for the device.
 */
class ServerManager(
    context: Context,
    private val engine: EngineManager,
    private val javaManager: JavaManager,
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
        if (_states.value[id]?.isActive == true) return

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
        when (profile.engineKind) {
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
                launchRuntime(profile, LaunchSpec.Pumpkin(installed.file))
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
                    startFabric(profile, dir)
                } else {
                    launchRuntime(
                        profile,
                        LaunchSpec.Java(javaManager.javaHome, javaManager.javaBin, jar, javaManager.libraryPath()),
                    )
                }
            }
        }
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
