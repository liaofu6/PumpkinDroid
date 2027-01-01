package app.pumpkindroid.data

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ThemeMode(val label: String) {
    System("跟随系统"),
    Light("浅色"),
    Dark("深色"),
}

data class AccentPreset(val id: String, val label: String, val color: Color)

object Accents {
    val all = listOf(
        AccentPreset("amber", "琥珀黄", Color(0xFFF2C230)),
        AccentPreset("orange", "南瓜橙", Color(0xFFF97316)),
        AccentPreset("red", "番茄红", Color(0xFFEF4444)),
        AccentPreset("pink", "莓果粉", Color(0xFFEC4899)),
        AccentPreset("purple", "葡萄紫", Color(0xFFA855F7)),
        AccentPreset("blue", "晴空蓝", Color(0xFF3B82F6)),
        AccentPreset("cyan", "湖水青", Color(0xFF06B6D4)),
        AccentPreset("green", "草地绿", Color(0xFF22C55E)),
        AccentPreset("lime", "青柠绿", Color(0xFF84CC16)),
    )

    fun byId(id: String): AccentPreset = all.firstOrNull { it.id == id } ?: all.first()
}

/** Flat background palettes. Each one defines both a light and a dark variant. */
data class BackgroundPreset(
    val id: String,
    val label: String,
    val lightBackground: Color,
    val lightSurface: Color,
    val lightVariant: Color,
    val darkBackground: Color,
    val darkSurface: Color,
    val darkVariant: Color,
)

object Backgrounds {
    val all = listOf(
        BackgroundPreset(
            "warm", "终末白",
            Color(0xFFF1EFE8), Color(0xFFFAF9F4), Color(0xFFE5E2D8),
            Color(0xFF121416), Color(0xFF191C1F), Color(0xFF23272B),
        ),
        BackgroundPreset(
            "white", "纯白",
            Color(0xFFFFFFFF), Color(0xFFFFFFFF), Color(0xFFF1F2F4),
            Color(0xFF0E0E0E), Color(0xFF171717), Color(0xFF252525),
        ),
        BackgroundPreset(
            "gray", "浅灰",
            Color(0xFFF3F4F6), Color(0xFFFFFFFF), Color(0xFFE7E9EC),
            Color(0xFF14161A), Color(0xFF1C1F24), Color(0xFF282C33),
        ),
        BackgroundPreset(
            "sand", "米黄",
            Color(0xFFFDF6EC), Color(0xFFFFFCF7), Color(0xFFF3E7D6),
            Color(0xFF15120E), Color(0xFF1D1915), Color(0xFF2B251E),
        ),
        BackgroundPreset(
            "mint", "薄荷",
            Color(0xFFF0FDF4), Color(0xFFF8FEFB), Color(0xFFE0F2E6),
            Color(0xFF0C1711), Color(0xFF14211A), Color(0xFF203026),
        ),
        BackgroundPreset(
            "sky", "淡蓝",
            Color(0xFFEFF6FF), Color(0xFFF9FBFF), Color(0xFFE0EAF8),
            Color(0xFF0B1220), Color(0xFF131B2B), Color(0xFF1E2A41),
        ),
        BackgroundPreset(
            "rose", "浅粉",
            Color(0xFFFFF5F6), Color(0xFFFFFBFB), Color(0xFFF7E3E6),
            Color(0xFF1A0F12), Color(0xFF221418), Color(0xFF312027),
        ),
        BackgroundPreset(
            "black", "黑白",
            Color(0xFFF7F7F7), Color(0xFFFFFFFF), Color(0xFFE9E9E9),
            Color(0xFF000000), Color(0xFF0A0A0A), Color(0xFF181818),
        ),
    )

    fun byId(id: String): BackgroundPreset = all.firstOrNull { it.id == id } ?: all.first()
}

data class Appearance(
    val accentId: String = Accents.all.first().id,
    val backgroundId: String = Backgrounds.all.first().id,
    val themeMode: ThemeMode = ThemeMode.System,
    /** 用户自选的背景色（ARGB），为空时使用预设背景。 */
    val customBackground: Int? = null,
    /** 自定义背景图片（content:// 或 file://），与视频互斥。 */
    val backgroundImage: String? = null,
    /** 自定义背景视频，与图片互斥。 */
    val backgroundVideo: String? = null,
    /** 背景媒体上方的遮罩浓度，越高文字越清楚。 */
    val scrimAlpha: Float = 0.55f,
    /** 液态玻璃：半透明卡片 + 背景柔化，背景媒体会做磨砂处理。 */
    val glass: Boolean = false,
) {
    val accent: AccentPreset get() = Accents.byId(accentId)
    val background: BackgroundPreset get() = Backgrounds.byId(backgroundId)
    val hasBackdrop: Boolean get() = backgroundImage != null || backgroundVideo != null
}

class AppearanceManager(context: Context) {

    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Appearance> = _state.asStateFlow()

    fun setAccent(id: String) {
        prefs.edit().putString(KEY_ACCENT, id).apply()
        _state.update { it.copy(accentId = id) }
    }

    fun setBackground(id: String) {
        prefs.edit().putString(KEY_BACKGROUND, id).remove(KEY_CUSTOM).apply()
        _state.update { it.copy(backgroundId = id, customBackground = null) }
    }

    /** 传入 null 表示恢复使用预设背景。 */
    fun setCustomBackground(argb: Int?) {
        val editor = prefs.edit()
        if (argb == null) editor.remove(KEY_CUSTOM) else editor.putInt(KEY_CUSTOM, argb)
        editor.apply()
        _state.update { it.copy(customBackground = argb) }
    }

    fun setBackgroundImage(uri: String?) {
        prefs.edit()
            .apply { if (uri == null) remove(KEY_IMAGE) else putString(KEY_IMAGE, uri) }
            .remove(KEY_VIDEO)
            .apply()
        _state.update { it.copy(backgroundImage = uri, backgroundVideo = null) }
    }

    fun setBackgroundVideo(uri: String?) {
        prefs.edit()
            .apply { if (uri == null) remove(KEY_VIDEO) else putString(KEY_VIDEO, uri) }
            .remove(KEY_IMAGE)
            .apply()
        _state.update { it.copy(backgroundVideo = uri, backgroundImage = null) }
    }

    fun setScrimAlpha(value: Float) {
        val clamped = value.coerceIn(0f, 0.95f)
        prefs.edit().putFloat(KEY_SCRIM, clamped).apply()
        _state.update { it.copy(scrimAlpha = clamped) }
    }

    fun setGlass(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GLASS, enabled).apply()
        _state.update { it.copy(glass = enabled) }
    }

    fun clearBackdrop() {
        prefs.edit().remove(KEY_IMAGE).remove(KEY_VIDEO).apply()
        _state.update { it.copy(backgroundImage = null, backgroundVideo = null) }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
        _state.update { it.copy(themeMode = mode) }
    }

    private fun load(): Appearance = Appearance(
        accentId = prefs.getString(KEY_ACCENT, null) ?: Accents.all.first().id,
        backgroundId = prefs.getString(KEY_BACKGROUND, null) ?: Backgrounds.all.first().id,
        themeMode = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_MODE, ThemeMode.System.name)!!)
        }.getOrDefault(ThemeMode.System),
        customBackground = prefs.getInt(KEY_CUSTOM, 0).takeIf { it != 0 },
        backgroundImage = prefs.getString(KEY_IMAGE, null),
        backgroundVideo = prefs.getString(KEY_VIDEO, null),
        scrimAlpha = prefs.getFloat(KEY_SCRIM, 0.55f),
        glass = prefs.getBoolean(KEY_GLASS, false),
    )

    private companion object {
        const val KEY_ACCENT = "accent"
        const val KEY_BACKGROUND = "background"
        const val KEY_MODE = "theme_mode"
        const val KEY_CUSTOM = "custom_background"
        const val KEY_IMAGE = "background_image"
        const val KEY_VIDEO = "background_video"
        const val KEY_SCRIM = "scrim_alpha"
        const val KEY_GLASS = "glass"
    }
}
