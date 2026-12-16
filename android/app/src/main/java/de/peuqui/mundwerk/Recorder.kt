package de.peuqui.mundwerk

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

private const val SAMPLE_RATE = 16_000
// Silence is judged in blocks of a tenth of a second (16-bit mono), as in the Windows app.
private const val BLOCK_BYTES = SAMPLE_RATE / 10 * 2
private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

/** Whether a block of 16-bit PCM is louder than `level` (RMS, as a fraction of full scale). */
fun isLoud(pcm: ByteArray, length: Int, level: Double): Boolean {
    val samples = ByteBuffer.wrap(pcm, 0, length).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    val count = samples.remaining()
    if (count == 0) return false
    var sum = 0.0
    repeat(count) { val sample = samples.get() / 32768.0; sum += sample * sample }
    return sum / count >= level * level
}

/** One recording from the microphone, from construction to [stop]. */
class Recorder private constructor(private val record: AudioRecord, private val silenceLevel: Double) {
    private val pcm = ByteArrayOutputStream()

    private val started = SystemClock.elapsedRealtime()

    @Volatile
    private var lastLoud = started

    @Volatile
    private var running = true

    val durationMillis: Long get() = SystemClock.elapsedRealtime() - started

    val silentMillis: Long get() = SystemClock.elapsedRealtime() - lastLoud

    private val reader = thread(name = "recorder") {
        val buffer = ByteArray(BLOCK_BYTES)
        while (running) {
            val read = record.read(buffer, 0, buffer.size)
            if (read < 0) break
            pcm.write(buffer, 0, read)
            if (isLoud(buffer, read, silenceLevel)) lastLoud = SystemClock.elapsedRealtime()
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
        fun start(silenceLevel: Double): Recorder? {
            val bufferSize = maxOf(AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING) * 2, BLOCK_BYTES)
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
            return Recorder(record, silenceLevel)
        }
    }
}
