package com.shadow.nocturne

/**
 * Куда переехал id трека при восстановлении копии. Если у id в копии есть отпечаток (копия v72 и новее), трек ищется
 * в новой библиотеке по отпечатку, и неопознанный пропускается. Если отпечатка нет (старая копия), id остаётся
 * только когда такой трек есть в библиотеке: так на том же устройстве ничего не теряется, а на другом чужие
 * оценки и жанры не прилипают к посторонним трекам.
 */
internal fun remapKeyedId(oldId: Long, backupIds: Set<Long>, libraryIds: Set<Long>, resolve: (Long) -> Long?): Long? =
    if (oldId in backupIds) resolve(oldId) else oldId.takeIf { it in libraryIds }
