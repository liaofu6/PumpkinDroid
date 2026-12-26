package app.pumpkindroid.data

/** Which server implementation a profile runs. */
enum class EngineKind { Pumpkin, Java }

/** Java 服务端的加载器：原版或 Fabric。 */
enum class ModLoader { Vanilla, Fabric }

/** A saved server profile. Everything the engine needs is derived from this. */
data class ServerProfile(
    val id: String,
    var name: String,
    var port: Int = 25565,
    var maxPlayers: Int = 20,
    var motd: String = "A Pumpkin server on Android",
    var memoryLimitMb: Int = 1024,
    var cpuThreads: Int = 0,
    var viewDistance: Int = 8,
    var onlineMode: Boolean = true,
    var autoRestart: Boolean = true,
    var engineId: String? = null,
    var engineKind: EngineKind = EngineKind.Pumpkin,
    var modLoader: ModLoader = ModLoader.Vanilla,
    /** File name of the downloaded Java server jar, stored in the shared jar directory. */
    var javaJar: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

enum class Status { Stopped, Starting, Running, Stopping, Crashed }

data class RuntimeState(
    val status: Status = Status.Stopped,
    val pid: Int = -1,
    val startedAt: Long = 0L,
    val memoryMb: Int = 0,
    val players: Int = 0,
    val maxPlayers: Int = 0,
    val version: String = "",
    val error: String? = null,
    /** 进程 CPU 占用，按整机核数折算成百分比。 */
    val cpuPercent: Float = 0f,
    /** 最近几十次采样的内存占用，用于仪表盘的趋势条。 */
    val memoryHistory: List<Int> = emptyList(),
) {
    val isActive: Boolean
        get() = status == Status.Starting || status == Status.Running || status == Status.Stopping
}
