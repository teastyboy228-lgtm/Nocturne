package com.shadow.nocturne

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Копия в выбранную папку. Проверка срока идёт при запуске приложения. */
private fun prefs(c: Context) = c.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)

internal suspend fun NocturneViewModel.runAutoBackup(context: Context) {
    val settings = prefs(context)
    val folder = settings.getString("folder", null) ?: return
    val days = settings.getInt("days", 7)
    val now = System.currentTimeMillis()
    if (days == 0 || now - settings.getLong("last", 0L) < days * 86_400_000L) return

    val library = knownTracks()
    val playlists = userPlaylists
    val favorites = favoriteTrackIds
    val hidden = hiddenTrackIds

    val result = withContext(Dispatchers.IO) {
        runCatching {
            val tree = Uri.parse(folder)
            val directory = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val text = BackupManager.build(
                context = context,
                library = library,
                playlists = playlists,
                favorites = favorites,
                hidden = hidden,
                counts = statsStore.loadCounts(),
                nowMs = now
            )
            replaceBackupFile(context.contentResolver, tree, directory, text.toByteArray(Charsets.UTF_8))
        }
    }

    if (result.isSuccess) settings.edit().putLong("last", now).apply()
    else Diagnostics.event("Автокопия: ошибка (${result.exceptionOrNull()?.javaClass?.simpleName})")
}

private const val TEMP_NAME = "nocturne-backup-new.json"

/**
 * Заменяет копию в папке. Сначала новая копия целиком пишется во временный файл и только потом удаляется
 * старая: при сбое записи прежняя копия остаётся. Файлы со старыми именами (с датой) не трогаются.
 */
private fun replaceBackupFile(resolver: ContentResolver, tree: Uri, directory: Uri, bytes: ByteArray) {
    fun write(name: String): Uri {
        val file = DocumentsContract.createDocument(resolver, directory, "application/json", name)
            ?: error("Не удалось создать файл")
        try {
            resolver.openOutputStream(file, "wt")?.use { it.write(bytes) } ?: error("Файл недоступен для записи")
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, file) }
            throw e
        }
        return file
    }

    // Остаток прерванной замены убирается только после того, как записана новая копия.
    val leftovers = findInFolder(resolver, tree, TEMP_NAME)
    val fresh = write(TEMP_NAME)
    leftovers.forEach { runCatching { DocumentsContract.deleteDocument(resolver, it) } }

    findInFolder(resolver, tree, BackupManager.FILE_NAME).forEach { DocumentsContract.deleteDocument(resolver, it) }

    val renamed = runCatching { DocumentsContract.renameDocument(resolver, fresh, BackupManager.FILE_NAME) }.getOrNull()
    if (renamed == null) {
        // Хранилище не умеет переименовывать: пишем под постоянным именем напрямую.
        write(BackupManager.FILE_NAME)
        runCatching { DocumentsContract.deleteDocument(resolver, fresh) }
    }
}

private fun findInFolder(resolver: ContentResolver, tree: Uri, name: String): List<Uri> {
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    val columns = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME
    )
    val cursor = resolver.query(children, columns, null, null, null) ?: error("Папка недоступна")
    return cursor.use {
        buildList {
            while (it.moveToNext()) {
                if (it.getString(1) == name) add(DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0)))
            }
        }
    }
}

@Composable
internal fun AutoBackupSettings() {
    val context = LocalContext.current
    var folder by remember { mutableStateOf(prefs(context).getString("folder", null)) }
    var days by remember { mutableIntStateOf(prefs(context).getInt("days", 7)) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            folder = uri.toString()
            prefs(context).edit().putString("folder", folder).remove("last").apply()
        }
    }
    val last = prefs(context).getLong("last", 0L)

    DataActionRow(
        title = "Папка для автокопий",
        subtitle = folder?.let { Uri.decode(it).substringAfterLast(':') } ?: "Не выбрана",
        onClick = { picker.launch(null) }
    )
    TextButton(onClick = {
        days = when (days) { 7 -> 1; 1 -> 0; else -> 7 }
        prefs(context).edit().putInt("days", days).apply()
    }) {
        Text("Автокопия: " + when (days) { 0 -> "выключена"; 1 -> "раз в день"; else -> "раз в неделю" })
    }
    if (last > 0L) Text("Последняя: " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(last)),
        color = com.shadow.nocturne.ui.theme.NocturneColors.SecondaryText)
}
