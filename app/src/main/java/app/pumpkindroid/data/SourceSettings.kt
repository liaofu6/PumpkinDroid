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
    private val _mode = MutableStateFlow(load())
    val mode: StateFlow<SourceMode> = _mode.asStateFlow()

    fun setMode(mode: SourceMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
        _mode.update { mode }
    }

    /** 按当前偏好排序后的 API 主机列表。 */
    fun apiHosts(): List<String> = when (_mode.value) {
        SourceMode.GitHub -> listOf("https://api.github.com")
        SourceMode.Mirror -> MIRROR_APIS
        SourceMode.Auto -> listOf("https://api.github.com") + MIRROR_APIS
    }

    /** 按当前偏好排序后的下载地址前缀，空字符串代表直连。 */
    fun downloadPrefixes(): List<String> = when (_mode.value) {
        SourceMode.GitHub -> listOf("")
        SourceMode.Mirror -> MIRROR_PREFIXES
        SourceMode.Auto -> listOf("") + MIRROR_PREFIXES
    }

    private fun load(): SourceMode = runCatching {
        SourceMode.valueOf(prefs.getString(KEY_MODE, SourceMode.Auto.name)!!)
    }.getOrDefault(SourceMode.Auto)

    private companion object {
        const val KEY_MODE = "source_mode"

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
