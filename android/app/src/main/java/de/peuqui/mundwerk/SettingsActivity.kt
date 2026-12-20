package de.peuqui.mundwerk

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class SettingsActivity : Activity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.inUiLanguage())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.settings)
        val settings = Settings(this)

        val servers = findViewById<EditText>(R.id.servers)
        val token = findViewById<EditText>(R.id.token)
        val language = findViewById<Spinner>(R.id.language)
        val uiLanguage = findViewById<Spinner>(R.id.ui_language)
        val device = findViewById<Spinner>(R.id.device)
        val numbers = mapOf(
            NumberSetting.CONNECT_TIMEOUT_MS to R.id.connect_timeout_ms,
            NumberSetting.MAX_DURATION_S to R.id.max_duration_s,
            NumberSetting.STOP_AFTER_SILENCE_S to R.id.stop_after_silence_s,
            NumberSetting.SILENCE_LEVEL_PERCENT to R.id.silence_level_percent,
            NumberSetting.VOLUME_PERCENT to R.id.volume_percent,
            NumberSetting.HISTORY_SIZE to R.id.history_size,
        ).mapValues { findViewById<EditText>(it.value) }
        val flags = mapOf(
            Flag.KEYBOARD_HIDDEN to R.id.keyboard_hidden,
            Flag.ALWAYS_SHOW to R.id.always_show,
            Flag.TONES to R.id.tones,
            Flag.PRESS_ENTER to R.id.press_enter,
            Flag.OFFER_WAITING to R.id.offer_waiting,
        ).mapValues { findViewById<Switch>(it.value) }
        device.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Device.entries.map { it.field })

        // The language of the texts shown, which is not the phone's when the app has no texts in that one.
        val locale = Locale.forLanguageTag(getString(R.string.text_language))
        fun nameOf(code: String) = if (code == "auto") {
            getString(R.string.language_auto)
        } else {
            Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
        }
        language.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, DICTATION_LANGUAGES.map(::nameOf))
        // In the order of UiLanguage; a language is named in itself.
        val uiLanguages = listOf(getString(R.string.ui_language_system), "Deutsch", "English")
        uiLanguage.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, uiLanguages)
        uiLanguage.setSelection(settings.uiLanguage.ordinal)

        val toneStyle = findViewById<Spinner>(R.id.tone_style)
        // In the order of ToneStyle.
        val styles = listOf(getString(R.string.tone_style_rich), getString(R.string.tone_style_sine))
        toneStyle.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, styles)
        toneStyle.setSelection(settings.toneStyle.ordinal)

        findViewById<TextView>(R.id.version).text =
            getString(R.string.version, packageManager.getPackageInfo(packageName, 0).versionName)

        servers.setText(settings.servers.joinToString("\n"))
        token.setText(settings.token)
        language.setSelection(DICTATION_LANGUAGES.indexOf(settings.language))
        device.setSelection(settings.device.ordinal)
        fun showNumbers() = numbers.forEach { (number, field) -> field.setText(String.format(Locale.ROOT, "%d", settings[number])) }
        showNumbers()
        flags.forEach { (flag, switch) -> switch.isChecked = settings[flag] }
        if (!canPressEnter) {
            flags.getValue(Flag.PRESS_ENTER).isEnabled = false
            findViewById<TextView>(R.id.press_enter_unavailable).visibility = View.VISIBLE
        }

        findViewById<Button>(R.id.save).setOnClickListener {
            settings.servers = servers.text.toString().lines()
            settings.token = token.text.toString().trim()
            settings.language = DICTATION_LANGUAGES[language.selectedItemPosition]
            settings.device = Device.entries[device.selectedItemPosition]
            settings.toneStyle = ToneStyle.entries[toneStyle.selectedItemPosition]
            // An emptied field keeps the value it had, and shows it again.
            numbers.forEach { (number, field) -> field.text.toString().toIntOrNull()?.let { settings[number] = it } }
            showNumbers()
            flags.forEach { (flag, switch) -> settings[flag] = switch.isChecked }
            val history = HistoryStore(this)
            history.entries = history.entries.take(settings[NumberSetting.HISTORY_SIZE])
            showHistory()
            Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
            val chosen = UiLanguage.entries[uiLanguage.selectedItemPosition]
            if (chosen != settings.uiLanguage) {
                settings.uiLanguage = chosen
                recreate()
            }
        }
        findViewById<Button>(R.id.allow_microphone).setOnClickListener {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 0)
        }
        findViewById<Button>(R.id.service_switch).setOnClickListener {
            val service = DictationService.running
            if (service == null) {
                startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } else {
                settings[Flag.PAUSED] = !settings[Flag.PAUSED]
                service.applyPause()
                showService()
            }
        }
        findViewById<Button>(R.id.service_quit).setOnClickListener {
            DictationService.running?.quit()
            showService()
        }
    }

    // The permission dialog pauses the activity, so this also runs after the user answered it.
    override fun onResume() {
        super.onResume()
        val granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val state = findViewById<TextView>(R.id.microphone_state)
        state.setText(if (granted) R.string.state_microphone_ok else R.string.state_microphone_missing)
        state.setTextColor(getColor(if (granted) R.color.accent_success else R.color.primary))
        showHistory()
        showService()
    }

    // The service connects a moment after it was switched on, which may be after onResume.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) showService()
    }

    private fun showService() {
        val on = DictationService.running != null
        val paused = on && Settings(this)[Flag.PAUSED]
        val state = findViewById<TextView>(R.id.service_state)
        state.setText(if (!on) R.string.state_off else if (paused) R.string.state_paused else R.string.state_on)
        state.setTextColor(getColor(if (on && !paused) R.color.accent_success else R.color.primary))
        findViewById<Button>(R.id.service_switch).setText(
            if (!on) R.string.open_accessibility else if (paused) R.string.resume else R.string.pause,
        )
        findViewById<Button>(R.id.service_quit).isEnabled = on
    }

    private fun showHistory() =
        findViewById<LinearLayout>(R.id.history).showHistory(HistoryStore(this).entries) { copy(it) }
}
