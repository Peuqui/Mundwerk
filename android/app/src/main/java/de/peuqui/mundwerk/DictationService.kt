package de.peuqui.mundwerk

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.InputMethod
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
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
 * transcribe and write the text at the cursor; a long press brings or hides the keyboard.
 */
private const val TICK_MS = 100L
private const val TAP_MS = 50L

class DictationService : AccessibilityService() {
    private lateinit var settings: Settings
    private lateinit var bubble: Bubble
    private val network = Executors.newSingleThreadExecutor()
    private lateinit var tones: Tones
    private lateinit var history: HistoryStore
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
        bubble = Bubble(this, settings, ::toggleRecording, ::toggleKeyboard, ::onSide)
        update()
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
        main.removeCallbacks(watchLimits)
        softKeyboardController.showMode = SHOW_MODE_AUTO
        recorder?.stop()
        bubble.hide()
        network.shutdown()
        super.onDestroy()
    }

    private fun update() {
        val fieldActive = inputStarted || focusedTextField() != null
        val wanted = fieldActive || settings[Flag.ALWAYS_SHOW] || starting || recorder != null || transcribing
        if (!wanted) keyboardToggled = false
        applyKeyboardMode()
        if (wanted == bubble.shown) return
        if (wanted) {
            bubble.show()
            askGpu()
        } else {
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
        if (softKeyboardController.showMode == SHOW_MODE_AUTO) focusedTextField()?.let(::tap)
    }

    // A real touch, not ACTION_CLICK: Chrome (the terminal of a web app) opens the keyboard only for a touch.
    // The touch also moves the cursor, so the cursor goes back to where it was.
    private fun tap(field: AccessibilityNodeInfo) {
        val bounds = Rect().also(field::getBoundsInScreen)
        val start = field.textSelectionStart
        val end = field.textSelectionEnd
        val path = Path().apply { moveTo(bounds.exactCenterX(), bounds.exactCenterY()) }
        val touch = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, TAP_MS)).build()
        dispatchGesture(touch, object : GestureResultCallback() {
            override fun onCompleted(description: GestureDescription) {
                if (start < 0 || end < 0) return
                focusedTextField()?.performAction(
                    AccessibilityNodeInfo.ACTION_SET_SELECTION,
                    Bundle().apply {
                        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
                        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
                    },
                )
            }
        }, null)
    }

    private fun toggleRecording() {
        if (transcribing || starting) return
        if (recorder == null) startRecording() else finishRecording()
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
