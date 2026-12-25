package com.shadow.nocturne

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.work.WorkManager
import com.shadow.nocturne.ui.theme.NocturneColors

/**
 * Настройки поиска текстов: источники (с их статистикой), автозагрузка на странице «Текст», только Wi-Fi и
 * загрузка текстов для всей библиотеки в фоне.
 */
@Composable
internal fun LyricsSourcesSettings(vm: NocturneViewModel) {
    val context = LocalContext.current.applicationContext
    var version by remember { mutableIntStateOf(0) }

    // Состояние фоновой загрузки берётся у WorkManager: оно верно и после перезапуска процесса.
    val works by WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(LyricsBulk.WORK_NAME)
        .collectAsState(initial = emptyList())
    val active = works.firstOrNull { !it.state.isFinished }
    val running = active != null
    val liveStatus = active?.progress?.getString(LyricsBulkWorker.PROGRESS_STATUS)

    DataCard {
        // Чтение `version` здесь заставляет блок перерисоваться после переключения.
        key(version) {
            LyricsSourceSettings.names.forEach { name ->
                val stat = LyricsSourceSettings.stat(context, name)

                SourceToggle(
                    title = name,
                    subtitle = if (stat.total == 0) "Ответов пока нет" else
                        "Ответов ${stat.total}: найдено ${stat.found}, пусто ${stat.empty}, ошибок ${stat.failed}",
                    checked = LyricsSourceSettings.enabled(context, name),
                    onChange = { LyricsSourceSettings.setEnabled(context, name, it); version++ }
                )
            }

            SourceToggle(
                title = "Искать текст автоматически",
                subtitle = "Когда на странице «Текст» у трека нет текста. Не чаще раза в 30 дней для одного трека",
                checked = LyricsSourceSettings.autoFetch(context),
                onChange = { LyricsSourceSettings.setAutoFetch(context, it); version++ }
            )
            SourceToggle(
                title = "Автозагрузка только по Wi-Fi",
                subtitle = "Относится и к загрузке для всей библиотеки",
                checked = LyricsSourceSettings.wifiOnly(context),
                onChange = { LyricsSourceSettings.setWifiOnly(context, it); version++ }
            )
        }

        val status = liveStatus ?: LyricsBulk.lastStatus(context)
        if (status != null) {
            Text(status, color = NocturneColors.SecondaryText, fontSize = 12.sp)
        } else {
            Hint(
                "Название и исполнитель уходят в выбранные источники.",
                "Загрузка идёт в фоне, пропускает треки с текстом и те, где текст недавно не нашёлся."
            )
        }
        TextButton(onClick = { if (running) LyricsBulk.stop(context) else LyricsBulk.start(vm, context) }) {
            Text(if (running) "Остановить" else "Загрузить тексты для всей библиотеки", color = NocturneColors.Purple)
        }
        TextButton(onClick = { LyricsSourceSettings.resetStats(context); version++ }) {
            Text("Сбросить статистику источников", color = NocturneColors.SecondaryText)
        }
    }
}

@Composable
internal fun SourceToggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = NocturneColors.MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = NocturneColors.SecondaryText, fontSize = 11.sp)
        }

        AppSwitch(checked = checked, onCheckedChange = onChange)
    }
}
