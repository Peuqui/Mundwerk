package de.peuqui.mundwerk

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Shows the dictation button while a text field has the focus: tap to record, tap again to have the STT-Suite
 * transcribe and write the text at the cursor; a long press brings or hides the keyboard.
 */
class DictationService : AccessibilityService() {
    private lateinit var settings: Settings
    private lateinit var bubble: Bubble
    private val network = Executors.newSingleThreadExecutor()
    private var recorder: Recorder? = null
    private var transcribing = false

    private var fieldActive = false

    // Set by a long press: the keyboard is the other way round than set, until the field is left.
    private var keyboardToggled = false

    override fun onServiceConnected() {
        settings = Settings(this)
        bubble = Bubble(this, settings, ::toggleRecording, ::toggleKeyboard)
        update()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) = update()

    override fun onInterrupt() {}

    override fun onDestroy() {
        recorder?.stop()
        bubble.hide()
        network.shutdown()
        super.onDestroy()
    }

    private fun update() {
        fieldActive = focusedTextField() != null
        val wanted = fieldActive || recorder != null || transcribing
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
        // Without a field there is no button, so the keyboard must not be held down either.
        val hidden = fieldActive && settings.keyboardHidden != keyboardToggled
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
        if (transcribing) return
        val running = recorder
        if (running == null) {
            startRecording()
        } else {
            recorder = null
            transcribe(running.stop())
        }
    }

    private fun startRecording() {
        if (settings.servers.isEmpty()) return tell(getString(R.string.error_no_server))
        recorder = Recorder.start() ?: return tell(getString(R.string.error_microphone))
        bubble.setPhase(Phase.LISTENING)
    }

    private fun client() = SttClient(settings.servers, settings.token, settings.device, settings.language)

    private fun transcribe(wav: ByteArray) {
        transcribing = true
        bubble.setPhase(Phase.TRANSCRIBING)
        val client = client()
        network.execute {
            val result = runCatching { client.transcribe(wav) }
            mainExecutor.execute {
                transcribing = false
                bubble.setPhase(Phase.READY)
                result.fold(::insert, ::report)
                update()
                askGpu()
            }
        }
    }

    private fun insert(text: String) {
        if (text.isNotEmpty() && !writeAtCursor(text)) tell(getString(R.string.error_not_inserted, text))
    }

    private fun report(error: Throwable) {
        tell(if (error is Unreachable) getString(R.string.error_unreachable, error.message) else error.message.orEmpty())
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

    private fun tell(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
