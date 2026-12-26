package com.shadow.nocturne

import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.OutlinedTextField
import android.content.ClipboardManager
import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors

/** Что сейчас ищут вручную. Живёт вне строки списка: смена трека не закрывает окно поиска. */
private object ManualSearch {
    var browsing by mutableStateOf<AudioTrack?>(null)
    var found by mutableStateOf<Pair<AudioTrack, String>?>(null)
}

/**
 * Ручной поиск во встроенном браузере: скопированный там текст сразу возвращает в плеер. Встроенный нужен потому,
 * что приложение в фоне не может читать буфер обмена. LRC с метками времени распознаётся как синхронный.
 */
@Composable
internal fun ManualLyricsButtons(track: AudioTrack) {
    val context = LocalContext.current

    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { ManualSearch.browsing = track }) {
            Text("Найти вручную", color = NocturneColors.Purple)
        }
        TextButton(onClick = {
            val text = LyricsCleanup.clean(clipboardText(context))

            if (text.isBlank()) Toast.makeText(context, "Буфер пуст", Toast.LENGTH_SHORT).show()
            else ManualSearch.found = track to text
        }) {
            Text("Вставить текст", color = NocturneColors.Purple)
        }
    }
}

/** Окна поиска и предпросмотра; одно на всю страницу «Текст». */
@Composable
internal fun ManualLyricsHost(onSaved: () -> Unit) {
    val context = LocalContext.current

    ManualSearch.browsing?.let { track ->
        LyricsBrowser(
            track = track,
            onCopied = { text ->
                ManualSearch.browsing = null
                ManualSearch.found = track to text
            },
            onClose = { ManualSearch.browsing = null }
        )
    }

    val (track, text) = ManualSearch.found ?: return

    var edited by remember(text) { mutableStateOf(text) }

    AlertDialog(
        onDismissRequest = { ManualSearch.found = null },
        containerColor = NocturneColors.PanelRaisedSolid,
        title = { Text("Сохранить для «${track.title}»?", color = NocturneColors.MainText, maxLines = 2) },
        text = {
            OutlinedTextField(
                value = edited,
                onValueChange = { edited = it.take(20_000) },
                textStyle = TextStyle(fontSize = 14.sp),
                colors = appTextFieldColors(),
                modifier = Modifier.fillMaxWidth().height(320.dp)
            )
        },
        confirmButton = {
            TextButton(enabled = edited.isNotBlank(), onClick = {
                OnlineLyrics.saveManual(context.applicationContext, track, edited.trim())
                ManualSearch.found = null
                onSaved()
            }) { Text("Сохранить", color = NocturneColors.Purple) }
        },
        dismissButton = {
            TextButton(onClick = { ManualSearch.found = null }) { Text("Отмена", color = NocturneColors.SecondaryText) }
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LyricsBrowser(track: AudioTrack, onCopied: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val copied by rememberUpdatedState(onCopied)
    var web by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            val raw = clipboardText(context)

            // Отдельные слова и ссылки копируют по пути: окно закрывает только сам текст.
            if (LyricsCleanup.looksLikeLyrics(raw)) copied(LyricsCleanup.clean(raw))
        }

        clipboard.addPrimaryClipChangedListener(listener)
        onDispose { clipboard.removePrimaryClipChangedListener(listener) }
    }

    Dialog(
        onDismissRequest = { web?.takeIf { it.canGoBack() }?.goBack() ?: onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(Modifier.fillMaxSize().background(NocturneColors.PanelRaisedSolid)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("Закрыть", color = NocturneColors.Purple) }
                Text("Выделите текст и скопируйте", color = NocturneColors.SecondaryText, fontSize = 12.sp)
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        webViewClient = object : WebViewClient() {
                            // Только обычные страницы: ссылки на другие приложения не открываются.
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                                request.url.scheme != "https" && request.url.scheme != "http"
                        }
                        loadUrl(searchUrl(track))
                        web = this
                    }
                },
                onRelease = { it.destroy() }
            )
        }
    }
}

private fun searchUrl(track: AudioTrack): String {
    val artist = if (isUnknownTag(track.artist)) "" else track.artist

    return "https://www.google.com/search?q=" + Uri.encode("$artist ${track.title} текст песни".trim())
}

private fun clipboardText(context: Context): String {
    val clip = context.getSystemService(ClipboardManager::class.java).primaryClip ?: return ""

    if (clip.itemCount == 0) return ""

    return clip.getItemAt(0).coerceToText(context).toString().trim().take(20_000)
}
