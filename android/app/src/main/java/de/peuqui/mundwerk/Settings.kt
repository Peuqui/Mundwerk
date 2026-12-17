package de.peuqui.mundwerk

import android.content.Context
import android.content.SharedPreferences

/** Where the STT-Suite transcribes (its `device` field). */
enum class Device(val field: String) { AUTO("auto"), CUDA("cuda"), CPU("cpu") }

/** The kind of the tones: with reverb, or short sine tones. */
enum class ToneStyle { RICH, SINE }

/** The dictation languages offered, as the STT-Suite takes them; `auto` detects the language. */
val DICTATION_LANGUAGES = listOf("auto", "de", "en", "es", "fr", "it", "nl", "pl", "pt")

/** A whole-number setting; the defaults are those of the Windows app (default_config.toml). */
enum class NumberSetting(val key: String, val default: Int) {
    MAX_DURATION_S("max_duration_s", 0),
    STOP_AFTER_SILENCE_S("stop_after_silence_s", 0),
    SILENCE_LEVEL_PERCENT("silence_level_percent", 1),
    VOLUME_PERCENT("volume_percent", 60),
    HISTORY_SIZE("history_size", 50),
    CONNECT_TIMEOUT_MS("connect_timeout_ms", 1500),
}

/** A switch of the settings. */
enum class Flag(val key: String, val default: Boolean) {
    KEYBOARD_HIDDEN("keyboard_hidden", true),
    TONES("tones", true),
    PRESS_ENTER("press_enter", false),
    AVOID_KEYBOARD("avoid_keyboard", true),
    OFFER_WAITING("offer_waiting", true),
}

/** The settings, stored in the app's private preferences. */
class Settings(context: Context) {
    private val preferences: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var servers: List<String>
        get() = text("servers", "").lines().map(String::trim).filter(String::isNotEmpty)
        set(value) = put("servers", value.joinToString("\n"))

    var token: String
        get() = text("token", "")
        set(value) = put("token", value)

    var language: String
        get() = text("language", "auto")
        set(value) = put("language", value)

    var uiLanguage: UiLanguage
        get() = UiLanguage.valueOf(text("ui_language", UiLanguage.SYSTEM.name))
        set(value) = put("ui_language", value.name)

    var device: Device
        get() = Device.valueOf(text("device", Device.AUTO.name))
        set(value) = put("device", value.name)

    var toneStyle: ToneStyle
        get() = ToneStyle.valueOf(text("tone_style", ToneStyle.RICH.name))
        set(value) = put("tone_style", value.name)

    operator fun get(number: NumberSetting): Int = preferences.getInt(number.key, number.default)

    operator fun set(number: NumberSetting, value: Int) = preferences.edit().putInt(number.key, value).apply()

    operator fun get(flag: Flag): Boolean = preferences.getBoolean(flag.key, flag.default)

    operator fun set(flag: Flag, value: Boolean) = preferences.edit().putBoolean(flag.key, value).apply()

    /** Where the user dragged the button to, in pixels from the top left. */
    var bubblePosition: Pair<Int, Int>?
        get() = if (preferences.contains("x")) preferences.getInt("x", 0) to preferences.getInt("y", 0) else null
        set(value) {
            val (x, y) = value ?: return
            preferences.edit().putInt("x", x).putInt("y", y).apply()
        }

    /** Where the button's top edge lay relative to the top of the text field when the user left it; `null`: not anchored. */
    var bubbleFieldOffset: Int?
        get() = if (preferences.contains("field_offset")) preferences.getInt("field_offset", 0) else null
        set(value) {
            val editor = preferences.edit()
            if (value == null) editor.remove("field_offset") else editor.putInt("field_offset", value)
            editor.apply()
        }

    private fun text(key: String, default: String): String = preferences.getString(key, default) ?: default

    private fun put(key: String, value: String) = preferences.edit().putString(key, value).apply()
}
