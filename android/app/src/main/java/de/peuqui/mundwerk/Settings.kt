package de.peuqui.mundwerk

import android.content.Context
import android.content.SharedPreferences

/** Where the STT-Suite transcribes (its `device` field). */
enum class Device(val field: String) { AUTO("auto"), CUDA("cuda"), CPU("cpu") }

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
        get() = text("language", "de")
        set(value) = put("language", value)

    var device: Device
        get() = Device.valueOf(text("device", Device.AUTO.name))
        set(value) = put("device", value.name)

    var keyboardHidden: Boolean
        get() = preferences.getBoolean("keyboard_hidden", true)
        set(value) = preferences.edit().putBoolean("keyboard_hidden", value).apply()

    /** Where the user dragged the button to, in pixels from the top left. */
    var bubblePosition: Pair<Int, Int>?
        get() = if (preferences.contains("x")) preferences.getInt("x", 0) to preferences.getInt("y", 0) else null
        set(value) {
            val (x, y) = value ?: return
            preferences.edit().putInt("x", x).putInt("y", y).apply()
        }

    private fun text(key: String, default: String): String = preferences.getString(key, default) ?: default

    private fun put(key: String, value: String) = preferences.edit().putString(key, value).apply()
}
