package com.shadow.nocturne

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
            val file = DocumentsContract.createDocument(
                context.contentResolver, directory, "application/json", BackupManager.fileName(now)
            ) ?: error("Не удалось создать файл")
            context.contentResolver.openOutputStream(file, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                ?: error("Файл недоступен для записи")
        }
    }

    if (result.isSuccess) settings.edit().putLong("last", now).apply()
    else Diagnostics.event("Автокопия: ошибка (${result.exceptionOrNull()?.javaClass?.simpleName})")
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
