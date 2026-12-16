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

    @Test
    fun theStartToneIsHeardShorterThanItsFile() {
        val wave = Wave.parse(File("../../assets/sounds/ping.wav").readBytes())
        val whole = wave.samples.size / wave.channels * 1000L / wave.sampleRate
        println("ping: heard ${wave.heardMillis} ms of $whole ms")
        assert(wave.heardMillis in 1..whole)
    }

    @Test
    fun silenceIsBelowTheLevel() {
        val quiet = ByteArray(3200)
        val loud = ByteArray(3200) { if (it % 2 == 1) 0x20 else 0 } // every sample 0x2000, a quarter of full scale
        assert(!isLoud(quiet, quiet.size, 0.01))
        assert(isLoud(loud, loud.size, 0.01))
        assert(!isLoud(loud, loud.size, 0.5))
    }

    @Test
    fun theHistoryKeepsTheNewestAndItsOrder() {
        var entries = emptyList<Entry>()
        for ((time, text) in listOf("a", "b", "c").withIndex()) entries = entries.with(Entry(time.toLong(), text), 2)
        assertEquals(listOf("c", "b"), entries.map { it.text })
        assertEquals(entries, historyFromJson(historyToJson(entries)))
        assertEquals(emptyList<Entry>(), entries.with(Entry(3, "d"), 0))
    }

    @Test
    fun theSineTonesHaveTheirLengths() {
        val lengths = listOf("sine-high", "sine-mid", "sine-low")
            .map { Wave.parse(File("../../assets/sounds/$it.wav").readBytes()).millis }
        assertEquals(listOf(150L, 200L, 300L), lengths)
    }

    /** Against a running STT-Suite; skipped without its address. */
    @Test
    fun theLiveSuiteTranscribes() {
        val url = System.getenv("MUNDWERK_LIVE_URL")
        assumeTrue(url != null)
        val token = File(System.getenv("MUNDWERK_LIVE_TOKEN_FILE")!!).readText().trim()
        val wav = File(System.getenv("MUNDWERK_LIVE_WAV")!!).readBytes()
        val client = SttClient(listOf("http://127.0.0.1:9", url!!), token, Device.CPU, "de", 1500)
        val text = client.transcribe(wav)
        println("LIVE: $text")
        println("LIVE GPU: ${client.onGpu()}")
        assert(text.isNotBlank())
    }
}
