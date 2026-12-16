package de.peuqui.mundwerk

/** A space before the dictation when it follows text directly (`before`: the character left of the cursor). */
fun spacingPrefix(before: Char?, text: String): String =
    if (before != null && !before.isWhitespace() && text.firstOrNull()?.isWhitespace() == false) " " else ""
