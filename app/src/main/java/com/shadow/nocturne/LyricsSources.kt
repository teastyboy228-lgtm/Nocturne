package com.shadow.nocturne

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Ни один источник текстов не включён: искать негде. */
internal class NoLyricsSources : Exception("Все источники текстов отключены")

/** Сколько ответов источника дошло до разбора и чем они закончились. */
internal class SourceStat(val found: Int, val empty: Int, val failed: Int) {
    val total get() = found + empty + failed
}

/** Настройки поиска текстов: какие источники включены, автозагрузка, только Wi-Fi, и статистика источников. */
internal object LyricsSourceSettings {
    /** Названия в порядке приоритета: первый найденный синхронный текст выигрывает. */
    val names: List<String> get() = LyricsProviders.names

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("nocturne_lyrics_sources", Context.MODE_PRIVATE)

    fun enabled(context: Context, name: String) = prefs(context).getBoolean("on_$name", true)

    fun setEnabled(context: Context, name: String, on: Boolean) {
        prefs(context).edit().putBoolean("on_$name", on).apply()
    }

    /** Искать текст сам, когда открыта страница «Текст» трека без текста. По умолчанию выключено. */
    fun autoFetch(context: Context) = prefs(context).getBoolean("auto", false)

    fun setAutoFetch(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("auto", on).apply()
    }

    /** Автоматические и массовые загрузки идут только по сети без учёта трафика. */
    fun wifiOnly(context: Context) = prefs(context).getBoolean("wifi_only", true)

    fun setWifiOnly(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("wifi_only", on).apply()
    }

    /** Есть ли сеть, подходящая для автоматической загрузки с учётом настройки «только Wi-Fi». */
    fun networkAllowed(context: Context): Boolean {
        val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false

        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false

        return !wifiOnly(context) || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    /** kind: «found», «empty» или «failed». Вызывается из нескольких потоков. */
    fun record(context: Context, name: String, kind: String) {
        synchronized(this) {
            val prefs = prefs(context)
            val key = "${kind}_$name"

            prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
        }
    }

    fun stat(context: Context, name: String): SourceStat {
        val prefs = prefs(context)

        return SourceStat(prefs.getInt("found_$name", 0), prefs.getInt("empty_$name", 0), prefs.getInt("failed_$name", 0))
    }

    fun resetStats(context: Context) {
        synchronized(this) {
            val editor = prefs(context).edit()

            names.forEach { name -> listOf("found", "empty", "failed").forEach { editor.remove("${it}_$name") } }
            editor.apply()
        }
    }
}
