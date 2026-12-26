package com.shadow.nocturne

import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.shadow.nocturne.ui.theme.NocturneThemeState

/** Страница «Текст»: синхронный текст (файл .lrc или теги) с подсветкой строки или обычный текст песни. */
@Composable
internal fun LyricsPage(track: AudioTrack?, positionProvider: () -> Long, onSeekTo: (Long) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = NocturneThemeState.lyricsMarginDp.dp)
    ) {
            val context = LocalContext.current
            var onlineVersion by remember { mutableStateOf(0) }
            ManualLyricsHost { onlineVersion++ }
            val found by produceState<TrackLyrics?>(null, track?.id, LyricsFolder.treeUri, onlineVersion) {
                value = if (track == null) null else withContext(Dispatchers.IO) {
                    loadTrackLyrics(context, track)
                }
            }
            val lyrics = found?.plain
            val synced = found?.synced

            // Автозагрузка (если включена в настройках): трек без текста ищется сам, не чаще раза в 30 дней.
            LaunchedEffect(track?.id, onlineVersion) {
                val app = context.applicationContext

                if (track == null || !LyricsSourceSettings.autoFetch(app) || !LyricsSourceSettings.networkAllowed(app)) return@LaunchedEffect

                // Пауза, чтобы быстрое листание треков не запускало запросы.
                delay(1200)

                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        if (!loadTrackLyrics(app, track).isEmpty) false
                        else OnlineLyrics.download(app, track, syncedOnly = false, skipRecentMiss = true)
                    }.getOrDefault(false)
                }

                if (ok) onlineVersion++
            }

            if (synced != null) {
                SyncedLyricsView(
                    track = track,
                    lines = synced,
                    positionProvider = positionProvider,
                    onSeekTo = onSeekTo,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            } else if (lyrics.isNullOrBlank()) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = Purple, modifier = Modifier.size(48.dp))
                        Text(text = "Текст песни", color = MainText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (track == null) "Сначала выбери трек" else "У этого трека нет текста: ни в тегах файла, ни в файле .lrc выбранной папки",
                            color = SecondaryText,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        if (track != null) {
                            OnlineLyricsButton(track, syncedOnly = false) { onlineVersion++ }
                            ManualLyricsButtons(track)
                        }
                    }
                }
            } else {
                // Текст делится на куплеты и рисуется лениво: один большой Text измерялся целиком
                // на главном потоке (в отчёте нагрузки LineBreaker.nComputeLineBreaks до 157 мс).
                val stanzas = remember(lyrics) { splitStanzas(lyrics) }

                BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    val widthPx = with(LocalDensity.current) { maxWidth.toPx() }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        item(key = "header") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("ТЕКСТ ПЕСНИ", color = Purple, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(18.dp))
                                Text(track?.title.orEmpty(), color = MainText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                                Text(track?.artist.orEmpty(), color = SecondaryText, fontSize = 14.sp, textAlign = TextAlign.Center)
                                if (track != null) {
                                    OnlineLyricsButton(track, syncedOnly = true) { onlineVersion++ }
                                    ManualLyricsButtons(track)
                                }
                                Spacer(Modifier.height(24.dp))
                            }
                        }

                        items(count = stanzas.size) { index ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                LyricsStanza(lines = stanzas[index], widthPx = widthPx)
                                Spacer(Modifier.height((NocturneThemeState.lyricsSizeSp * 0.9f).dp))
                            }
                        }

                        item(key = "footer") { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
    }
}
