package app.pumpkindroid.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 下载源偏好：自动（先直连再镜像）、只用 GitHub、只用镜像。 */
enum class SourceMode(val label: String, val blurb: String) {
    Auto("自动", "先直连 GitHub，失败自动换镜像"),
    GitHub("GitHub", "只走官方地址，适合有代理的情况"),
    Mirror("镜像", "优先国内镜像，访问 GitHub 困难时选这个"),
}

class SourceSettings(context: Context) {

    private val prefs = context.getSharedPreferences("sources", Context.MODE_PRIVATE)
    private val _mode = MutableStateFlow(loadMode())
    val mode: StateFlow<SourceMode> = _mode.asStateFlow()

    /** 用户自己的下载代理前缀，例如 https://my-proxy/ ，会排在所有内置镜像前。 */
    private val _customPrefix = MutableStateFlow(loadText(KEY_CUSTOM_PREFIX))
    val customPrefix: StateFlow<String> = _customPrefix.asStateFlow()

    /** 自定义更新清单地址（JSON），填了之后优先从它检查更新。 */
    private val _customManifest = MutableStateFlow(loadText(KEY_MANIFEST))
    val customManifest: StateFlow<String> = _customManifest.asStateFlow()

    /** 每个文件的分片下载线程数。 */
    private val _threads = MutableStateFlow(prefs.getInt(KEY_THREADS, 4).coerceIn(1, 8))
    val threads: StateFlow<Int> = _threads.asStateFlow()

    fun setMode(mode: SourceMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
        _mode.update { mode }
    }

    fun setCustomPrefix(value: String) {
        val clean = value.trim()
        prefs.edit().putString(KEY_CUSTOM_PREFIX, clean).apply()
        _customPrefix.value = clean
    }

    fun setCustomManifest(value: String) {
        val clean = value.trim()
        prefs.edit().putString(KEY_MANIFEST, clean).apply()
        _customManifest.value = clean
    }

    fun setThreads(value: Int) {
        val clamped = value.coerceIn(1, 8)
        prefs.edit().putInt(KEY_THREADS, clamped).apply()
        _threads.value = clamped
    }

    /** 按当前偏好排序后的 API 主机列表。自定义代理会在最前面。 */
    fun apiHosts(): List<String> {
        val custom = customApiHost()
        return when (_mode.value) {
            SourceMode.GitHub -> listOfNotNull(custom, "https://api.github.com")
            SourceMode.Mirror -> listOfNotNull(custom) + MIRROR_APIS
            SourceMode.Auto -> listOfNotNull(custom, "https://api.github.com") + MIRROR_APIS
        }
    }

    /** 按当前偏好排序后的下载地址前缀，空字符串代表直连。 */
    fun downloadPrefixes(): List<String> {
        val custom = normalizedPrefix()
        return when (_mode.value) {
            SourceMode.GitHub -> listOf(custom.orEmpty())
            SourceMode.Mirror -> listOfNotNull(custom) + MIRROR_PREFIXES
            SourceMode.Auto -> listOf(custom.orEmpty(), "") + MIRROR_PREFIXES
        }.distinct()
    }

    /** 把用户填的前缀整理成以 / 结尾，方便直接拼接完整地址。 */
    fun normalizedPrefix(): String? {
        val raw = _customPrefix.value.trim()
        if (raw.isEmpty()) return null
        return if (raw.endsWith("/")) raw else "$raw/"
    }

    private fun customApiHost(): String? = normalizedPrefix()?.let { it + "https://api.github.com" }

    private fun loadMode(): SourceMode = runCatching {
        SourceMode.valueOf(prefs.getString(KEY_MODE, SourceMode.Auto.name)!!)
    }.getOrDefault(SourceMode.Auto)

    private fun loadText(key: String): String = prefs.getString(key, "").orEmpty()

    private companion object {
        const val KEY_MODE = "source_mode"
        const val KEY_CUSTOM_PREFIX = "custom_prefix"
        const val KEY_MANIFEST = "custom_manifest"
        const val KEY_THREADS = "download_threads"

        val MIRROR_APIS = listOf(
            "https://api.kkgithub.com",
            "https://gh-proxy.com/https://api.github.com",
            "https://ghfast.top/https://api.github.com",
        )

        val MIRROR_PREFIXES = listOf(
            "https://gh-proxy.com/",
            "https://ghfast.top/",
            "https://ghproxy.net/",
        )
    }
}
