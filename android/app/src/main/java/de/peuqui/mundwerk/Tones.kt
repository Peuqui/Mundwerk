package de.peuqui.mundwerk

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper

/** A tone, and how long it is waited for before the microphone opens. */
private class Tone(val wave: Wave, val heardMillis: Long)

private class ToneSet(val start: Tone, val stop: Tone, val cancel: Tone)

/**
 * The tones around the microphone, in Agent-Orc's two kinds: with their reverb, or short sine tones. Both are the
 * files of the Windows app (assets/sounds/ of the repository).
 */
class Tones(context: Context, private val settings: Settings) {
    private val rich = ToneSet(
        recording(context, "ping.wav"), recording(context, "pong.wav"), recording(context, "break.wav"),
    )
    // Lower and longer for the cancel: nothing is transcribed. A sine tone is waited for to its end, as in Agent-Orc.
    private val sine = ToneSet(
        sine(context, "sine-high.wav"), sine(context, "sine-mid.wav"), sine(context, "sine-low.wav"),
    )
    private val main = Handler(Looper.getMainLooper())

    private val tones: ToneSet get() = if (settings.toneStyle == ToneStyle.RICH) rich else sine

    private var pending: Runnable? = null

    /** `then` runs once the tone is heard: the microphone must not record it. */
    fun playStart(then: () -> Unit) {
        if (!settings[Flag.TONES]) return then()
        val tone = tones.start
        play(tone)
        pending = Runnable(then).also { main.postDelayed(it, tone.heardMillis) }
    }

    fun playStop() {
        if (settings[Flag.TONES]) play(tones.stop)
    }

    /** What waits for the start tone to end does not run. */
    fun takeBackStart() {
        pending?.let(main::removeCallbacks)
    }

    /** Also takes back what waits for the start tone to end. */
    fun playCancel() {
        takeBackStart()
        if (settings[Flag.TONES]) play(tones.cancel)
    }

    private fun load(context: Context, name: String) = Wave.parse(context.assets.open(name).use { it.readBytes() })

    private fun recording(context: Context, name: String) = load(context, name).let { Tone(it, it.heardMillis) }

    private fun sine(context: Context, name: String) = load(context, name).let { Tone(it, it.millis) }

    // A track of its own for every tone, released at its end: nothing keeps the audio output awake.
    private fun play(tone: Tone) {
        val wave = tone.wave
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(wave.sampleRate)
                    .setChannelMask(if (wave.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(wave.samples.size * 2)
            .build()
        track.write(wave.samples, 0, wave.samples.size)
        track.setVolume(settings[NumberSetting.VOLUME_PERCENT] / 100f)
        track.play()
        main.postDelayed(track::release, wave.millis)
    }
}
