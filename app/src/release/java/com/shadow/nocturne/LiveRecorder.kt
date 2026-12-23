package com.shadow.nocturne

import android.content.Context
import java.io.File

/** Заглушка release: запись сессии есть только в сборках debug и diag. */
internal object LiveRecorder {
    const val HEARTBEAT_MS = 5_000L

    var enabled = false

    fun init(appContext: Context) = Unit

    fun switchEnabled(value: Boolean) = Unit

    fun currentFile(): File? = null

    fun line(text: String) = Unit

    fun onEvent(text: String) = Unit

    fun flush() = Unit
}
