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
import android.widget.ImageView
import kotlin.math.abs
import kotlin.math.roundToInt

/** The size of the floating window, as bubble.css lays it out. */
private const val BUBBLE_DP = 40
private const val SIDE_DP = 40

enum class Phase { READY, LISTENING, TRANSCRIBING }

/** What the small button beside the badge does. */
enum class Side(val icon: Int, val label: Int) {
    CANCEL(R.drawable.cancel, R.string.cancel),
    RESEND(R.drawable.resend, R.string.resend),
    INSERT(R.drawable.insert, R.string.insert_again),
}

/**
 * The floating dictation button: the STT-Suite's badge in a small window over all apps. A tap and a long press are
 * reported; dragging moves it. A small button beside it cancels the recording while it listens, and otherwise offers
 * what is still waiting: a recording to send again, or a text to insert.
 */
@SuppressLint("ClickableViewAccessibility", "SetJavaScriptEnabled", "ViewConstructor")
class Bubble(
    context: Context,
    private val settings: Settings,
    private val onTap: () -> Unit,
    private val onLongPress: () -> Unit,
    private val onSide: (Side) -> Unit,
) : FrameLayout(context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val size = (BUBBLE_DP * resources.displayMetrics.density).roundToInt()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val page = WebView(context)

    // Where the user left the badge; it keeps its place relative to the text field (the page may move it
    // when the keyboard opens) and sits above the keyboard while that would cover it.
    private var restY = 0
    private var keyboardTop: Int? = null
    private var fieldTop: Int? = null
    private var fieldOffset: Int? = settings.bubbleFieldOffset
    // How far the window's y is from the screen's (the status bar, if the overlay is laid out below it).
    private var screenOffsetY = 0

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
        restY = startY
    }

    private val sideSize = (SIDE_DP * resources.displayMetrics.density).roundToInt()
    private val side = ImageView(context).apply { setOnClickListener { sideAction?.let(onSide) } }
    private val sideLayout = WindowManager.LayoutParams(
        sideSize,
        sideSize,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }
    private var sideShown = false
    private var sideAction: Side? = null
    private var waiting: Side? = null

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
        showSide()
        post {
            val onScreen = IntArray(2).also(::getLocationOnScreen)
            screenOffsetY = onScreen[1] - layout.y
            keepAboveKeyboard()
        }
    }

    fun hide() {
        if (!shown) return
        windows.removeView(this)
        shown = false
        showSide()
    }

    fun setPhase(value: Phase) {
        phase = value
        showSide()
        render()
    }

    /** The top edges of the keyboard and of the focused text field on the screen, `null` without one. */
    fun setScreenContext(keyboardTop: Int?, fieldTop: Int?) {
        this.keyboardTop = keyboardTop
        this.fieldTop = fieldTop
        keepAboveKeyboard()
    }

    private fun keepAboveKeyboard() {
        val avoid = settings[Flag.AVOID_KEYBOARD]
        val field = fieldTop.takeIf { avoid }
        val offset = fieldOffset
        val rest = if (field != null && offset != null) field + offset - screenOffsetY else restY
        val top = keyboardTop.takeIf { avoid }
        val above = if (top != null && rest + screenOffsetY + size > top) top - screenOffsetY - size else rest
        val wanted = above.coerceAtLeast(0)
        if (wanted == layout.y) return
        layout.y = wanted
        if (!shown) return
        windows.updateViewLayout(this, layout)
        showSide()
    }

    /** What waits for the user, offered whenever the button is ready; `null`: nothing. */
    fun setWaiting(value: Side?) {
        waiting = value
        showSide()
    }

    private fun showSide() {
        sideAction = when {
            !shown -> null
            phase == Phase.LISTENING -> Side.CANCEL
            phase == Phase.READY -> waiting.takeIf { settings[Flag.OFFER_WAITING] }
            else -> null
        }
        sideAction?.let {
            side.setImageResource(it.icon)
            side.contentDescription = context.inUiLanguage().getString(it.label)
            placeSide()
        }
        val wanted = sideAction != null
        if (wanted == sideShown) {
            if (wanted) windows.updateViewLayout(side, sideLayout)
            return
        }
        if (wanted) windows.addView(side, sideLayout) else windows.removeView(side)
        sideShown = wanted
    }

    // Beside the button, on the side with room, level with its middle.
    private fun placeSide() {
        val left = layout.x > resources.displayMetrics.widthPixels / 2
        sideLayout.x = if (left) layout.x - sideSize else layout.x + size
        sideLayout.y = layout.y + (size - sideSize) / 2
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
                    restY = layout.y
                    fieldOffset = fieldTop?.let { layout.y + screenOffsetY - it }
                    windows.updateViewLayout(this, layout)
                    if (sideShown) {
                        placeSide()
                        windows.updateViewLayout(side, sideLayout)
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                if (dragging) {
                    settings.bubblePosition = layout.x to layout.y
                    settings.bubbleFieldOffset = fieldOffset
                }
                else if (!longPressed) onTap()
            }
            MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
        }
        return true
    }
}
