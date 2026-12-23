package com.shadow.nocturne

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors

internal object GenreGroupingSettings {
    private fun prefs(context: Context) = context.getSharedPreferences("nocturne_genre_grouping", Context.MODE_PRIVATE)

    fun level(context: Context): GenreLevel =
        GenreLevel.entries.firstOrNull { it.name == prefs(context).getString("level", null) } ?: GenreLevel.NORMAL

    fun setLevel(context: Context, level: GenreLevel) = prefs(context).edit().putString("level", level.name).apply()
}

/** Степень объединения жанров и выгрузка списка для разбора. Теги файлов и найденные жанры не меняются. */
@Composable
internal fun GenreGroupingControls(vm: NocturneViewModel) {
    val context = LocalContext.current.applicationContext
    var level by remember { mutableStateOf(GenreGroupingSettings.level(context)) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val saved = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")!!.use {
                it.write(GenreGrouping.report(vm.genreEvidence, level).toByteArray())
            }
        }.isSuccess
        Toast.makeText(context, if (saved) "Список сохранён" else "Не удалось сохранить", Toast.LENGTH_SHORT).show()
    }

    Text("Объединение похожих жанров", color = NocturneColors.MainText, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GenreLevel.entries.forEach { item ->
            FilterChip(selected = item == level, onClick = {
                level = item
                GenreGroupingSettings.setLevel(context, item)
                OnlineGenres.reload(vm)
            }, label = { Text(item.label) })
        }
    }
    TextButton(onClick = { export.launch("nocturne-genres.txt") }) {
        Text("Выгрузить список жанров", color = NocturneColors.Purple)
    }
}
