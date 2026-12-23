package com.shadow.nocturne

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Личный ключ внешнего сервиса: показать, изменить, удалить, проверить. [word] — «Токен» или «Ключ».
 * [check] выполняется не в главном потоке и возвращает сообщение об успехе.
 */
@Composable
internal fun ApiKeyCard(
    service: String,
    word: String,
    fieldLabel: String,
    about: String,
    read: () -> String,
    write: (String) -> Unit,
    check: (String) -> String
) {
    val scope = rememberCoroutineScope()
    var value by remember { mutableStateOf(read()) }
    var editing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val lower = word.lowercase()

    DataCard {
        Text(
            text = if (value.isEmpty()) "$word не задан: $service не используется" else "$word задан: ${Discogs.mask(value)}",
            color = NocturneColors.MainText,
            fontSize = 14.sp
        )
        Text(text = about, color = NocturneColors.SecondaryText, fontSize = 11.sp)
        result?.let { Text(it, color = NocturneColors.SecondaryText, fontSize = 12.sp) }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { editing = true }) {
                Text(if (value.isEmpty()) "Указать $lower" else "Изменить $lower", color = NocturneColors.Purple)
            }

            if (value.isNotEmpty()) {
                TextButton(onClick = {
                    scope.launch {
                        result = "Проверка…"
                        result = withContext(Dispatchers.IO) {
                            runCatching { check(value) }.getOrElse {
                                if (it is LastFmKeyRejected || (it is HttpError && it.code == 401)) "$word отклонён"
                                else "Не удалось проверить: ${it.message ?: it.javaClass.simpleName}"
                            }
                        }
                    }
                }) { Text("Проверить", color = NocturneColors.Purple) }
            }
        }
    }

    if (editing) {
        var draft by remember { mutableStateOf("") }
        fun save(text: String) {
            write(text)
            value = read()
            result = null
            editing = false
        }

        AlertDialog(
            onDismissRequest = { editing = false },
            containerColor = NocturneColors.PanelRaisedSolid,
            title = { Text("$word $service", color = NocturneColors.MainText) },
            text = {
                OutlinedTextField(value = draft, onValueChange = { draft = it }, singleLine = true, label = { Text(fieldLabel) })
            },
            confirmButton = {
                TextButton(onClick = { save(draft) }) { Text("Сохранить", color = NocturneColors.Purple) }
            },
            dismissButton = {
                Row {
                    if (value.isNotEmpty()) {
                        TextButton(onClick = { save("") }) { Text("Удалить", color = NocturneColors.SecondaryText) }
                    }

                    TextButton(onClick = { editing = false }) { Text("Отмена", color = NocturneColors.SecondaryText) }
                }
            }
        )
    }
}

@Composable
internal fun LastFmSettings() {
    LastFm.attach(LocalContext.current)

    ApiKeyCard(
        service = "Last.fm",
        word = "Ключ",
        fieldLabel = "API key",
        about = "Теги жанров от слушателей Last.fm. Ключ бесплатный (last.fm/api/account/create), для " +
            "некоммерческого использования. Название и исполнитель отправляются на ws.audioscrobbler.com.",
        read = LastFm::key,
        write = LastFm::setKey,
        check = { LastFm.verify(it); "Ключ работает" }
    )
}
