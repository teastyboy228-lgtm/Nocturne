package com.shadow.nocturne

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
    "Редактор тегов: поиск пробелов, массовая правка и запись в файлы",
    "Тексты: ручной поиск в окне приложения, для ремиксов и каверов показываются слова оригинала",
    "Виджет с обложкой и новой раскладкой",
    "Жанры: мелкие группы объединяются, проверка идёт быстрее",
    "Плеер плавно открывается и закрывается жестом «назад»",
    "Единые размеры шрифтов и скругления, исправлена полоса у края фона"
)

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
