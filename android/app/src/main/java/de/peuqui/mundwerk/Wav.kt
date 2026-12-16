package de.peuqui.mundwerk

import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val HEADER_BYTES = 44

/** 16-bit mono PCM (little endian) as a WAV file. */
fun wav(pcm: ByteArray, sampleRate: Int): ByteArray {
    val bytesPerSample = 2
    return ByteBuffer.allocate(HEADER_BYTES + pcm.size).order(ByteOrder.LITTLE_ENDIAN)
        .put("RIFF".toByteArray()).putInt(HEADER_BYTES - 8 + pcm.size).put("WAVE".toByteArray())
        .put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        .putInt(sampleRate).putInt(sampleRate * bytesPerSample)
        .putShort(bytesPerSample.toShort()).putShort((8 * bytesPerSample).toShort())
        .put("data".toByteArray()).putInt(pcm.size).put(pcm)
        .array()
}
