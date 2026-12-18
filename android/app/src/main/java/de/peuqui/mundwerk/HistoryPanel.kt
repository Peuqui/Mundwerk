package de.peuqui.mundwerk

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

private const val MARGIN_DP = 8
private const val PADDING_DP = 16

/** The share of the screen's height the list takes at most; more entries scroll. */
private const val HEIGHT_SHARE = 0.4

/**
 * The history over the app in use, above or below the button. A tap on an entry picks it, a tap anywhere else closes
 * the list. It never takes the focus, so the text field stays active.
 */
class HistoryPanel(private val context: Context, private val onPick: (String) -> Unit) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var shown: View? = null

    @SuppressLint("ClickableViewAccessibility")
    fun open(entries: List<Entry>, buttonTop: Int, buttonBottom: Int) {
        close()
        val themed = ContextThemeWrapper(context.inUiLanguage(), R.style.Mundwerk)
        val metrics = context.resources.displayMetrics
        fun pixels(dp: Int) = (dp * metrics.density).roundToInt()

        val list = LinearLayout(themed).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pixels(PADDING_DP), pixels(MARGIN_DP), pixels(PADDING_DP), pixels(MARGIN_DP))
        }
        list.showHistory(entries) {
            close()
            onPick(it)
        }
        if (entries.isEmpty()) {
            list.addView(TextView(themed).apply {
                setText(R.string.history_empty)
                setTextColor(themed.getColor(R.color.text_secondary))
            })
        }
        val view = ScrollView(themed).apply {
            setBackgroundResource(R.drawable.card)
            addView(list)
            setOnTouchListener { _, event ->
                val outside = event.actionMasked == MotionEvent.ACTION_OUTSIDE
                if (outside) close()
                outside
            }
        }

        val width = metrics.widthPixels - 2 * pixels(MARGIN_DP)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((metrics.heightPixels * HEIGHT_SHARE).toInt(), View.MeasureSpec.AT_MOST),
        )
        val height = view.measuredHeight
        val layout = WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            // On the side of the button with more room.
            y = if (buttonTop > metrics.heightPixels - buttonBottom) (buttonTop - height).coerceAtLeast(0) else buttonBottom
        }
        windows.addView(view, layout)
        shown = view
    }

    fun close() {
        shown?.let(windows::removeView)
        shown = null
    }
}
