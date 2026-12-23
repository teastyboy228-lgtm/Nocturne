@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import android.content.Context
import android.os.Handler
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/** Заглушка release: диагностика сервиса в эту сборку не входит (см. src/diag). */
internal object ServiceDiagnostics {
    @Suppress("UNUSED_PARAMETER")
    fun start(
        context: Context,
        handler: Handler,
        player: () -> ExoPlayer?,
        crossfade: () -> CrossfadeController?,
        rg: () -> Triple<Float, Float, Int>,
        sleepFading: () -> Boolean,
        controllers: () -> List<String>,
        ownPlaying: () -> Int,
        effectsSummary: () -> String
    ) = Unit

    fun stop() = Unit

    fun onSeek() = Unit

    fun onCommand(command: Int, packageName: String) = Unit

    fun onSuppression(reason: Int) = Unit

    fun onPlayWhenReady(playWhenReady: Boolean, reason: Int) = Unit
}
