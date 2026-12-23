package com.shadow.nocturne

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.coroutineContext

/**
 * Загрузка текстов для всей библиотеки в фоне. Идёт теми же источниками, что и поиск для одного трека; пропускает
 * треки, у которых текст уже есть (файл .lrc, загруженный или в тегах) или недавно не нашёлся. Найденное лежит
 * на диске, поэтому прерванная работа при повторе продолжается с того же места.
 */
internal object LyricsBulk {
    const val WORK_NAME = "nocturne_lyrics_bulk"
    private const val INPUT_FILE = "lyrics_bulk_input.json"
    private const val PAUSE_MS = 400L
    private const val MAX_IN_A_ROW = 5

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("nocturne_lyrics_bulk", Context.MODE_PRIVATE)

    /** Итог последнего прогона. */
    fun lastStatus(context: Context): String? = prefs(context).getString("status", null)

    fun saveStatus(context: Context, text: String) {
        prefs(context).edit().putString("status", text).apply()
    }

    fun start(vm: NocturneViewModel, context: Context) {
        val app = context.applicationContext
        val tracks = vm.audioTracks

        if (tracks.isEmpty()) {
            saveStatus(app, "Библиотека пуста")
            return
        }

        vm.viewModelScope.launch {
            withContext(Dispatchers.IO) { writeInput(app, tracks) }
            saveStatus(app, "Загрузка поставлена в очередь")

            val network = if (LyricsSourceSettings.wifiOnly(app)) NetworkType.UNMETERED else NetworkType.CONNECTED
            val request = OneTimeWorkRequestBuilder<LyricsBulkWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()

            WorkManager.getInstance(app).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }

    fun stop(context: Context) {
        val app = context.applicationContext

        WorkManager.getInstance(app).cancelUniqueWork(WORK_NAME)
        saveStatus(app, "Остановлено")
    }

    /** Снимок библиотеки для фоновых загрузок (тексты и обложки). */
    fun writeInput(context: Context, tracks: List<AudioTrack>) {
        val array = JSONArray()

        tracks.forEach {
            array.put(
                JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist).put("album", it.album)
                    .put("uri", it.uri.toString()).put("duration", it.duration).put("folder", it.folderPath)
                    .put("year", it.year).put("size", it.sizeBytes).put("mime", it.mimeType)
                    .put("file", it.fileName).put("dir", it.relativeDir)
            )
        }

        File(context.filesDir, INPUT_FILE).writeText(array.toString())
    }

    fun readInput(context: Context): List<AudioTrack> {
        val file = File(context.filesDir, INPUT_FILE)

        if (!file.exists()) return emptyList()

        return runCatching {
            val array = JSONArray(file.readText())

            (0 until array.length()).map {
                val item = array.getJSONObject(it)

                AudioTrack(
                    id = item.getLong("id"), title = item.getString("title"), artist = item.getString("artist"),
                    album = item.getString("album"), uri = Uri.parse(item.getString("uri")),
                    duration = item.getLong("duration"), folderPath = item.optString("folder"),
                    year = item.optInt("year"), sizeBytes = item.optLong("size"), mimeType = item.optString("mime"),
                    fileName = item.optString("file"), relativeDir = item.optString("dir")
                )
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Проходит по трекам. [report] получает строку состояния и число обработанных треков.
     * Возвращает true, если связь пропала и работу стоит повторить позже.
     */
    suspend fun run(context: Context, tracks: List<AudioTrack>, report: suspend (String) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            var found = 0
            var missed = 0
            var skipped = 0
            var errors = 0
            var inARow = 0

            fun summary(prefix: String) =
                "$prefix: найдено $found, не найдено $missed, пропущено $skipped" + if (errors > 0) ", ошибок $errors" else ""

            for ((index, track) in tracks.withIndex()) {
                coroutineContext.ensureActive()
                report("Тексты ${index + 1} из ${tracks.size} · найдено $found")

                if (OnlineLyrics.recentMiss(context, track, syncedOnly = false) || !loadTrackLyrics(context, track).isEmpty) {
                    skipped++
                    continue
                }

                try {
                    if (OnlineLyrics.download(context, track, syncedOnly = false, skipRecentMiss = true)) found++ else missed++
                    inARow = 0
                } catch (e: CancellationException) {
                    throw e
                } catch (e: NoLyricsSources) {
                    saveStatus(context, "Все источники текстов отключены")
                    return@withContext false
                } catch (e: Exception) {
                    errors++

                    if (++inARow >= MAX_IN_A_ROW) {
                        saveStatus(context, summary("Нет связи, продолжим позже"))
                        return@withContext true
                    }
                }

                delay(PAUSE_MS)
            }

            saveStatus(context, summary("Готово"))
            false
        }
}

internal class LyricsBulkWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = info("Загрузка текстов")

    override suspend fun doWork(): Result {
        val app = applicationContext

        try {
            setForeground(info("Загрузка текстов"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diagnostics.event("Тексты: уведомление не показано (${e.javaClass.simpleName})")
        }

        val tracks = LyricsBulk.readInput(app)

        if (tracks.isEmpty()) return Result.success()

        var lastNotified = 0L
        val retry = LyricsBulk.run(app, tracks) { text ->
            setProgress(workDataOf(PROGRESS_STATUS to text))

            // Уведомление обновляется не чаще раза в 3 секунды.
            val now = System.currentTimeMillis()

            if (now - lastNotified >= 3_000L) {
                lastNotified = now
                runCatching { setForeground(info(text)) }
            }
        }

        return if (retry && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    private fun info(text: String): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)

        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Загрузка текстов", NotificationManager.IMPORTANCE_LOW)
            )
        }

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Nocturne: загрузка текстов")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .build()

        return ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val PROGRESS_STATUS = "status"
        private const val CHANNEL_ID = "lyrics_bulk"
        private const val NOTIFICATION_ID = 7302
        private const val MAX_ATTEMPTS = 6
    }
}
