package com.shadow.nocturne

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId

// Теги нужны сценарию Baseline Profile и бенчмаркам (UiAutomator видит их как resource-id).
// На работу приложения они не влияют.
internal object UiTags {
    const val LibrarySongs = "library_songs"
    const val TrackRow = "track_row"
    const val MiniPlayer = "mini_player"
    const val QueueList = "queue_list"
}

@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.exposeTestTags(): Modifier = semantics { testTagsAsResourceId = true }

internal fun Modifier.uiTag(tag: String): Modifier = testTag(tag)