package app.pumpkindroid.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import android.os.ParcelFileDescriptor
import app.pumpkindroid.BuildConfig
import app.pumpkindroid.data.Loc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File

data class ShizukuState(
    val installed: Boolean = false,
    val running: Boolean = false,
    val granted: Boolean = false,
    val uid: Int = -1,
    val bound: Boolean = false,
    val message: String? = null,
) {
    val usable: Boolean get() = running && granted && bound
    val isRoot: Boolean get() = uid == 0
}

data class ShellResult(val exitCode: Int, val output: String) {
    val success: Boolean get() = exitCode == 0
}

/**
 * Shizuku 封装：负责申请权限、绑定 UserService（shell 身份），并对外提供
 * 执行命令、检查端口、保活加固、静默安装 APK 等能力。未安装/未授权时全部安全降级。
 */
class ShizukuManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(ShizukuState())
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    @Volatile
    private var service: IShellService? = null

    @Volatile
    private var binding = false

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        val granted = grantResult == PackageManager.PERMISSION_GRANTED
        _state.update {
            it.copy(message = if (granted) Loc.t("shizuku.granted") else Loc.t("shizuku.denied"))
        }
        refresh()
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refresh() }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        service = null
        binding = false
        _state.update { it.copy(running = false, granted = false, bound = false, uid = -1) }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = if (binder != null) IShellService.Stub.asInterface(binder) else null
            binding = false
            _state.update { it.copy(bound = service != null) }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            binding = false
            _state.update { it.copy(bound = false) }
        }
    }

    init {
        runCatching {
            Shizuku.addBinderReceivedListener(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        }
        refresh()
    }

    fun refresh() {
        val installed = isInstalled()
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = running && runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val uid = if (granted) runCatching { Shizuku.getUid() }.getOrDefault(-1) else -1
        _state.update { it.copy(installed = installed, running = running, granted = granted, uid = uid) }
        if (granted) ensureServiceBound()
    }

    private fun isInstalled(): Boolean = runCatching {
        appContext.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    }.getOrDefault(false)

    fun requestPermission() {
        if (!_state.value.running) {
            _state.update { it.copy(message = Loc.t("shizuku.notRunning")) }
            return
        }
        runCatching { Shizuku.requestPermission(REQUEST_CODE) }
            .onFailure { e -> _state.update { it.copy(message = e.message ?: "") } }
    }

    /** 打开 Shizuku App；没装就打开官方下载页。 */
    fun openShizuku() {
        val launch = runCatching {
            appContext.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        }.getOrNull()
        val intent = (launch ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
            .onFailure { e -> _state.update { it.copy(message = e.message ?: "") } }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    fun ensureServiceBound() {
        if (service != null || binding || !_state.value.granted) return
        binding = true
        runCatching {
            val args = Shizuku.UserServiceArgs(
                ComponentName(appContext.packageName, ShellUserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("shell")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE)
            Shizuku.bindUserService(args, connection)
        }.onFailure { e ->
            binding = false
            _state.update { it.copy(message = e.message ?: "") }
        }
    }

    /** 等 UserService 绑定完成，超时返回 false。 */
    suspend fun awaitBound(timeoutMs: Long = 3000): Boolean {
        if (service != null) return true
        ensureServiceBound()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (service != null) return true
            delay(100)
        }
        return service != null
    }

    suspend fun exec(command: String): ShellResult = withContext(Dispatchers.IO) {
        val svc = service ?: return@withContext ShellResult(-1, Loc.t("shizuku.notBound"))
        val raw = runCatching { svc.exec(command) }.getOrElse { e ->
            return@withContext ShellResult(-1, e.message ?: e.javaClass.simpleName)
        } ?: ""
        parseResult(raw)
    }

    /** 用 `ss -tln`（或 `/proc/net/tcp`）检查端口是否被别的进程监听；查不了返回 null。 */
    suspend fun portInUse(port: Int): Boolean? {
        if (!awaitBound(1500)) return null
        val ss = exec("ss -tln 2>/dev/null")
        val ssLines = ss.output.lines()
        if (ss.success && ssLines.any { it.contains("LISTEN", ignoreCase = true) || it.contains("Local Address", ignoreCase = true) }) {
            val listening = ssLines.filter { it.contains("LISTEN", ignoreCase = true) }.mapNotNull { line ->
                val tokens = line.trim().split(Regex("\\s+"))
                tokens.getOrNull(3)?.substringAfterLast(':')?.toIntOrNull()
            }.toSet()
            return port in listening
        }
        // 某些精简系统没有 ss，改读 /proc/net/tcp 和 tcp6
        val proc = exec("cat /proc/net/tcp /proc/net/tcp6 2>/dev/null")
        if (proc.output.isBlank()) return null
        val listening = proc.output.lines().mapNotNull { line ->
            val tokens = line.trim().split(Regex("\\s+"))
            if (tokens.size < 4) return@mapNotNull null
            if (!tokens[3].equals("0A", ignoreCase = true)) return@mapNotNull null
            tokens[1].substringAfterLast(':').toIntOrNull(16)
        }.toSet()
        return port in listening
    }

    /** 保活加固：电池优化白名单 + 后台运行 appops + 待机桶 active。返回每项结果。 */
    suspend fun applyKeepAlive(): String {
        if (!awaitBound(2500)) return Loc.t("shizuku.bindFailed")
        val pkg = appContext.packageName
        val commands = listOf(
            "电池优化白名单" to "dumpsys deviceidle whitelist +$pkg",
            "后台运行" to "cmd appops set $pkg RUN_IN_BACKGROUND allow",
            "后台常驻" to "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow",
            "待机桶" to "am set-standby-bucket $pkg active",
        )
        val lines = mutableListOf<String>()
        commands.forEach { (label, cmd) ->
            val result = exec(cmd)
            lines += "${if (result.success) "✔" else "✖"} $label"
        }
        return lines.joinToString("\n")
    }

    /** 在后台执行保活加固，把结果写进 state.message。 */
    fun runKeepAlive() {
        scope.launch {
            _state.update { it.copy(message = Loc.t("shizuku.working")) }
            val report = runCatching { applyKeepAlive() }.getOrElse { e ->
                Loc.t("shizuku.keepAliveFailed", e.message ?: "")
            }
            _state.update { it.copy(message = Loc.t("shizuku.keepAliveResult", report)) }
        }
    }

    /** 静默安装 APK：把文件通过 binder 传给 shell 进程，再执行 `pm install -r`。 */
    suspend fun silentInstall(apk: File): ShellResult = withContext(Dispatchers.IO) {
        val svc = service ?: return@withContext ShellResult(-1, Loc.t("shizuku.notBound"))
        val pfd = runCatching {
            ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrElse { e ->
            return@withContext ShellResult(-1, e.message ?: e.javaClass.simpleName)
        }
        try {
            val raw = runCatching { svc.installApk(pfd) }.getOrElse { e ->
                return@withContext ShellResult(-1, e.message ?: e.javaClass.simpleName)
            } ?: ""
            parseResult(raw)
        } finally {
            runCatching { pfd.close() }
        }
    }

    private fun parseResult(raw: String): ShellResult {
        if (!raw.startsWith("exit=")) return ShellResult(-1, raw)
        val newline = raw.indexOf('\n')
        val code = raw.substring(5, if (newline >= 0) newline else raw.length).trim().toIntOrNull() ?: -1
        val output = if (newline >= 0) raw.substring(newline + 1) else ""
        return ShellResult(code, output)
    }

    private companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val REQUEST_CODE = 4925
    }
}
