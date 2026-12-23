package com.shadow.nocturne

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.favoritesDataStore by preferencesDataStore(
    name = "nocturne_favorites"
)

class FavoritesRepository(
    private val context: Context
) {
    private val favoritesKey =
        stringSetPreferencesKey("favorite_track_ids")

    // Получаем сохранённые идентификаторы избранных треков.
    val favoriteTrackIds: Flow<Set<String>> =
        context.favoritesDataStore.data.map { preferences ->
            preferences[favoritesKey] ?: emptySet()
        }

    // Переключает трек прямо внутри транзакции DataStore. Направление определяется по
    // реально сохранённому значению, поэтому быстрые повторные нажатия не теряются.
    suspend fun toggleFavorite(trackId: String) {
        context.favoritesDataStore.edit { preferences ->
            val currentFavorites =
                preferences[favoritesKey]?.toMutableSet()
                    ?: mutableSetOf()

            if (!currentFavorites.remove(trackId)) {
                currentFavorites.add(trackId)
            }

            preferences[favoritesKey] = currentFavorites
        }
    }

    // Заменяет избранное целиком (восстановление из резервной копии).
    suspend fun replaceAll(trackIds: Set<String>) {
        context.favoritesDataStore.edit { preferences ->
            preferences[favoritesKey] = trackIds
        }
    }

    // Добавляет или убирает сразу много треков одной записью (например, всю папку).
    suspend fun setFavorites(
        trackIds: Collection<String>,
        isFavorite: Boolean
    ) {
        if (trackIds.isEmpty()) return

        context.favoritesDataStore.edit { preferences ->
            val currentFavorites =
                preferences[favoritesKey]?.toMutableSet()
                    ?: mutableSetOf()

            if (isFavorite) {
                currentFavorites.addAll(trackIds)
            } else {
                currentFavorites.removeAll(trackIds.toSet())
            }

            preferences[favoritesKey] = currentFavorites
        }
    }
}
