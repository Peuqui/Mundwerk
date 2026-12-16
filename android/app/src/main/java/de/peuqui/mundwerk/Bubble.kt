package de.peuqui.mundwerk

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/** The size of the floating window, as bubble.css lays it out. */
private const val BUBBLE_DP = 64

enum class Phase { READY, LISTENING, TRANSCRIBING }

/**
 * The floating dictation button: the STT-Suite's badge in a small window over all apps. A tap and a long press are
 * reported; dragging moves it.
 */
@SuppressLint("ClickableViewAccessibility", "SetJavaScriptEnabled", "ViewConstructor")
class Bubble(
    context: Context,
    private val settings: Settings,
    private val onTap: () -> Unit,
    private val onLongPress: () -> Unit,
) : FrameLayout(context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val size = (BUBBLE_DP * resources.displayMetrics.density).roundToInt()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val page = WebView(context)

    private var phase = Phase.READY
    private var gpu = false

    private val layout = WindowManager.LayoutParams(
        size,
        size,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        val metrics = resources.displayMetrics
        val (startX, startY) = settings.bubblePosition ?: (metrics.widthPixels - size to metrics.heightPixels / 2)
        x = startX
        y = startY
    }

    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false
    private var longPressed = false
    private val longPress = Runnable {
        longPressed = true
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        onLongPress()
    }

    init {
        page.setBackgroundColor(Color.TRANSPARENT)
        page.settings.javaScriptEnabled = true
        page.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) = render()
        }
        page.loadUrl("file:///android_asset/bubble.html")
        addView(page, LayoutParams(size, size))
    }

    // Own flag: isAttachedToWindow turns true only with the next layout pass, and events come faster than that.
    var shown = false
        private set

    fun show() {
        if (shown) return
        windows.addView(this, layout)
        shown = true
    }

    fun hide() {
        if (!shown) return
        windows.removeView(this)
        shown = false
    }

    fun setPhase(value: Phase) {
        phase = value
        render()
    }

    fun setGpu(value: Boolean) {
        gpu = value
        render()
    }

    private fun render() {
        page.evaluateJavascript("setPhase('${phase.name.lowercase()}'); setGpu($gpu)", null)
    }

    // The page gets no touches: the whole window is one button.
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = true

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                startX = layout.x
                startY = layout.y
                dragging = false
                longPressed = false
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (!dragging && !longPressed && (abs(dx) > slop || abs(dy) > slop)) {
                    dragging = true
                    removeCallbacks(longPress)
                }
                if (dragging) {
                    layout.x = startX + dx.roundToInt()
                    layout.y = startY + dy.roundToInt()
                    windows.updateViewLayout(this, layout)
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                if (dragging) settings.bubblePosition = layout.x to layout.y
                else if (!longPressed) onTap()
            }
            MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
        }
        return true
    }
}
