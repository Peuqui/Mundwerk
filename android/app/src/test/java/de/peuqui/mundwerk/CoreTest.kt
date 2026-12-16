package de.peuqui.mundwerk

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CoreTest {
    @Test
    fun aSpaceOnlyAfterText() {
        assertEquals(" ", spacingPrefix('.', "Dann."))
        assertEquals("", spacingPrefix(null, "Dann."))
        assertEquals("", spacingPrefix(' ', "Dann."))
        assertEquals("", spacingPrefix('.', " Dann."))
        assertEquals("", spacingPrefix('.', ""))
    }

    @Test
    fun theWavHeaderNamesTheSizes() {
        val file = wav(ByteArray(320), 16_000)
        val header = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(364, file.size)
        assertEquals(356, header.getInt(4))
        assertEquals(16_000, header.getInt(24))
        assertEquals(320, header.getInt(40))
    }

    /** Against a running STT-Suite; skipped without its address. */
    @Test
    fun theLiveSuiteTranscribes() {
        val url = System.getenv("MUNDWERK_LIVE_URL")
        assumeTrue(url != null)
        val token = File(System.getenv("MUNDWERK_LIVE_TOKEN_FILE")!!).readText().trim()
        val wav = File(System.getenv("MUNDWERK_LIVE_WAV")!!).readBytes()
        val client = SttClient(listOf("http://127.0.0.1:9", url!!), token, Device.CPU, "de")
        val text = client.transcribe(wav)
        println("LIVE: $text")
        println("LIVE GPU: ${client.onGpu()}")
        assert(text.isNotBlank())
    }
}
