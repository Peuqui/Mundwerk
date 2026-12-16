package de.peuqui.mundwerk

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** The header the STT-Suite reads its token from (not `Authorization`, which belongs to a reverse proxy). */
private const val TOKEN_HEADER = "X-STT-Suite-Token"
private const val CONNECT_TIMEOUT_MS = 2_000

class Unreachable(reasons: List<String>) : IOException(reasons.joinToString("; "))

/**
 * The calls to the STT-Suite. The servers are tried in the order of the settings; only one that cannot be reached is
 * skipped, one that answers with an error has answered. Blocking: call it off the main thread.
 */
class SttClient(
    private val servers: List<String>,
    private val token: String,
    private val device: Device,
    private val language: String,
) {
    /** `POST /transcribe`: the text of one recording (a whole WAV file). */
    fun transcribe(wav: ByteArray): String {
        val boundary = UUID.randomUUID().toString()
        fun field(name: String, value: String) =
            "--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n"
        // No engine or model: the STT-Suite uses what it has set for the device.
        val head = (
            field("device", device.field) + field("language", language) +
                "--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"dictation.wav\"\r\n" +
                "Content-Type: audio/wav\r\n\r\n"
            ).toByteArray()
        val tail = "\r\n--$boundary--\r\n".toByteArray()
        val answer = ask("/transcribe") { connection ->
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            connection.setFixedLengthStreamingMode(head.size + wav.size + tail.size)
        }.send { output ->
            output.write(head)
            output.write(wav)
            output.write(tail)
        }
        return answer.getString("text")
    }

    /** Whether a model is loaded on a GPU that a dictation with the settings' device can use (`GET /status`). */
    fun onGpu(): Boolean {
        val status = ask("/status") {}.send(null)
        val machine = status.getString("machine")
        val workers = status.getJSONArray("gpu_workers")
        val hosts = (0 until workers.length()).map { workers.getJSONObject(it).getString("host") }
        return when (device) {
            Device.CPU -> false
            Device.CUDA -> machine in hosts
            Device.AUTO -> hosts.isNotEmpty()
        }
    }

    /** A connection to the first server that can be reached. */
    private fun ask(path: String, prepare: (HttpURLConnection) -> Unit): HttpURLConnection {
        val reasons = mutableListOf<String>()
        for (server in servers) {
            val connection = URL(server.trimEnd('/') + path).openConnection() as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            if (token.isNotEmpty()) connection.setRequestProperty(TOKEN_HEADER, token)
            prepare(connection)
            try {
                connection.connect()
                return connection
            } catch (error: IOException) {
                reasons.add("$server: ${error.message}")
            }
        }
        throw Unreachable(reasons)
    }

    private fun HttpURLConnection.send(body: ((java.io.OutputStream) -> Unit)?): JSONObject {
        try {
            if (body != null) outputStream.use(body)
            val status = responseCode
            val text = (if (status < 400) inputStream else errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status >= 400) throw IOException("$url: $status $text")
            return JSONObject(text)
        } finally {
            disconnect()
        }
    }
}
