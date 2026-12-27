package com.shadow.nocturne

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.cardShape
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.shadow.nocturne.ui.theme.NocturneColors

internal fun appVersion(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

// Обновляется вместе с versionName в build.gradle.kts.
private val CHANGES = listOf(
    "Новый переключатель: плавные переходы между жанрами",
    "Перемешивание реже ставит рядом треки одного артиста и альбома",
    "Недавние пропуски сильнее влияют на очередь",
    "Настройки стали списком разделов вместо вкладок",
    "«Назад» из редактора тегов возвращает в настройки",
    "Редкие жанры из тегов объединяются с крупными",
    "Метаданные, жанры и обложки собраны в редакторе тегов",
    "Редактор тегов умеет искать альбом и год в интернете",
    "Поиск различает ремиксы разных авторов и каверы",
    "Раздел «Автоматизация»: всё, что работает само, в одном месте",
    "Жанры, тексты и обложки для новых треков можно искать автоматически",
    "Умный переход: тишина и резкий старт треков учитываются при кроссфейде",
    "Встряхивание добавляет 10 минут к таймеру сна, время можно задать вручную",
    "Исправлены растянутые строки в плейлистах"
)

@Composable
internal fun WhatsNewCard(onClick: () -> Unit) {
    val context = LocalContext.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(18))
            .background(NocturneColors.PurpleSurface)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = NocturneColors.Purple)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Что нового", color = NocturneColors.MainText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("Изменения в версии " + appVersion(context), color = NocturneColors.SecondaryText, fontSize = 12.sp)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = NocturneColors.SecondaryText)
    }
}

@Composable
internal fun WhatsNewDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NocturneColors.PanelRaisedSolid,
        title = { Text("Что нового в ${appVersion(context)}", color = NocturneColors.MainText) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                CHANGES.forEach { Text("• $it", color = NocturneColors.SecondaryText) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Понятно", color = NocturneColors.Purple) } }
    )
}

/** Показывается один раз после установки каждой новой версии. */
@Composable
internal fun WhatsNewOnStart() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("nocturne_whats_new", Context.MODE_PRIVATE) }
    val version = remember { appVersion(context) }
    var visible by remember { mutableStateOf(prefs.getString("seen", null) != version) }

    if (visible) {
        WhatsNewDialog {
            prefs.edit().putString("seen", version).apply()
            visible = false
        }
    }
}
