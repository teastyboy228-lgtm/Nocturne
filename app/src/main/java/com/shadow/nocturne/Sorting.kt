package com.shadow.nocturne

/**
 * Устойчивая сортировка по ключу. Ключ вычисляется один раз на элемент, а не при каждом
 * сравнении, поэтому сортировка тысяч треков по строковым ключам не создаёт лишних объектов.
 */
internal fun <T, K : Comparable<K>> sortByKey(items: List<T>, key: (T) -> K): List<T> {
    val keys = ArrayList<K>(items.size)

    items.forEach { keys.add(key(it)) }

    return items.indices.sortedBy { keys[it] }.map { items[it] }
}
