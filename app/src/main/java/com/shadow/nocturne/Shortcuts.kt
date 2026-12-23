package com.shadow.nocturne

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

internal const val ACTION_RANDOM_MIX = "com.shadow.nocturne.action.RANDOM_MIX"
internal const val ACTION_LAST_PLAYLIST = "com.shadow.nocturne.action.LAST_PLAYLIST"

private const val SHORTCUT_PREFS = "nocturne_shortcuts"
private const val KEY_LAST_PLAYLIST = "last_playlist_id"

/** Ярлыки приложения (долгое нажатие на значок): «Случайный микс» и последний проигранный плейлист. */
internal object NocturneShortcuts {
    /** Публикует ярлыки; название второго — имя последнего плейлиста (его нет — ярлыка нет). */
    fun publish(context: Context) {
        val app = context.applicationContext
        val lastId = app.getSharedPreferences(SHORTCUT_PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_PLAYLIST, null)
        val lastName = lastId?.let { id -> PlaylistRepository(app).getPlaylists().firstOrNull { it.id == id }?.name }
        val icon = IconCompat.createWithResource(app, R.mipmap.ic_launcher)

        fun shortcut(id: String, action: String, label: String) = ShortcutInfoCompat.Builder(app, id)
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(icon)
            .setIntent(Intent(action).setClass(app, MainActivity::class.java))
            .build()

        val shortcuts = ArrayList<ShortcutInfoCompat>()

        shortcuts.add(shortcut("random_mix", ACTION_RANDOM_MIX, "Случайный микс"))

        if (lastName != null) shortcuts.add(shortcut("last_playlist", ACTION_LAST_PLAYLIST, lastName))

        runCatching { ShortcutManagerCompat.setDynamicShortcuts(app, shortcuts) }
    }
}

/** Запоминает плейлист, который слушали последним, и обновляет ярлык. */
internal fun NocturneViewModel.rememberLastPlaylist(playlistId: String) {
    val prefs = context.getSharedPreferences(SHORTCUT_PREFS, Context.MODE_PRIVATE)

    if (prefs.getString(KEY_LAST_PLAYLIST, null) == playlistId) return

    prefs.edit().putString(KEY_LAST_PLAYLIST, playlistId).apply()
    Thread { NocturneShortcuts.publish(context) }.start()
}

/** Запрос от ярлыка: выполняется сразу, а при холодном старте — когда загрузится библиотека. */
internal fun NocturneViewModel.requestShortcut(action: String) {
    pendingShortcut = action
    runPendingShortcut()
}

internal fun NocturneViewModel.runPendingShortcut() {
    val action = pendingShortcut ?: return

    if (audioTracks.isEmpty()) return

    pendingShortcut = null

    when (action) {
        ACTION_RANDOM_MIX -> {
            val mix = MixBuilder.randomMix(audioTracks)

            randomMixIds = mix.map { it.id.toString() }

            if (mix.isNotEmpty()) {
                playPlaylistTrack(mix, 0)
                showingNowPlaying = true
            }
        }

        ACTION_LAST_PLAYLIST -> {
            val id = context.getSharedPreferences(SHORTCUT_PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_PLAYLIST, null)
            val tracks = userPlaylists.firstOrNull { it.id == id }?.trackIds?.mapNotNull { libraryTrackById[it] }.orEmpty()

            if (tracks.isNotEmpty()) {
                playPlaylistTrack(tracks, 0)
                showingNowPlaying = true
            }
        }
    }
}
