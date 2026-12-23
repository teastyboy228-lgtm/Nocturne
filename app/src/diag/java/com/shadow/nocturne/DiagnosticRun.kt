package com.shadow.nocturne

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Запуск полной диагностики: состояние для интерфейса и управление задачей.
 * Проверка выполняется в области ViewModel, поэтому не прерывается сменой экрана.
 */
internal object DiagnosticRun {
    class Progress(val done: Int, val total: Int, val title: String)

    class Result(
        val verdict: String,
        val okCount: Int,
        val warnCount: Int,
        val failCount: Int,
        val displayPath: String,
        val saved: DiagnosticStorage.SavedReport?,
        val note: String?
    )

    var running by mutableStateOf(false)
        private set
    var dialogVisible by mutableStateOf(false)
        private set
    var progress by mutableStateOf(Progress(0, 1, "Подготовка"))
        private set
    var result by mutableStateOf<Result?>(null)
        private set

    private var job: Job? = null

    fun start(vm: NocturneViewModel) {
        dialogVisible = true

        if (running) return

        running = true
        result = null
        progress = Progress(0, 1, "Подготовка")

        job = vm.coroutineScope.launch {
            val suite = DiagnosticSuite(vm)
            var note: String? = null
            val fileName = DiagnosticStorage.fileName()

            LiveRecorder.line("полная диагностика запущена, файл $fileName")

            val text = try {
                suite.run(
                    onProgress = { done, total, title -> progress = Progress(done, total, title) },
                    onStream = { partial ->
                        withContext(Dispatchers.IO) { DiagnosticStorage.writeProgress(vm.context, fileName, partial) }
                    }
                )
            } catch (cancelled: CancellationException) {
                note = "Проверка прервана: в файл записано то, что успели собрать"
                suite.partialReport()
            } catch (error: Throwable) {
                note = "Проверка остановилась из-за ошибки: ${error.message}"
                suite.partialReport()
            }

            // Сохранение и итог выполняются даже после отмены.
            withContext(NonCancellable) {
                val finalText = if (note != null) "$text\n\n[$note]\n" else text
                val saved = withContext(Dispatchers.IO) {
                    runCatching { DiagnosticStorage.save(vm.context, finalText, name = fileName) }.getOrNull()
                }

                result = Result(
                    verdict = suite.verdict,
                    okCount = suite.okCount,
                    warnCount = suite.warnCount,
                    failCount = suite.failCount,
                    displayPath = saved?.displayPath ?: "не удалось сохранить файл",
                    saved = saved,
                    note = note
                )
                running = false
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    fun dismiss() {
        dialogVisible = false
    }
}

@Composable
internal fun DiagnosticRunDialog() {
    if (!DiagnosticRun.dialogVisible) return

    val context = LocalContext.current
    val result = DiagnosticRun.result
    val saved = result?.saved

    AlertDialog(
        onDismissRequest = { if (!DiagnosticRun.running) DiagnosticRun.dismiss() },
        containerColor = NocturneColors.PanelRaisedSolid,
        title = {
            Text(
                text = if (DiagnosticRun.running || result == null) "Диагностика…" else "Диагностика завершена",
                color = NocturneColors.MainText
            )
        },
        text = {
            if (DiagnosticRun.running || result == null) {
                val progress = DiagnosticRun.progress
                val fraction = if (progress.total > 0) progress.done.toFloat() / progress.total else 0f

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = progress.title,
                        color = NocturneColors.MainText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )

                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = NocturneColors.Purple,
                        trackColor = NocturneColors.overlay(0.12f)
                    )

                    Text(
                        text = "Шаг ${minOf(progress.done + 1, progress.total)} из ${progress.total}",
                        color = NocturneColors.SecondaryText,
                        fontSize = 12.sp
                    )

                    Text(
                        text = "Проверка только читает данные и не меняет очередь и настройки. Не закрывайте приложение.",
                        color = NocturneColors.SecondaryText,
                        fontSize = 12.sp
                    )
                }
            } else {
                val verdictColor = when {
                    result.failCount > 0 -> Color(0xFFFF7A7A)
                    result.warnCount > 0 -> Color(0xFFFFD166)
                    else -> Color(0xFF7CE08A)
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = result.verdict,
                        color = verdictColor,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    Text(
                        text = "OK: ${result.okCount} · внимание: ${result.warnCount} · ошибки: ${result.failCount}",
                        color = NocturneColors.MainText,
                        fontSize = 13.sp
                    )

                    result.note?.let {
                        Text(text = it, color = NocturneColors.SecondaryText, fontSize = 12.sp)
                    }

                    Text(
                        text = "Отчёт сохранён: ${result.displayPath}",
                        color = NocturneColors.MainText,
                        fontSize = 12.sp
                    )

                    Text(
                        text = "Приложите файл к описанию проблемы или отправьте его кнопкой «Поделиться».",
                        color = NocturneColors.SecondaryText,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            if (DiagnosticRun.running) {
                TextButton(onClick = { DiagnosticRun.cancel() }) {
                    Text("Отмена", color = NocturneColors.Purple)
                }
            } else {
                TextButton(onClick = { DiagnosticRun.dismiss() }) {
                    Text("Закрыть", color = NocturneColors.Purple)
                }
            }
        },
        dismissButton = {
            if (!DiagnosticRun.running && saved != null) {
                TextButton(onClick = { DiagnosticStorage.share(context, saved) }) {
                    Text("Поделиться", color = NocturneColors.Purple)
                }
            }
        }
    )
}
