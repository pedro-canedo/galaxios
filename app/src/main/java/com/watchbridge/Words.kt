package com.watchbridge

import android.content.Context
import androidx.annotation.StringRes

/** The app, for words in its language where no Context is at hand (set when the app starts). */
internal object Words {
    lateinit var context: Context
}

/** A string of this app in the watch's language, with its arguments. */
internal fun words(@StringRes id: Int, vararg args: Any?): String =
    if (args.isEmpty()) Words.context.getString(id) else Words.context.getString(id, *args)
