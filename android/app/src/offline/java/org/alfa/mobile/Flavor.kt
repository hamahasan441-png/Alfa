package org.alfa.mobile

import android.content.Context

/** This build has no internet permission, so no provider can be connected. */
internal const val CONNECTED = false

/** This build may not ask how the phone is connected. */
@Suppress("UNUSED_PARAMETER")
internal fun linked(app: Context) = "not known"

internal object Working {
    var visible = false
    @Suppress("UNUSED_PARAMETER")
    fun set(app: Context, moment: Moment, left: Int, chat: String, title: String) = Unit
}
