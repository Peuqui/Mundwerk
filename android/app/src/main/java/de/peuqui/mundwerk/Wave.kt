package de.peuqui.mundwerk

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** Where a tone counts as over: its last moment above this share of its peak (-20 dB), as in Agent-Orc. */
private const val HEARD_SHARE_OF_PEAK = 0.1

/** The samples of a 16-bit PCM WAV file. */
class Wave(val sampleRate: Int, val channels: Int, val samples: ShortArray) {
    val millis: Long get() = samples.size / channels * 1000L / sampleRate

    /** How long the tone is heard; the rest is the reverb's tail, which an opening microphone may cut short. */
    val heardMillis: Long
        get() {
            val threshold = samples.maxOf { abs(it.toInt()) } * HEARD_SHARE_OF_PEAK
            val last = samples.indexOfLast { abs(it.toInt()) >= threshold }
            return (last / channels + 1) * 1000L / sampleRate
        }

    companion object {
        fun parse(file: ByteArray): Wave {
            val bytes = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)
            var sampleRate = 0
            var channels = 0
            var at = 12 // past "RIFF", the size and "WAVE"
            while (at + 8 <= file.size) {
                val name = String(file, at, 4)
                val size = bytes.getInt(at + 4)
                if (name == "fmt ") {
                    require(bytes.getShort(at + 8).toInt() == 1 && bytes.getShort(at + 22).toInt() == 16) { "not 16-bit PCM" }
                    channels = bytes.getShort(at + 10).toInt()
                    sampleRate = bytes.getInt(at + 12)
                } else if (name == "data") {
                    val samples = ShortArray(size / 2)
                    bytes.position(at + 8)
                    bytes.asShortBuffer().get(samples)
                    return Wave(sampleRate, channels, samples)
                }
                at += 8 + size + size % 2 // chunks are padded to an even length
            }
            throw IllegalArgumentException("no data chunk")
        }
    }
}
