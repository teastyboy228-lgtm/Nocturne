package com.shadow.nocturne

import androidx.compose.foundation.layout.Column
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.shadow.nocturne.ui.theme.NocturneColors
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.coroutineContext

/**
 * Обложки из Cover Art Archive для альбомов, у которых в файлах обложки нет. Релиз ищется в MusicBrainz по
 * исполнителю и альбому, картинка берётся из Cover Art Archive. Сеть используется только в фоновой загрузке,
 * которую запускает пользователь; при показе списков запросов нет: загруженное читается с диска как запасной
 * вариант, когда в файле обложки нет (`readEmbeddedCover`).
 *
 * Файлы лежат в `files/online_covers`: `<ключ альбома>.jpg`, метка `<ключ>.miss` («искали, не нашли», 30 дней) и
 * `index.tsv` (адрес трека → ключ альбома). Всё это можно скачать заново, поэтому в резервную копию не входит.
 */
internal object OnlineCovers {
    private const val DIRECTORY = "online_covers"
    private const val INDEX = "index.tsv"
    private var index: HashMap<String, String>? = null

    private fun directory(context: Context) = File(context.applicationContext.filesDir, DIRECTORY)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("nocturne_online_covers", Context.MODE_PRIVATE)

    fun wifiOnly(context: Context) = prefs(context).getBoolean("wifi_only", true)

    fun setWifiOnly(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("wifi_only", on).apply()
    }

    fun lastStatus(context: Context): String? = prefs(context).getString("status", null)

    fun saveStatus(context: Context, text: String) {
        prefs(context).edit().putString("status", text).apply()
    }

    fun albumKey(artist: String, album: String): String {
        val source = Genres.squash(artist) + "|" + Genres.squash(album)

        return MessageDigest.getInstance("SHA-1").digest(source.toByteArray(Charsets.UTF_8)).take(10)
            .joinToString("") { "%02x".format(it) }
    }

    @Synchronized
    private fun loaded(context: Context): HashMap<String, String> {
        index?.let { return it }

        val map = HashMap<String, String>()

        runCatching {
            File(directory(context), INDEX).takeIf { it.exists() }?.forEachLine { line ->
                val parts = line.split('\t')

                if (parts.size == 2) map[parts[0]] = parts[1]
            }
        }

        index = map
        return map
    }

    /** Загруженная обложка трека или null. Вызывать вне главного потока. */
    fun read(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
        val key = synchronized(this) { loaded(context)[uri.toString()] } ?: return null
        val file = File(directory(context), "$key.jpg")

        if (!file.exists()) return null

        return runCatching { decodeAlbumCover(file.readBytes(), maxDimension) }.getOrNull()
    }

    /** Нужна ли альбому загрузка: файла ещё нет и недавно не искали. */
    fun needs(context: Context, key: String): Boolean {
        val dir = directory(context)

        return !File(dir, "$key.jpg").exists() && !MissPolicy.fresh(File(dir, "$key.miss").lastModified(), System.currentTimeMillis())
    }

    @Synchronized
    fun link(context: Context, uris: List<String>, key: String) {
        val map = loaded(context)

        uris.forEach { map[it] = key }
    }

    @Synchronized
    fun flush(context: Context) {
        val map = index ?: return

        runCatching {
            val file = File(directory(context), INDEX)
            val temp = File(directory(context), "$INDEX.tmp")

            file.parentFile?.mkdirs()
            temp.writeText(map.entries.joinToString("\n") { it.key + "\t" + it.value })

            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
        }
    }

    /** Удаляет всё загруженное. Обложки, которые уже показаны, обновятся при следующем запуске приложения. */
    @Synchronized
    fun clear(context: Context) {
        directory(context).deleteRecursively()
        index = null
    }

    /**
     * true — обложка найдена и сохранена. Сетевые ошибки пробрасываются. Вызывать вне главного потока.
     * «Не найдено» запоминается на 30 дней.
     */
    fun fetch(context: Context, artist: String, album: String): Boolean {
        val key = albumKey(artist, album)
        val target = File(directory(context), "$key.jpg")

        if (target.exists()) return true

        var query = "release:\"" + album.replace("\"", " ") + "\""

        if (artist.isNotBlank()) query += " AND artist:\"" + artist.replace("\"", " ") + "\""

        val releases = JSONObject(httpGet("https://musicbrainz.org/ws/2/release?fmt=json&limit=5&query=" + Uri.encode(query)))
            .optJSONArray("releases")?.objects().orEmpty()
        val wanted = Genres.squash(OnlineMatch.baseTitle(album))
        val candidates = releases
            .filter { it.optInt("score") >= 90 && Genres.squash(OnlineMatch.baseTitle(it.optString("title"))) == wanted }
            .take(3)

        for (release in candidates) {
            val bytes = try {
                httpGetBytes("https://coverartarchive.org/release/" + release.getString("id") + "/front-500")
            } catch (e: HttpError) {
                // 404: у этого выпуска нет обложки в архиве; пробуем следующий.
                if (e.code == 404) continue else throw e
            }

            if (decodeAlbumCover(bytes, 64) == null) continue

            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
            return true
        }

        runCatching {
            val miss = File(directory(context), "$key.miss")

            miss.parentFile?.mkdirs()
            miss.writeText("")
        }

        return false
    }

    /** Загрузка для всей библиотеки: по одному запросу на альбом, у которого нет обложки в файлах. */
    suspend fun run(context: Context, tracks: List<AudioTrack>, report: suspend (String) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            val groups = tracks.filter { !MetadataGuesser.isMissing(it.album) }
                .groupBy { albumKey(it.artist, it.album) }.entries.toList()
            var found = 0
            var missed = 0
            var skipped = 0
            var errors = 0
            var inARow = 0

            fun summary(prefix: String) =
                "$prefix: найдено $found, не найдено $missed, пропущено $skipped" + if (errors > 0) ", ошибок $errors" else ""

            try {
                for ((position, entry) in groups.withIndex()) {
                    coroutineContext.ensureActive()
                    report("Обложки ${position + 1} из ${groups.size} · найдено $found")

                    val group = entry.value
                    val first = group.first()

                    if (!needs(context, entry.key)) {
                        skipped++
                        continue
                    }

                    // Если обложка в файлах есть (или файл не читается), альбом пропускается.
                    val embedded = readEmbeddedCover(context, first.uri, 64)

                    if (!embedded.ok || embedded.bitmap != null) {
                        skipped++
                        continue
                    }

                    try {
                        val artist = if (MetadataGuesser.isMissing(first.artist)) "" else first.artist

                        if (fetch(context, artist, first.album)) {
                            link(context, group.map { it.uri.toString() }, entry.key)
                            group.forEach {
                                CoverDiskCache.forget(context, it)
                                AlbumCoverCache.forget(it.uri)
                            }
                            found++
                            if (found % 25 == 0) flush(context)
                        } else {
                            missed++
                        }

                        inARow = 0
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errors++

                        if (++inARow >= 5) {
                            saveStatus(context, summary("Нет связи, продолжим позже"))
                            return@withContext true
                        }
                    }
                }

                saveStatus(context, summary("Готово"))
                false
            } finally {
                flush(context)
            }
        }

    const val WORK_NAME = "nocturne_online_covers"

    fun start(vm: NocturneViewModel, context: Context) {
        val app = context.applicationContext
        val tracks = vm.audioTracks

        if (tracks.isEmpty()) {
            saveStatus(app, "Библиотека пуста")
            return
        }

        vm.viewModelScope.launch {
            withContext(Dispatchers.IO) { LyricsBulk.writeInput(app, tracks) }
            saveStatus(app, "Загрузка поставлена в очередь")

            val network = if (wifiOnly(app)) NetworkType.UNMETERED else NetworkType.CONNECTED
            val request = OneTimeWorkRequestBuilder<OnlineCoversWorker>()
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
}

internal class OnlineCoversWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = info("Загрузка обложек")

    override suspend fun doWork(): Result {
        val app = applicationContext

        try {
            setForeground(info("Загрузка обложек"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diagnostics.event("Обложки: уведомление не показано (${e.javaClass.simpleName})")
        }

        val tracks = LyricsBulk.readInput(app)

        if (tracks.isEmpty()) return Result.success()

        var lastNotified = 0L
        val retry = OnlineCovers.run(app, tracks) { text ->
            setProgress(workDataOf(PROGRESS_STATUS to text))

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
                NotificationChannel(CHANNEL_ID, "Загрузка обложек", NotificationManager.IMPORTANCE_LOW)
            )
        }

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Nocturne: загрузка обложек")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .build()

        return ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val PROGRESS_STATUS = "status"
        private const val CHANNEL_ID = "online_covers"
        private const val NOTIFICATION_ID = 7303
        private const val MAX_ATTEMPTS = 6
    }
}

@Composable
internal fun OnlineCoversSettings(vm: NocturneViewModel) {
    val context = LocalContext.current.applicationContext
    var version by remember { mutableIntStateOf(0) }
    val works by WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(OnlineCovers.WORK_NAME)
        .collectAsState(initial = emptyList())
    val active = works.firstOrNull { !it.state.isFinished }
    val running = active != null
    val liveStatus = active?.progress?.getString(OnlineCoversWorker.PROGRESS_STATUS)

    DataCard {
        androidx.compose.runtime.key(version) {
            SourceToggle(
                title = "Загружать только по Wi-Fi",
                subtitle = "Для треков без обложки в файле: Cover Art Archive через MusicBrainz",
                checked = OnlineCovers.wifiOnly(context),
                onChange = { OnlineCovers.setWifiOnly(context, it); version++ }
            )
        }

        val status = liveStatus ?: OnlineCovers.lastStatus(context)
        if (status != null) {
            Text(status, color = NocturneColors.SecondaryText, fontSize = 12.sp)
        } else {
            Hint(
                "Исполнитель и альбом уходят в интернет.",
                "Загрузка идёт в фоне и пропускает альбомы с обложкой в файлах. Уже показанные обложки обновятся при следующем запуске."
            )
        }

        Column {
            TextButton(onClick = { if (running) OnlineCovers.stop(context) else OnlineCovers.start(vm, context) }) {
                Text(if (running) "Остановить" else "Найти недостающие обложки", color = NocturneColors.Purple)
            }
            TextButton(onClick = { OnlineCovers.clear(context); OnlineCovers.saveStatus(context, "Загруженные обложки удалены"); version++ }) {
                Text("Удалить загруженные", color = NocturneColors.SecondaryText)
            }
        }
    }
}
