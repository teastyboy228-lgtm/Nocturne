package com.shadow.nocturne

/**
 * Хранение счётчиков прослушиваний в виде строки «id:количество,id:количество».
 * Один формат для сервиса воспроизведения (запись) и интерфейса (чтение).
 */
internal object PlayCounts {
    fun parse(raw: String): Map<Long, Int> {
        return raw.split(',').mapNotNull { entry ->
            val parts = entry.split(':')

            if (parts.size == 2) {
                val id = parts[0].toLongOrNull()
                val count = parts[1].toIntOrNull()

                if (id != null && count != null) id to count else null
            } else {
                null
            }
        }.toMap()
    }

    fun serialize(counts: Map<Long, Int>): String {
        return counts.entries.joinToString(",") { "${it.key}:${it.value}" }
    }

    /** Увеличивает счётчик трека на единицу, сохраняя порядок остальных. */
    fun increment(raw: String, id: Long): String {
        val counts = LinkedHashMap(parse(raw))

        counts[id] = (counts[id] ?: 0) + 1

        return serialize(counts)
    }
}
