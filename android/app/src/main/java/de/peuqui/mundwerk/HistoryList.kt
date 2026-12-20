package de.peuqui.mundwerk

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.DateFormat
import java.util.Date

/** The history as rows, for the settings and the list beside the button. */
@Suppress("DEPRECATION") // Configuration.locales is Android 7.
fun LinearLayout.showHistory(entries: List<Entry>, onPick: (String) -> Unit) {
    removeAllViews()
    val format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, resources.configuration.locale)
    for (entry in entries) {
        val row = LayoutInflater.from(context).inflate(R.layout.history_entry, this, false) as TextView
        row.text = context.getString(R.string.history_entry, format.format(Date(entry.time)), entry.text)
        row.setOnClickListener { onPick(entry.text) }
        addView(row)
    }
}

fun Context.copy(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text))
    Toast.makeText(this, inUiLanguage().getString(R.string.copied), Toast.LENGTH_SHORT).show()
}
