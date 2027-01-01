package org.alfa.mobile

/** One file, in UTF-16 units. */
internal const val LIMIT = 40_000
/** The single draft, which the system keeps in memory while the screen turns. */
internal const val DRAFT_LIMIT = 8000

internal fun canSave(text: String, saved: String): Boolean =
    text.isNotBlank() && text.length <= DRAFT_LIMIT && text != saved
