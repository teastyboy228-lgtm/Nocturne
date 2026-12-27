package com.shadow.nocturne

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkManager
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.delay

/** Фоновые задачи, которые запускаются сами при появлении новых треков (и раз в неделю). */
internal object AutoTasks {
    const val GENRES = "genres"
    const val LYRICS = "lyrics"
    const val COVERS = "covers"

    private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("nocturne_auto_tasks", Context.MODE_PRIVATE)

    fun enabled(context: Context, task: String) = prefs(context).getBoolean(task, false)

    fun setEnabled(context: Context, task: String, value: Boolean) {
        // Отметка о прошлом запуске сбрасывается: включённая задача отработает сразу.
        prefs(context).edit().putBoolean(task, value).remove("fp_$task").apply()
    }

    suspend fun start(vm: NocturneViewModel, context: Context) {
        val tracks = vm.audioTracks
        if (tracks.isEmpty()) return

        val week = System.currentTimeMillis() / WEEK_MS
        val fingerprint = "$week:${tracks.size}:${tracks.sumOf { it.id }}"

        fun due(task: String): Boolean {
            if (!enabled(context, task) || prefs(context).getString("fp_$task", null) == fingerprint) return false
            prefs(context).edit().putString("fp_$task", fingerprint).apply()
            return true
        }

        if (due(GENRES)) GenreScan.start(vm, context, unmetered = LyricsSourceSettings.wifiOnly(context))
        if (due(LYRICS)) LyricsBulk.start(vm, context)

        if (due(COVERS)) {
            // Обложки и тексты берут список треков из одного файла: не пишем его одновременно.
            delay(10_000L)
            OnlineCovers.start(vm, context)
        }
    }
}

/** Запуск автозадач при открытом приложении и применение найденных жанров. */
@Composable
internal fun AutoTasksEffect(vm: NocturneViewModel) {
    val context = LocalContext.current.applicationContext
    val works by WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(GenreScan.WORK_NAME)
        .collectAsState(initial = emptyList())
    val scanning = works.any { !it.state.isFinished }
    val count = vm.audioTracks.size

    LaunchedEffect(count) {
        if (count == 0) return@LaunchedEffect
        delay(5_000L)
        AutoTasks.start(vm, context)
    }

    LaunchedEffect(count > 0, scanning) {
        if (count > 0 && !scanning && AutoTasks.enabled(context, AutoTasks.GENRES)) {
            GenreScan.applySafe(vm, context)
        }
    }
}

@Composable
internal fun AutoSettings(vm: NocturneViewModel) {
    val context = LocalContext.current.applicationContext
    var version by remember { mutableIntStateOf(0) }
    var autoResume by remember { mutableStateOf(AutoResume.isEnabled(context)) }

    fun toggleTask(task: String, value: Boolean) {
        AutoTasks.setEnabled(context, task, value)
        version++
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("ИЗ ИНТЕРНЕТА", color = NocturneColors.SecondaryText, fontSize = 12.sp)

        DataCard {
            key(version) {
                SourceToggle(
                    title = "Авто-поиск жанров",
                    subtitle = "Для новых треков. Пустые жанры заполняются сами, расхождения ждут проверки",
                    checked = AutoTasks.enabled(context, AutoTasks.GENRES),
                    onChange = { toggleTask(AutoTasks.GENRES, it) }
                )
                SourceToggle(
                    title = "Авто-загрузка текстов",
                    subtitle = "Для треков без текста",
                    checked = AutoTasks.enabled(context, AutoTasks.LYRICS),
                    onChange = { toggleTask(AutoTasks.LYRICS, it) }
                )
                SourceToggle(
                    title = "Авто-загрузка обложек",
                    subtitle = "Для альбомов без обложки",
                    checked = AutoTasks.enabled(context, AutoTasks.COVERS),
                    onChange = { toggleTask(AutoTasks.COVERS, it) }
                )
                SourceToggle(
                    title = "Искать текст при открытии",
                    subtitle = "Когда на странице «Текст» у трека нет текста",
                    checked = LyricsSourceSettings.autoFetch(context),
                    onChange = { LyricsSourceSettings.setAutoFetch(context, it); version++ }
                )
                SourceToggle(
                    title = "Только по Wi-Fi",
                    subtitle = "Для фоновой загрузки",
                    checked = LyricsSourceSettings.wifiOnly(context),
                    onChange = {
                        LyricsSourceSettings.setWifiOnly(context, it)
                        OnlineCovers.setWifiOnly(context, it)
                        version++
                    }
                )
            }
        }

        Text("НА УСТРОЙСТВЕ", color = NocturneColors.SecondaryText, fontSize = 12.sp)

        DataCard {
            SourceToggle(
                title = "Измерять громкость",
                subtitle = "Треки без тегов: играющий и два следующих",
                checked = PlaybackOptions.rgAutoAnalyze,
                onChange = {
                    PlaybackOptions.rgAutoAnalyze = it
                    PlaybackOptions.save(vm.context)
                    vm.nocturnePlayer.applyPlaybackOptions()
                }
            )
            SourceToggle(
                title = "Продолжать при подключении наушников",
                subtitle = "Если музыка остановилась из-за отключения",
                checked = autoResume,
                onChange = {
                    autoResume = it
                    AutoResume.setEnabled(context, it)
                }
            )
        }

        Text("РЕЗЕРВНАЯ КОПИЯ", color = NocturneColors.SecondaryText, fontSize = 12.sp)

        DataCard { AutoBackupSettings() }
    }
}
