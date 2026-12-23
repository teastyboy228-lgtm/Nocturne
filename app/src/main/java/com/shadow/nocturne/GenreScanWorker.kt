package com.shadow.nocturne

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException

/**
 * Проверка жанров в фоне. Работает как служба переднего плана с уведомлением (тип dataSync): при погашенном
 * экране процесс не усыпляется. При обрыве связи возвращает retry: WorkManager перезапустит работу, когда
 * появится сеть, а проверка продолжится с непроверенных треков (список проверенных сохраняется).
 */
internal class GenreScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = info("Проверка жанров", 0, 0)

    override suspend fun doWork(): Result {
        val app = applicationContext
        ArtistGenres.attach(app)
        Discogs.attach(app)
        LastFm.attach(app)

        try {
            setForeground(info("Проверка жанров", 0, 0))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Служба переднего плана из фона недоступна (Android 12+): работаем без уведомления, насколько система позволит.
            Diagnostics.event("Жанры: уведомление не показано (${e.javaClass.simpleName})")
        }

        val items = GenreScan.readInput(app)
        if (items.isEmpty()) return Result.success()

        var lastNotified = 0L
        val outcome = GenreScan.run(app, items) { text ->
            setProgress(workDataOf(PROGRESS_STATUS to text))

            // Уведомление обновляется не чаще раза в 3 секунды: чаще система его всё равно не показывает.
            val now = System.currentTimeMillis()
            if (now - lastNotified >= 3_000L) {
                lastNotified = now
                runCatching { setForeground(info(text, 0, 0)) }
            }
        }

        // Связь пропала: ещё несколько попыток по нарастающей паузе, дальше пользователь запускает проверку сам.
        return if (outcome.retry && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    private fun info(text: String, done: Int, total: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)

        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Проверка жанров", NotificationManager.IMPORTANCE_LOW)
            )
        }

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Nocturne: проверка жанров")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(total, done, total == 0)
            .build()

        return ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val PROGRESS_STATUS = "status"
        private const val CHANNEL_ID = "genre_scan"
        private const val NOTIFICATION_ID = 7301
        private const val MAX_ATTEMPTS = 6
    }
}
