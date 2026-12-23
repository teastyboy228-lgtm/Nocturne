package com.shadow.nocturne

import kotlinx.coroutines.launch

/** Состав меню действий над группой (исполнитель, альбом, жанр, год). */
class GroupMenuState(
    val title: String,
    val subtitle: String,
    val tracks: List<AudioTrack>,
    // Открыть страницу группы; null, если меню уже открыто на самой странице.
    val onOpen: (() -> Unit)? = null
)

internal fun parseLongSet(raw: String?): Set<Long> =
    raw.orEmpty().split(',').mapNotNullTo(LinkedHashSet()) { it.trim().toLongOrNull() }

internal fun NocturneViewModel.saveLibraryPrefs() {
    libraryPreferences.edit()
        .putString("hidden_tracks", hiddenTrackIds.joinToString(","))
        .putStringSet("hidden_folders", hiddenFolders.toSet())
        .putInt("min_seconds", minTrackSeconds)
        .putString("song_sort", librarySongSort)
        .putBoolean("song_asc", librarySongAscending)
        .putString("group_sort", libraryGroupSort)
        .putBoolean("group_asc", libraryGroupAscending)
        .putBoolean("grid", libraryGrid)
        .apply()
}

/** Перечитывает библиотеку, даже если MediaStore не менялся (изменились настройки скрытия). */
internal fun NocturneViewModel.reloadLibrary() {
    lastRawTracks = null
    coroutineScope.launch { loadAudioTracks() }
}

internal fun NocturneViewModel.hideTracks(ids: Collection<Long>) {
    if (ids.isEmpty()) return

    hiddenTrackIds = hiddenTrackIds + ids
    saveLibraryPrefs()
    reloadLibrary()
}

internal fun NocturneViewModel.unhideTracks(ids: Collection<Long>) {
    if (ids.isEmpty()) return

    hiddenTrackIds = hiddenTrackIds - ids.toSet()
    saveLibraryPrefs()
    reloadLibrary()
}

internal fun NocturneViewModel.setFolderHidden(path: String, hidden: Boolean) {
    hiddenFolders = if (hidden) hiddenFolders + path else hiddenFolders - path
    saveLibraryPrefs()
    reloadLibrary()
}

internal fun NocturneViewModel.setMinTrackSeconds(seconds: Int) {
    if (seconds == minTrackSeconds) return

    minTrackSeconds = seconds
    saveLibraryPrefs()
    reloadLibrary()
}
