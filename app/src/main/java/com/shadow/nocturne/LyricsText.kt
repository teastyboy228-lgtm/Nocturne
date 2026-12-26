package com.shadow.nocturne

import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.LYRICS_ALIGN_FIT
import com.shadow.nocturne.ui.theme.LYRICS_ALIGN_START
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.fontFamilyOf
import com.shadow.nocturne.ui.theme.lyricsFontWeightOf

/** Делит текст на куплеты: пустая строка — граница. Строки обрезаются. */
internal fun splitStanzas(text: String): List<List<String>> {
    val result = ArrayList<List<String>>()
    var current = ArrayList<String>()

    for (raw in text.lines()) {
        val line = raw.trim()

        if (line.isEmpty()) {
            if (current.isNotEmpty()) {
                result.add(current)
                current = ArrayList()
            }
        } else {
            current.add(line)
        }
    }

    if (current.isNotEmpty()) result.add(current)

    return result
}

// Размер, при котором самая длинная строка куплета занимает всю ширину [widthPx] (с запасом 2%).
internal fun fitLyricsSize(widestAtProbe: Int, probeSp: Float, widthPx: Float, minSp: Float, maxSp: Float): Float {
    if (widestAtProbe <= 0 || widthPx <= 0f) return minSp.coerceAtLeast(probeSp.coerceAtMost(maxSp))

    return (probeSp * widthPx * 0.98f / widestAtProbe).coerceIn(minSp, maxSp)
}

/**
 * Куплет текста песни с настройками из «Маркета»: размер, начертание, шрифт, интервал и выравнивание.
 * В режиме «По ширине» размер подбирается так, чтобы самая длинная строка куплета заняла всю ширину.
 * Куплет рисуется одним Text, а список куплетов ленивый: целиком текст не измеряется.
 */
@Composable
internal fun LyricsStanza(lines: List<String>, widthPx: Float, modifier: Modifier = Modifier) {
    val baseSp = NocturneThemeState.lyricsSizeSp.toFloat()
    val weight = lyricsFontWeightOf(NocturneThemeState.lyricsWeight)
    val fontId = if (NocturneThemeState.lyricsFontId == "app") NocturneThemeState.fontId else NocturneThemeState.lyricsFontId
    val family = fontFamilyOf(fontId)
    val align = NocturneThemeState.lyricsAlign
    val measurer = rememberTextMeasurer()

    val sizeSp = if (align == LYRICS_ALIGN_FIT && widthPx > 0f) {
        remember(lines, widthPx, baseSp, weight, family) {
            val probe = TextStyle(fontSize = 20.sp, fontWeight = weight, fontFamily = family)
            val widest = lines.maxOf { line ->
                measurer.measure(line, probe, softWrap = false, maxLines = 1).size.width
            }

            fitLyricsSize(widest, 20f, widthPx, baseSp * 0.85f, baseSp * 1.6f)
        }
    } else {
        baseSp
    }

    Text(
        text = lines.joinToString("\n"),
        color = NocturneColors.MainText,
        fontSize = sizeSp.sp,
        lineHeight = (sizeSp * NocturneThemeState.lyricsSpacing).sp,
        fontWeight = weight,
        fontFamily = family,
        textAlign = if (align == LYRICS_ALIGN_START) TextAlign.Start else TextAlign.Center,
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * Синхронный текст: звучащая строка подсвечена и держится на трети высоты, остальные приглушены.
 * Нажатие на строку перематывает к ней. После ручной прокрутки автослежение ждёт 3 секунды.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SyncedLyricsView(
    track: AudioTrack?,
    lines: List<LrcLine>,
    positionProvider: () -> Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var activeIndex by androidx.compose.runtime.remember(lines) { androidx.compose.runtime.mutableIntStateOf(-1) }
    var userScrolledAt by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(0L) }

    // Личный сдвиг текста трека: плюс — строки появляются раньше.
    val context = androidx.compose.ui.platform.LocalContext.current
    val offsets = remember { context.getSharedPreferences("nocturne_lyric_offsets", android.content.Context.MODE_PRIVATE) }
    val key = track?.id.toString()
    var offset by remember(key) { androidx.compose.runtime.mutableLongStateOf(offsets.getLong(key, 0L)) }
    fun shift(value: Long) {
        offset = value
        offsets.edit().putLong(key, value).apply()
    }

    // Позиция опрашивается 25 раз в секунду; перекомпоновка происходит, только когда меняется строка.
    androidx.compose.runtime.LaunchedEffect(lines, offset) {
        while (true) {
            val index = LrcParser.activeIndex(lines, positionProvider() + offset)

            if (index != activeIndex) activeIndex = index

            kotlinx.coroutines.delay(40L)
        }
    }

    androidx.compose.runtime.LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) userScrolledAt = android.os.SystemClock.elapsedRealtime()
        }
    }

    androidx.compose.runtime.LaunchedEffect(activeIndex) {
        if (activeIndex < 0) return@LaunchedEffect

        val idle = android.os.SystemClock.elapsedRealtime() - userScrolledAt > 3_000L

        // +1: перед строками стоит заголовок.
        if (idle && !listState.isScrollInProgress) {
            val offset = -(listState.layoutInfo.viewportSize.height / 3)

            listState.animateScrollToItem(activeIndex + 1, offset)
        }
    }

    val baseSp = NocturneThemeState.lyricsSizeSp.toFloat()
    val weight = lyricsFontWeightOf(NocturneThemeState.lyricsWeight)
    val fontId = if (NocturneThemeState.lyricsFontId == "app") NocturneThemeState.fontId else NocturneThemeState.lyricsFontId
    val family = fontFamilyOf(fontId)
    val align = if (NocturneThemeState.lyricsAlign == LYRICS_ALIGN_START) TextAlign.Start else TextAlign.Center

    Column(modifier = modifier) {
    androidx.compose.foundation.lazy.LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item(key = "header") {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("ТЕКСТ ПЕСНИ · СИНХРОННО", color = NocturneColors.Purple, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                androidx.compose.foundation.layout.Spacer(Modifier.height(18.dp))
                Text(track?.title.orEmpty(), color = NocturneColors.MainText, fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, textAlign = TextAlign.Center)
                Text(track?.artist.orEmpty(), color = NocturneColors.SecondaryText, fontSize = 14.sp, textAlign = TextAlign.Center)
                androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp))
            }
        }

        items(count = lines.size, key = { it }) { index ->
            val line = lines[index]
            val active = index == activeIndex

            // Музыкальная пауза (пустая строка) показывается нотой, пока она звучит.
            val text = line.text
            if (active && text.isBlank()) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxWidth().combinedClickable(
                        onClick = { onSeekTo((line.timeMs - offset).coerceAtLeast(0L)) },
                        // Долгое нажатие: «эта строка звучит сейчас».
                        onLongClick = { shift(line.timeMs - positionProvider()) }
                    ).padding(vertical = 6.dp),
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = "Пауза в песне", tint = NocturneColors.MainText)
                }
                return@items
            }

            Text(
                text = text,
                color = if (active) NocturneColors.MainText else NocturneColors.SecondaryText.copy(alpha = 0.7f),
                fontSize = (if (active) baseSp * 1.12f else baseSp).sp,
                lineHeight = (baseSp * NocturneThemeState.lyricsSpacing).sp,
                fontWeight = if (active) androidx.compose.ui.text.font.FontWeight.Bold else weight,
                fontFamily = family,
                textAlign = align,
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { onSeekTo((line.timeMs - offset).coerceAtLeast(0L)) },
                        // Долгое нажатие: «эта строка звучит сейчас».
                        onLongClick = { shift(line.timeMs - positionProvider()) }
                    )
                    .padding(vertical = if (text.isEmpty()) 6.dp else (baseSp * 0.3f).dp)
            )
        }

        item(key = "footer") { androidx.compose.foundation.layout.Spacer(Modifier.height(120.dp)) }
    }
    androidx.compose.foundation.layout.Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        @Composable
        fun action(label: String, onClick: () -> Unit) =
            Text(label, color = NocturneColors.Purple, fontSize = 14.sp, modifier = Modifier.clickable(onClick = onClick).padding(12.dp))
        action("−0,25 с") { shift(offset - 250L) }
        action("Сдвиг: " + String.format("%+.2f с", offset / 1000f)) { shift(0L) }
        action("+0,25 с") { shift(offset + 250L) }
    }
    }
}
