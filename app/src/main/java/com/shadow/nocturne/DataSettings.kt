package com.shadow.nocturne

import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import com.shadow.nocturne.ui.theme.cardShape

/** Все известные треки, включая скрытые: по ним строятся отпечатки для резервной копии. */
internal fun NocturneViewModel.knownTracks(): List<AudioTrack> = lastRawTracks ?: audioTracks

// ---- Действия ----

/** Записывает резервную копию в выбранный файл. */
internal fun NocturneViewModel.exportBackupTo(context: Context, uri: Uri) {
    val library = knownTracks()
    val playlists = userPlaylists
    val favorites = favoriteTrackIds
    val hidden = hiddenTrackIds

    coroutineScope.launch {
        val written = withContext(Dispatchers.IO) {
            runCatching {
                val text = BackupManager.build(
                    context = context,
                    library = library,
                    playlists = playlists,
                    favorites = favorites,
                    hidden = hidden,
                    counts = statsStore.loadCounts(),
                    nowMs = System.currentTimeMillis()
                )

                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    ?: error("Файл недоступен для записи")
            }
        }

        val message = if (written.isSuccess) "Резервная копия сохранена" else "Не удалось сохранить копию"

        if (written.isFailure) Diagnostics.event("Резервная копия: ошибка записи (${written.exceptionOrNull()?.javaClass?.simpleName})")

        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}

/** Читает выбранный файл копии и, если он подходит, предлагает восстановить (подтверждение — в настройках). */
internal fun NocturneViewModel.readBackupFrom(context: Context, uri: Uri) {
    coroutineScope.launch {
        val data = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    // Копия — текст в несколько мегабайт самое большее; больший файл не наш.
                    val bytes = input.readBytes()

                    if (bytes.size > 32 * 1024 * 1024) null else BackupManager.parse(String(bytes, Charsets.UTF_8))
                }
            }.getOrNull()
        }

        if (data == null) {
            Toast.makeText(context, "Это не резервная копия Nocturne или файл повреждён", Toast.LENGTH_LONG).show()
        } else {
            pendingBackup = data
        }
    }
}

/** Восстанавливает данные из [data] и перезапускает приложение: все хранилища читаются заново. */
internal fun NocturneViewModel.restoreBackup(context: Context, data: BackupData) {
    val library = knownTracks()

    pendingBackup = null

    if (library.isEmpty()) {
        Toast.makeText(context, "Библиотека ещё не загружена: подожди и повтори", Toast.LENGTH_LONG).show()
        return
    }

    coroutineScope.launch {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                data.events?.let { ListenStats.import(context, it) }
                BackupManager.restore(context, data, library, favoritesRepository, statsStore)
            }
        }

        val restored = result.getOrNull()

        if (restored == null) {
            Diagnostics.event("Резервная копия: ошибка восстановления (${result.exceptionOrNull()?.javaClass?.simpleName})")
            Toast.makeText(context, "Не удалось восстановить копию", Toast.LENGTH_LONG).show()
            return@launch
        }

        val skipped = if (restored.unmatchedTracks > 0) ", не найдено треков: ${restored.unmatchedTracks}" else ""

        Toast.makeText(context, "Копия восстановлена$skipped. Перезапуск…", Toast.LENGTH_LONG).show()
        delay(1_200L)

        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)

        if (launch != null) context.startActivity(launch)

        // Процесс завершается, чтобы настройки и очередь были прочитаны из восстановленных файлов.
        android.os.Process.killProcess(android.os.Process.myPid())
    }
}

/** Запоминает папку с .lrc и сразу обходит её в фоне. */
internal fun NocturneViewModel.setLyricsFolder(context: Context, uri: Uri?) {
    LyricsFolder.set(context, uri)

    if (uri != null) {
        coroutineScope.launch(Dispatchers.IO) {
            LyricsFolder.rescan(context)
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Найдено файлов .lrc: ${LyricsFolder.indexedCount}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

// ---- Интерфейс ----

@Composable
internal fun DataCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(18))
            .background(NocturneColors.PanelRaised)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
internal fun DataActionRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(12))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = NocturneColors.MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = NocturneColors.SecondaryText, fontSize = 11.sp)
        }

        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = NocturneColors.SecondaryText)
    }
}

/** Папка с файлами .lrc для синхронных текстов. */
@Composable
internal fun LyricsFolderSettings(vm: NocturneViewModel) {
    val tree = LyricsFolder.treeUri
    val folderName = tree?.let { runCatching { android.provider.DocumentsContract.getTreeDocumentId(it).substringAfterLast(':') }.getOrNull() }

    DataCard {
        DataActionRow(
            title = if (tree == null) "Папка с текстами .lrc" else "Папка: ${folderName.orEmpty().ifBlank { "выбрана" }}",
            subtitle = if (tree == null) {
                "Выбери папку, и тексты в файлах .lrc будут подсвечиваться строка за строкой"
            } else {
                "Найдено файлов: ${LyricsFolder.indexedCount}. Нажми, чтобы выбрать другую"
            },
            onClick = { vm.uiActions.pickLyricsFolder() }
        )

        if (tree != null) {
            DataActionRow(
                title = "Обновить список файлов",
                subtitle = "После добавления новых .lrc в папку",
                onClick = {
                    vm.coroutineScope.launch(Dispatchers.IO) {
                        LyricsFolder.rescan(vm.context)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(vm.context, "Найдено файлов .lrc: ${LyricsFolder.indexedCount}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
            DataActionRow(
                title = "Не использовать папку",
                subtitle = "Останутся тексты из тегов файлов",
                onClick = { vm.setLyricsFolder(vm.context, null) }
            )
        }

        Text(
            text = "Синхронный текст берётся из .lrc с тем же именем, что у аудиофайла, а также из тегов (USLT с метками времени, SYLT).",
            color = NocturneColors.SecondaryText,
            fontSize = 11.sp
        )
    }
}

/** Экспорт и импорт резервной копии; диалог подтверждения восстановления. */
@Composable
internal fun BackupSettings(vm: NocturneViewModel) {
    DataCard {
        DataActionRow(
            title = "Сохранить резервную копию",
            subtitle = "Плейлисты, избранное, скрытые треки, счётчики прослушиваний и настройки — одним файлом",
            onClick = { vm.uiActions.exportBackup() }
        )
        DataActionRow(
            title = "Восстановить из копии",
            subtitle = "Текущие плейлисты, избранное и настройки будут заменены",
            onClick = { vm.uiActions.importBackup() }
        )
        AutoBackupSettings()
        Text(
            text = "Треки находятся по названию, исполнителю, длительности и размеру, поэтому копию можно перенести на другой телефон. Обложки плейлистов, фон и папка .lrc не переносятся.",
            color = NocturneColors.SecondaryText,
            fontSize = 11.sp
        )
    }

    val pending = vm.pendingBackup

    if (pending != null) {
        val date = if (pending.createdAt > 0L) DateFormat.getDateTimeInstance().format(Date(pending.createdAt)) else "неизвестна"

        AlertDialog(
            onDismissRequest = { vm.pendingBackup = null },
            containerColor = NocturneColors.PanelRaisedSolid,
            title = { Text("Восстановить копию?", color = NocturneColors.MainText) },
            text = {
                Text(
                    text = "Копия от $date: плейлистов ${pending.playlists.size}, избранных ${pending.favorites.size}, " +
                        "счётчиков ${pending.counts.size}, настроек ${pending.prefsCount}.\n\n" +
                        "Текущие плейлисты, избранное, счётчики и настройки будут заменены. После восстановления приложение перезапустится.",
                    color = NocturneColors.SecondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.restoreBackup(vm.context, pending) }) {
                    Text("Восстановить", color = NocturneColors.Purple)
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.pendingBackup = null }) {
                    Text("Отмена", color = NocturneColors.SecondaryText)
                }
            }
        )
    }
}
