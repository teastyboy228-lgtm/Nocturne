@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

// Заглушки release: журнал плееров и проверки инвариантов кроссфейда есть только в сборках debug и diag.

internal fun CrossfadeController.attachLogger(player: ExoPlayer) = Unit

internal fun CrossfadeController.transitionName(reason: Int): String = ""

internal fun CrossfadeController.discontinuityName(reason: Int): String = ""

internal fun CrossfadeController.titleOf(item: MediaItem?): String = ""

internal fun CrossfadeController.scheduleProbes() = Unit

internal fun CrossfadeController.invariantViolations(): List<String> = emptyList()

internal fun CrossfadeController.heartbeatLine(): String = ""

internal fun CrossfadeController.stateLine(): String = ""
