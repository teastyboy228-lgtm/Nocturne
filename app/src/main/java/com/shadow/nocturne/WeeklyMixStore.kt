package com.shadow.nocturne

import android.content.Context
import java.io.File

/** Файл с недельными миксами (`files/weekly_mixes.txt`). Запись атомарная: временный файл, затем переименование. */
internal class WeeklyMixStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "weekly_mixes.txt")

    fun load(): WeeklyMixState? = try {
        if (file.exists()) WeeklyMixes.decode(file.readText()) else null
    } catch (_: Exception) {
        null
    }

    fun save(state: WeeklyMixState) {
        try {
            val temp = File(file.parentFile, "weekly_mixes.tmp")

            temp.writeText(WeeklyMixes.encode(state))

            if (!temp.renameTo(file)) {
                file.writeText(WeeklyMixes.encode(state))
                temp.delete()
            }
        } catch (_: Exception) {
            // Миксы не сохранились: при следующем запуске они соберутся заново.
        }
    }
}
