package app.pumpkindroid.server

import android.content.Context
import app.pumpkindroid.data.Loc
import app.pumpkindroid.data.RuntimeState
import app.pumpkindroid.data.ServerProfile
import app.pumpkindroid.data.Status
import app.pumpkindroid.net.StatusPing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** How a server process is launched. */
sealed interface LaunchSpec {
    data class Pumpkin(val binary: File) : LaunchSpec
    data class Java(
        val javaHome: File,
        val javaBin: File,
        val jar: File,
        val libraryPath: String,
    ) : LaunchSpec
}

/**
 * One server process and its console. A single instance owns the process lifetime; the manager
 * only keeps the map of them.
 */
class ServerRuntime(
    context: Context,
    val profile: ServerProfile,
    private val launch: LaunchSpec,
    private val dir: File,
    private val scope: CoroutineScope,
    private val onState: (RuntimeState) -> Unit,
    private val onLog: (String) -> Unit,
    private val onExit: (crashed: Boolean) -> Unit,
) {
    private val appContext = context.applicationContext
    private val ansi = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

    @Volatile
    private var process: Process? = null

    @Volatile
    private var writer: BufferedWriter? = null

    @Volatile
    private var stopping = false

    @Volatile
    private var state = RuntimeState()

    private val warnedMemory = AtomicBoolean(false)

    /** 上一次采样的 CPU 时间片和时刻，用来算增量和占用率。 */
    private var lastCpuTicks = -1L
    private var lastCpuAt = 0L

    val isRunning: Boolean
        get() = process != null

    fun start() {
        if (process != null) return
        stopping = false
        warnedMemory.set(false)
        state = RuntimeState(status = Status.Starting, startedAt = System.currentTimeMillis())
        onState(state)
        onLog(Loc.t("msg.starting", profile.name, profile.port))
        scope.launch { run() }
    }

    private suspend fun run() = withContext(Dispatchers.IO) {
        when (launch) {
            is LaunchSpec.Pumpkin -> PumpkinConfig.ensure(dir, profile)
            is LaunchSpec.Java -> JavaServerConfig.ensure(dir, profile)
        }
        val started = try {
            spawn()
        } catch (e: Exception) {
            finish(crashed = true, error = Loc.t("msg.startFailed", e.message ?: ""))
            return@withContext
        }
        process = started
        writer = BufferedWriter(OutputStreamWriter(started.outputStream, Charsets.UTF_8))
        val pid = pidOf(started)
        state = state.copy(pid = pid.toInt())
        onState(state)

        val reader = scope.launch(Dispatchers.IO) { readLoop(started) }
        val watcher = scope.launch(Dispatchers.IO) { watch(started, pid) }

        val exitCode = started.waitFor()
        runCatching { reader.join() }
        watcher.cancel()

        val crashed = !stopping && exitCode != 0
        finish(crashed = crashed, error = if (crashed) "exit code $exitCode" else null)
    }

    private fun finish(crashed: Boolean, error: String?) {
        process = null
        writer = null
        state = state.copy(
            status = if (crashed) Status.Crashed else Status.Stopped,
            pid = -1,
            error = error,
            players = 0,
        )
        onState(state)
        onLog(if (crashed) Loc.t("msg.exited", error ?: "?") else Loc.t("msg.stopped"))
        if (crashed && launch is LaunchSpec.Java) {
            onLog(Loc.t("msg.javaHint"))
        }
        onExit(crashed)
    }

    fun stop() {
        val running = process ?: return
        if (stopping) return
        stopping = true
        state = state.copy(status = Status.Stopping)
        onState(state)
        onLog(Loc.t("msg.stopping"))
        scope.launch(Dispatchers.IO) {
            runCatching {
                writer?.let {
                    it.write("stop\n")
                    it.flush()
                }
            }
            if (!running.waitFor(20, TimeUnit.SECONDS)) {
                onLog(Loc.t("msg.killTimeout"))
                running.destroyForcibly()
            }
        }
    }

    fun sendCommand(command: String) {
        val sink = writer ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                sink.write(command + "\n")
                sink.flush()
            }.onSuccess { onLog("> $command") }
        }
    }

    private fun readLoop(proc: Process) {
        try {
            proc.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val clean = ansi.replace(line, "").trimEnd()
                    if (clean.isNotEmpty()) {
                        onLog(clean)
                        if (state.status == Status.Starting &&
                            (clean.contains("running", ignoreCase = true) ||
                                clean.contains("Done (", ignoreCase = true))
                        ) {
                            state = state.copy(status = Status.Running)
                            onState(state)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // The process died; waitFor() reports it.
        }
    }

    private fun watch(proc: Process, pid: Long) {
        var ticks = 0
        while (scope.isActive && proc.isAlive) {
            try {
                Thread.sleep(3000)
            } catch (_: InterruptedException) {
                return
            }
            ticks++

            if (state.status == Status.Starting && ticks >= 7) {
                state = state.copy(status = Status.Running)
                onState(state)
            }

            if (state.status == Status.Running) {
                StatusPing.ping(profile.port)?.let { result ->
                    state = state.copy(
                        players = result.online,
                        maxPlayers = result.max,
                        version = result.version,
                    )
                    onState(state)
                }
            }

            val memory = if (pid > 0) residentMegabytes(pid) else 0
            val cpu = if (pid > 0) cpuPercent(pid) else 0f
            if (memory > 0) {
                val history = (state.memoryHistory + memory).takeLast(HISTORY_SIZE)
                state = state.copy(memoryMb = memory, cpuPercent = cpu, memoryHistory = history)
                onState(state)
                if (memory > profile.memoryLimitMb && warnedMemory.compareAndSet(false, true)) {
                    onLog(Loc.t("msg.memoryWarn", memory, profile.memoryLimitMb))
                }
            } else if (cpu > 0f) {
                state = state.copy(cpuPercent = cpu)
                onState(state)
            }
        }
    }

    /** java.lang.Process only exposes pid() from Java 9; Android's libcore keeps it in a field. */
    private fun pidOf(process: Process): Long = runCatching {
        val field = process.javaClass.getDeclaredField("pid")
        field.isAccessible = true
        (field.get(process) as Int).toLong()
    }.getOrDefault(-1L)

    private fun residentMegabytes(pid: Long): Int = runCatching {
        val statm = File("/proc/$pid/statm").readText().trim().split(" ")
        val pages = statm[1].toLong()
        (pages * 4096 / 1024 / 1024).toInt()
    }.getOrDefault(0)

    /**
     * 从 /proc/<pid>/stat 读取累计 CPU 时间片，和 3 秒前的采样做差，
     * 按核数折算成整机 CPU 百分比。
     */
    private fun cpuPercent(pid: Long): Float = runCatching {
        val stat = File("/proc/$pid/stat").readText()
        val fields = stat.substringAfter(") ").split(" ")
        if (fields.size < 13) return@runCatching 0f
        val ticks = fields[11].toLong() + fields[12].toLong()
        val now = System.currentTimeMillis()
        val previousTicks = lastCpuTicks
        val previousAt = lastCpuAt
        lastCpuTicks = ticks
        lastCpuAt = now
        if (previousTicks < 0 || previousAt <= 0L) return@runCatching 0f
        val elapsed = (now - previousAt).coerceAtLeast(1)
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        ((ticks - previousTicks) * 1000.0 / elapsed / cores).toFloat()
    }.getOrDefault(0f).coerceIn(0f, 100f)

    private fun spawn(): Process = when (val spec = launch) {
        is LaunchSpec.Pumpkin -> spawnPumpkin(spec.binary)
        is LaunchSpec.Java -> spawnJava(spec)
    }

    private fun spawnPumpkin(binary: File): Process {
        val builder = ProcessBuilder(listOf(binary.absolutePath))
            .directory(dir)
            .redirectErrorStream(true)
            .apply {
                environment().apply {
                    put("HOME", dir.absolutePath)
                    put("TMPDIR", appContext.cacheDir.absolutePath)
                    put("TERM", "dumb")
                    put("NO_COLOR", "1")
                    put("RUST_BACKTRACE", "1")
                    if (profile.cpuThreads > 0) {
                        put("TOKIO_WORKER_THREADS", profile.cpuThreads.toString())
                        put("RAYON_NUM_THREADS", profile.cpuThreads.toString())
                    }
                }
            }
        return startWithLinkerFallback(builder, binary.absolutePath)
    }

    private fun spawnJava(spec: LaunchSpec.Java): Process {
        val heap = profile.memoryLimitMb.coerceAtLeast(512)
        val tmp = File(dir, "tmp").apply { mkdirs() }

        val command = listOf(
            spec.javaBin.absolutePath,
            "-Xms256M",
            "-Xmx${heap}M",
            "-XX:+UseSerialGC",
            "-Xshare:auto",
            "-Djava.awt.headless=true",
            "-Dfile.encoding=UTF-8",
            "-Dstdout.encoding=UTF-8",
            "-Dstderr.encoding=UTF-8",
            "-Duser.home=${dir.absolutePath}",
            "-Djava.io.tmpdir=${tmp.absolutePath}",
            "-jar",
            spec.jar.absolutePath,
            "nogui",
        )
        val builder = ProcessBuilder(command)
            .directory(dir)
            .redirectErrorStream(true)
            .apply {
                environment().apply {
                    put("JAVA_HOME", spec.javaHome.absolutePath)
                    put("LD_LIBRARY_PATH", spec.libraryPath)
                    put("PATH", "${File(spec.javaHome, "bin").absolutePath}:/system/bin:/system/xbin")
                    put("HOME", dir.absolutePath)
                    put("TMPDIR", tmp.absolutePath)
                    put("TERM", "dumb")
                    put("LANG", "C.UTF-8")
                }
            }
        onLog(Loc.t("msg.javaRuntime", spec.javaBin.absolutePath))
        onLog("JAVA_HOME=${spec.javaHome.absolutePath}")
        onLog("LD_LIBRARY_PATH=${spec.libraryPath}")
        return startWithLinkerFallback(builder, spec.javaBin.absolutePath)
    }

    /**
     * Android 10+ blocks exec() from the app data directory. Going through the system linker runs
     * the same PIE binary, which is how Termux-style launchers work.
     */
    private fun startWithLinkerFallback(builder: ProcessBuilder, executable: String): Process {
        return try {
            builder.start()
        } catch (e: Exception) {
            val linker = listOf("/system/bin/linker64", "/system/bin/linker")
                .firstOrNull { File(it).exists() } ?: throw e
            onLog(Loc.t("msg.directLaunchBlocked", linker))
            ProcessBuilder(listOf(linker, executable) + builder.command().drop(1))
                .directory(dir)
                .redirectErrorStream(true)
                .apply { environment().putAll(builder.environment()) }
                .start()
        }
    }

    private companion object {
        const val HISTORY_SIZE = 24
    }
}
