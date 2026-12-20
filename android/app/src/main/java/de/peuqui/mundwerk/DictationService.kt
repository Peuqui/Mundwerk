package de.peuqui.mundwerk

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Shows the dictation button while a text field has the focus: tap to record, tap again to have the STT-Suite
 * transcribe and write the text at the cursor; a double tap shows the history; a long press brings or hides the
 * keyboard.
 */
private const val TICK_MS = 100L

class DictationService : AccessibilityService() {
    companion object {
        /** The service while the accessibility settings have it on, for the buttons of the app. */
        var running: DictationService? = null
            private set
    }

    // The events the service's XML asks for; none while paused.
    private var listenedEvents = 0
    private lateinit var settings: Settings
    private lateinit var bubble: Bubble
    private val network = Executors.newSingleThreadExecutor()
    private lateinit var tones: Tones
    private lateinit var history: HistoryStore
    private lateinit var historyPanel: HistoryPanel
    private val main = Handler(Looper.getMainLooper())
    private val watchLimits = Runnable(::checkLimits)
    private var recorder: Recorder? = null
    // The start tone plays; the microphone opens after it.
    private var starting = false
    private var transcribing = false
    // Android 13 on: a field has started input, as the keyboard is told. Firefox reports its fields only this way.
    private var inputStarted = false
    // What a dictation left behind: a recording the STT-Suite did not transcribe, a text no field took.
    private var failed: ByteArray? = null
    private var unwritten: String? = null


    // Set by a long press: the keyboard is the other way round than set, until the field is left.
    private var keyboardToggled = false

    override fun onServiceConnected() {
        settings = Settings(this)
        tones = Tones(this, settings)
        history = HistoryStore(this)
        historyPanel = HistoryPanel(this, ::insertFromHistory)
        bubble = Bubble(this, settings, ::toggleRecording, ::showHistory, ::toggleKeyboard, ::onSide)
        listenedEvents = serviceInfo.eventTypes
        running = this
        applyPause()
    }

    /** Paused, the service stays loaded but listens to nothing and shows nothing. */
    fun applyPause() {
        val paused = settings[Flag.PAUSED]
        serviceInfo = serviceInfo.apply { eventTypes = if (paused) 0 else listenedEvents }
        if (!paused) return update()
        // As a double tap drops a recording that has just begun: the microphone must not open afterwards.
        tones.takeBackStart()
        closeMicrophone()
        starting = false
        bubble.setPhase(Phase.READY)
        keyboardToggled = false
        softKeyboardController.showMode = SHOW_MODE_AUTO
        historyPanel.close()
        bubble.hide()
    }

    /** Switch the service off altogether. Only the accessibility settings switch it on again. */
    fun quit() {
        settings[Flag.PAUSED] = false
        running = null
        disableSelf()
    }

    // @TargetApi, not androidx's @RequiresApi: the app has no androidx dependency, and below Android 13 nothing calls this.
    @SuppressLint("UseRequiresApi")
    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    override fun onCreateInputMethod(): InputMethod = object : InputMethod(this) {
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
            inputStarted = attribute.inputType != InputType.TYPE_NULL
            update()
        }

        override fun onFinishInput() {
            inputStarted = false
            update()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) = update()

    override fun onInterrupt() {}

    override fun onDestroy() {
        running = null
        main.removeCallbacks(watchLimits)
        softKeyboardController.showMode = SHOW_MODE_AUTO
        recorder?.stop()
        historyPanel.close()
        bubble.hide()
        network.shutdown()
        super.onDestroy()
    }

    private fun update() {
        if (settings[Flag.PAUSED]) return
        val fieldActive = inputStarted || focusedTextField() != null
        val wanted = fieldActive || settings[Flag.ALWAYS_SHOW] || starting || recorder != null || transcribing
        if (!wanted) keyboardToggled = false
        applyKeyboardMode()
        if (wanted == bubble.shown) return
        if (wanted) {
            bubble.show()
            askGpu()
        } else {
            historyPanel.close()
            bubble.hide()
        }
    }

    private fun applyKeyboardMode() {
        // Held down before a field is focused, not after: the keyboard would pop up first and be pulled away again.
        val hidden = settings[Flag.KEYBOARD_HIDDEN] != keyboardToggled
        softKeyboardController.showMode = if (hidden) SHOW_MODE_HIDDEN else SHOW_MODE_AUTO
    }

    private fun toggleKeyboard() {
        keyboardToggled = !keyboardToggled
        applyKeyboardMode()
        // A keyboard that was held down comes up only when the field is tapped again.
        if (softKeyboardController.showMode == SHOW_MODE_AUTO) {
            focusedTextField()?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
    }

    private fun toggleRecording() {
        historyPanel.close()
        if (transcribing || starting) return
        if (recorder == null) startRecording() else finishRecording()
    }

    /**
     * A double tap. Its first tap has started a recording, which is dropped without a sound. A first tap that ended
     * one leaves it being transcribed: then the second does nothing.
     */
    private fun showHistory() {
        if (transcribing) return
        tones.takeBackStart()
        closeMicrophone()
        starting = false
        bubble.setPhase(Phase.READY)
        update()
        if (bubble.shown) historyPanel.open(history.entries, bubble.screenTop, bubble.screenBottom)
    }

    // No Enter here: an old text picked from a list is not sent off at once. Without a field it is copied.
    private fun insertFromHistory(text: String) {
        if (!writeAtCursor(text)) copy(text)
    }

    private fun startRecording() {
        if (settings.servers.isEmpty()) return tell(localized(R.string.error_no_server))
        starting = true
        bubble.setPhase(Phase.LISTENING)
        tones.playStart(::openMicrophone)
    }

    private fun openMicrophone() {
        starting = false
        recorder = Recorder.start(settings[NumberSetting.SILENCE_LEVEL_PERCENT] / 100.0)
        if (recorder != null) {
            main.postDelayed(watchLimits, TICK_MS)
            return
        }
        bubble.setPhase(Phase.READY)
        tell(localized(R.string.error_microphone))
        update()
    }

    /** A recording ends by itself after the set duration or silence (0 = never) and is transcribed as usual. */
    private fun checkLimits() {
        val running = recorder ?: return
        val longest = settings[NumberSetting.MAX_DURATION_S] * 1000L
        val silence = settings[NumberSetting.STOP_AFTER_SILENCE_S] * 1000L
        if ((longest > 0 && running.durationMillis >= longest) || (silence > 0 && running.silentMillis >= silence)) {
            finishRecording()
        } else {
            main.postDelayed(watchLimits, TICK_MS)
        }
    }

    /** End the recording; `null` when the microphone was not open yet. */
    private fun closeMicrophone(): ByteArray? {
        main.removeCallbacks(watchLimits)
        val running = recorder ?: return null
        recorder = null
        return running.stop()
    }

    private fun finishRecording() {
        val wav = closeMicrophone() ?: return
        tones.playStop()
        transcribe(wav)
    }

    private fun onSide(side: Side) {
        when (side) {
            Side.CANCEL -> cancelRecording()
            Side.RESEND -> resend()
            Side.INSERT -> unwritten?.let(::write)
        }
    }

    private fun resend() {
        val wav = failed ?: return
        failed = null
        showWaiting()
        transcribe(wav)
    }

    // A text no field took comes first: it is the newer result, or the one a tap can finish at once.
    private fun showWaiting() = bubble.setWaiting(
        when {
            unwritten != null -> Side.INSERT
            failed != null -> Side.RESEND
            else -> null
        },
    )

    private fun cancelRecording() {
        closeMicrophone()
        starting = false
        tones.playCancel()
        bubble.setPhase(Phase.READY)
        update()
    }

    private fun client() = SttClient(
        settings.servers, settings.token, settings.device, settings.language, settings[NumberSetting.CONNECT_TIMEOUT_MS],
    )

    private fun transcribe(wav: ByteArray) {
        transcribing = true
        bubble.setPhase(Phase.TRANSCRIBING)
        val client = client()
        network.execute {
            val result = runCatching { client.transcribe(wav) }
            mainExecutor.execute {
                transcribing = false
                bubble.setPhase(Phase.READY)
                result.fold(::insert) { error ->
                    failed = wav
                    showWaiting()
                    report(error)
                }
                update()
                askGpu()
            }
        }
    }

    private fun insert(text: String) {
        if (text.isEmpty()) return
        history.add(text, settings[NumberSetting.HISTORY_SIZE])
        write(text)
    }

    private fun write(text: String) {
        val written = writeAtCursor(text)
        unwritten = if (written) null else text
        showWaiting()
        if (!written) return tell(localized(R.string.error_not_inserted, text))
        if (settings[Flag.PRESS_ENTER]) pressEnter()
    }

    private fun report(error: Throwable) {
        val what = if (error is Unreachable) localized(R.string.error_unreachable, error.message) else error.message.orEmpty()
        tell(localized(R.string.error_resend_hint, what))
    }

    private fun askGpu() {
        if (settings.servers.isEmpty()) return
        val client = client()
        network.execute {
            // Only the small mark depends on it; a server that fails shows up with the next dictation.
            val loaded = runCatching { client.onGpu() }.onFailure { Log.w("Mundwerk", "GPU status", it) }
            mainExecutor.execute { bubble.setGpu(loaded.getOrDefault(false)) }
        }
    }

    // Asked anew each time: the language can be changed while the service runs.
    private fun localized(id: Int, vararg values: Any?): String = inUiLanguage().getString(id, *values)

    private fun tell(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
