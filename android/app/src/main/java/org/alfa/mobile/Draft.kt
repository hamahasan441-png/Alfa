package org.alfa.mobile

internal const val LIMIT = 8000

internal fun canSave(text: String, saved: String): Boolean =
    text.isNotBlank() && text.length <= LIMIT && text != saved
