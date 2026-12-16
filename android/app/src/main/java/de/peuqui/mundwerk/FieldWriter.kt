package de.peuqui.mundwerk

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/** Writes a dictation at the cursor of the focused text field. `false`: there is no field to write into. */
fun AccessibilityService.writeAtCursor(text: String): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return replaceFieldText(text)
    // Android 13 on: as a keyboard does it.
    val connection = inputMethod?.takeIf { it.currentInputStarted }?.currentInputConnection ?: return false
    val surrounding = connection.getSurroundingText(1, 0, 0)
    val before = surrounding?.let { it.text.getOrNull(it.selectionStart - 1) }
    connection.commitText(spacingPrefix(before, text) + text, 1, null)
    return true
}

/** Before Android 13 a service can only set the whole text of a field, so the dictation is spliced into it. */
private fun AccessibilityService.replaceFieldText(text: String): Boolean {
    val field = focusedTextField() ?: return false
    val old = if (field.isShowingHintText) "" else field.text?.toString().orEmpty()
    // A field that does not tell where its cursor is gets the dictation at the end.
    val start = field.textSelectionStart.takeIf { it in 0..old.length } ?: old.length
    val end = field.textSelectionEnd.takeIf { it in start..old.length } ?: start
    val inserted = spacingPrefix(old.getOrNull(start - 1), text) + text
    val set = field.performAction(
        AccessibilityNodeInfo.ACTION_SET_TEXT,
        Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, old.replaceRange(start, end, inserted))
        },
    )
    if (!set) return false
    val cursor = start + inserted.length
    field.performAction(
        AccessibilityNodeInfo.ACTION_SET_SELECTION,
        Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor)
        },
    )
    return true
}

fun AccessibilityService.focusedTextField(): AccessibilityNodeInfo? =
    findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
