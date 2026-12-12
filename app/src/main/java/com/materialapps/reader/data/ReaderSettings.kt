package com.materialapps.reader.data

import android.content.Context
import android.content.SharedPreferences

enum class ReaderThemeMode { SYSTEM, LIGHT, DARK, SEPIA, BLACK }

data class ReaderSettings(
    val fontScale: Float = 1.0f,
    val lineHeight: Float = 1.6f,
    val themeMode: ReaderThemeMode = ReaderThemeMode.SYSTEM,
    val brightness: Float? = null, // null = system brightness
    val isScrollMode: Boolean = true,
    val ttsRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val justifyText: Boolean = false,
    val horizontalMarginDp: Float = 24f
)

/** Persists [ReaderSettings] in SharedPreferences; corrupted values fall back to defaults. */
class ReaderSettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): ReaderSettings {
        // Any corrupted/foreign-type entry discards the whole read to defaults.
        return try {
            val fontScale = prefs.getFloat(KEY_FONT_SCALE, DEFAULT_FONT_SCALE)
            val lineHeight = prefs.getFloat(KEY_LINE_HEIGHT, DEFAULT_LINE_HEIGHT)
            val brightnessRaw = if (prefs.contains(KEY_BRIGHTNESS)) {
                prefs.getFloat(KEY_BRIGHTNESS, 1.0f)
            } else {
                null
            }
            val themeMode = runCatching {
                ReaderThemeMode.valueOf(
                    prefs.getString(KEY_THEME_MODE, null) ?: DEFAULT_THEME_MODE.name
                )
            }.getOrDefault(DEFAULT_THEME_MODE)
            val horizontalMarginDp = prefs
                .getFloat(KEY_HORIZONTAL_MARGIN_DP, DEFAULT_HORIZONTAL_MARGIN_DP)
                .takeIf { it.isFinite() }
                ?.coerceIn(16f, 48f)
                ?: DEFAULT_HORIZONTAL_MARGIN_DP

            ReaderSettings(
                fontScale = if (fontScale.isFinite() && fontScale > 0f) fontScale else DEFAULT_FONT_SCALE,
                lineHeight = if (lineHeight.isFinite() && lineHeight > 0f) lineHeight else DEFAULT_LINE_HEIGHT,
                themeMode = themeMode,
                brightness = brightnessRaw?.takeIf { it.isFinite() }?.coerceIn(0f, 1f),
                isScrollMode = prefs.getBoolean(KEY_SCROLL_MODE, true),
                ttsRate = prefs.getFloat(KEY_TTS_RATE, DEFAULT_TTS_RATE),
                ttsPitch = prefs.getFloat(KEY_TTS_PITCH, DEFAULT_TTS_PITCH),
                justifyText = prefs.getBoolean(KEY_JUSTIFY_TEXT, false),
                horizontalMarginDp = horizontalMarginDp
            )
        } catch (e: Exception) {
            ReaderSettings()
        }
    }

    fun save(settings: ReaderSettings) {
        val editor = prefs.edit()
        editor.putFloat(KEY_FONT_SCALE, settings.fontScale)
        editor.putFloat(KEY_LINE_HEIGHT, settings.lineHeight)
        editor.putString(KEY_THEME_MODE, settings.themeMode.name)
        val brightness = settings.brightness
        if (brightness == null) {
            editor.remove(KEY_BRIGHTNESS)
        } else {
            editor.putFloat(KEY_BRIGHTNESS, brightness.coerceIn(0f, 1f))
        }
        editor.putBoolean(KEY_SCROLL_MODE, settings.isScrollMode)
        editor.putFloat(KEY_TTS_RATE, settings.ttsRate)
        editor.putFloat(KEY_TTS_PITCH, settings.ttsPitch)
        editor.putBoolean(KEY_JUSTIFY_TEXT, settings.justifyText)
        editor.putFloat(KEY_HORIZONTAL_MARGIN_DP, settings.horizontalMarginDp)
        editor.apply()
    }

    private companion object {
        const val PREFS_NAME = "reader_settings"
        const val KEY_FONT_SCALE = "fontScale"
        const val KEY_LINE_HEIGHT = "lineHeight"
        const val KEY_THEME_MODE = "themeMode"
        const val KEY_BRIGHTNESS = "brightness"
        const val KEY_SCROLL_MODE = "isScrollMode"
        const val KEY_TTS_RATE = "tts_rate"
        const val KEY_TTS_PITCH = "tts_pitch"
        const val KEY_JUSTIFY_TEXT = "justify_text"
        const val KEY_HORIZONTAL_MARGIN_DP = "horizontal_margin_dp"

        const val DEFAULT_FONT_SCALE = 1.0f
        const val DEFAULT_LINE_HEIGHT = 1.6f
        const val DEFAULT_TTS_RATE = 1.0f
        const val DEFAULT_TTS_PITCH = 1.0f
        const val DEFAULT_HORIZONTAL_MARGIN_DP = 24f
        val DEFAULT_THEME_MODE = ReaderThemeMode.SYSTEM
    }
}
