package app.pumpkindroid.data

import android.content.Context
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 界面语言。System 跟随系统设置。 */
enum class Lang(val label: String) {
    System("跟随系统 / Auto"),
    Chinese("中文"),
    English("English"),
}

/** 全局文案访问器。切换语言时由 LanguageManager 更新，界面随状态变化重组。 */
object Loc {
    @Volatile
    private var current: Map<String, String> = ZhTexts.map

    fun apply(lang: Lang) {
        current = if (resolve(lang) == Lang.English) EnTexts.map else ZhTexts.map
    }

    fun t(key: String, vararg args: Any?): String {
        val template = current[key] ?: key
        return if (args.isEmpty()) template else String.format(template, *args)
    }

    /** System 时按系统语言判断。 */
    fun resolve(lang: Lang): Lang =
        if (lang == Lang.System) {
            if (Locale.getDefault().language.startsWith("zh")) Lang.Chinese else Lang.English
        } else {
            lang
        }
}

class LanguageManager(context: Context) {

    private val prefs = context.getSharedPreferences("language", Context.MODE_PRIVATE)
    private val _lang = MutableStateFlow(load())
    val lang: StateFlow<Lang> = _lang.asStateFlow()

    init {
        Loc.apply(_lang.value)
    }

    fun set(value: Lang) {
        prefs.edit().putString(KEY, value.name).apply()
        Loc.apply(value)
        _lang.value = value
    }

    fun effective(): Lang = Loc.resolve(_lang.value)

    private fun load(): Lang = runCatching {
        Lang.valueOf(prefs.getString(KEY, Lang.System.name)!!)
    }.getOrDefault(Lang.System)

    private companion object {
        const val KEY = "lang"
    }
}
