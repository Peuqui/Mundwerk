package de.peuqui.mundwerk

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import kotlin.concurrent.thread

private const val SAMPLE_RATE = 16_000
private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

/** One recording from the microphone, from construction to [stop]. */
class Recorder private constructor(private val record: AudioRecord, private val bufferSize: Int) {
    private val pcm = ByteArrayOutputStream()

    @Volatile
    private var running = true

    private val reader = thread(name = "recorder") {
        val buffer = ByteArray(bufferSize)
        while (running) {
            val read = record.read(buffer, 0, buffer.size)
            if (read < 0) break
            pcm.write(buffer, 0, read)
        }
    }

    /** End the recording and return it as a WAV file. */
    fun stop(): ByteArray {
        running = false
        reader.join()
        record.stop()
        record.release()
        return wav(pcm.toByteArray(), SAMPLE_RATE)
    }

    companion object {
        /** `null` when the microphone cannot be opened (not allowed, or taken). */
        @SuppressLint("MissingPermission")
        fun start(): Recorder? {
            val bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING) * 2
            val record = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, CHANNEL, ENCODING, bufferSize)
            } catch (error: SecurityException) {
                return null
            }
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return null
            }
            record.startRecording()
            return Recorder(record, bufferSize)
        }
    }
}
