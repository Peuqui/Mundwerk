package de.peuqui.mundwerk

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Entry(val time: Long, val text: String)

/** The last dictations, newest first, so that one that landed nowhere can be copied. */
fun List<Entry>.with(entry: Entry, size: Int): List<Entry> = (listOf(entry) + this).take(size)

fun historyToJson(entries: List<Entry>): String =
    JSONArray(entries.map { JSONObject().put("time", it.time).put("text", it.text) }).toString()

fun historyFromJson(json: String): List<Entry> {
    val array = JSONArray(json)
    return (0 until array.length()).map { array.getJSONObject(it) }.map { Entry(it.getLong("time"), it.getString("text")) }
}

class HistoryStore(context: Context) {
    private val preferences = context.getSharedPreferences("history", Context.MODE_PRIVATE)

    var entries: List<Entry>
        get() = historyFromJson(preferences.getString("entries", null) ?: "[]")
        set(value) = preferences.edit().putString("entries", historyToJson(value)).apply()

    fun add(text: String, size: Int) {
        entries = entries.with(Entry(System.currentTimeMillis(), text), size)
    }
}
