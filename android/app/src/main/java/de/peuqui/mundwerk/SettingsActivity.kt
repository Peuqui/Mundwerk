package de.peuqui.mundwerk

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.settings)
        val settings = Settings(this)

        val servers = findViewById<EditText>(R.id.servers)
        val token = findViewById<EditText>(R.id.token)
        val language = findViewById<EditText>(R.id.language)
        val device = findViewById<Spinner>(R.id.device)
        val keyboardHidden = findViewById<Switch>(R.id.keyboard_hidden)
        device.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Device.entries.map { it.field })

        servers.setText(settings.servers.joinToString("\n"))
        token.setText(settings.token)
        language.setText(settings.language)
        device.setSelection(settings.device.ordinal)
        keyboardHidden.isChecked = settings.keyboardHidden

        findViewById<Button>(R.id.save).setOnClickListener {
            settings.servers = servers.text.toString().lines()
            settings.token = token.text.toString().trim()
            settings.language = language.text.toString().trim()
            settings.device = Device.entries[device.selectedItemPosition]
            settings.keyboardHidden = keyboardHidden.isChecked
            Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.allow_microphone).setOnClickListener {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 0)
        }
        findViewById<Button>(R.id.open_accessibility).setOnClickListener {
            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }

    // The permission dialog pauses the activity, so this also runs after the user answered it.
    override fun onResume() {
        super.onResume()
        val granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val state = findViewById<TextView>(R.id.microphone_state)
        state.setText(if (granted) R.string.state_microphone_ok else R.string.state_microphone_missing)
        state.setTextColor(getColor(if (granted) R.color.accent_success else R.color.primary))
    }
}
