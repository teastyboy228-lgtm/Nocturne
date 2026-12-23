package com.shadow.nocturne

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.MiniProgress
import com.shadow.nocturne.ui.theme.MiniStyle
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.OpacityElement
import com.shadow.nocturne.ui.theme.UiExtras
import com.shadow.nocturne.ui.theme.accentBackground
import com.shadow.nocturne.ui.theme.accentBrush
import com.shadow.nocturne.ui.theme.cardShape

/**
 * Мини-плеер. Вид (с обложкой или тонкий), полоса прогресса и жесты задаются в
 * Персонализация → Плеер. Жесты: свайп влево/вправо — следующий/предыдущий трек, свайп вверх —
 * открыть плеер, двойное касание — пауза или воспроизведение.
 */
@Composable
internal fun ColumnScope.MiniPlayer(vm: NocturneViewModel) {

    with<NocturneViewModel, Unit>(vm) {
        // Нижняя панель плеера.
        if (queueTrackIds.isNotEmpty()) {
            val style = UiExtras.miniStyle
            val progress = UiExtras.miniProgress
            val gestures = UiExtras.miniGestures

            fun openPlayer() {
                if (currentTrack != null) {
                    nowPlayingSection = "Песня"
                    showingNowPlaying = true
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .clip(cardShape(14))
                    .background(NocturneColors.panelRaised(OpacityElement.MiniPlayer))
            ) {
                if (progress != MiniProgress.Off) {
                    MiniProgressBar(progress.heightDp)
                } else {
                    Spacer(Modifier.height(6.dp))
                }

                // Информация о текущем треке и управление.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiTag(UiTags.MiniPlayer)
                        .then(
                            if (gestures) {
                                Modifier
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onTap = { openPlayer() },
                                            onDoubleTap = {
                                                if (currentTrack != null) {
                                                    Haptics.click()
                                                    togglePlayback()
                                                }
                                            }
                                        )
                                    }
                                    .pointerInput(Unit) {
                                        var total = Offset.Zero
                                        val horizontalLimit = 56.dp.toPx()
                                        val verticalLimit = 36.dp.toPx()

                                        detectDragGestures(
                                            onDragStart = { total = Offset.Zero },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                total += amount
                                            },
                                            onDragEnd = {
                                                val horizontal = kotlin.math.abs(total.x) > kotlin.math.abs(total.y)

                                                when {
                                                    horizontal && total.x <= -horizontalLimit && audioTracks.isNotEmpty() -> { Haptics.click(); playNextTrack() }
                                                    horizontal && total.x >= horizontalLimit && audioTracks.isNotEmpty() -> { Haptics.click(); playPreviousTrack() }
                                                    !horizontal && total.y <= -verticalLimit -> openPlayer()
                                                }
                                            }
                                        )
                                    }
                            } else {
                                Modifier.clickable(enabled = currentTrack != null) { openPlayer() }
                            }
                        )
                        .padding(
                            start = 12.dp,
                            end = 8.dp,
                            top = if (style == MiniStyle.Thin) 2.dp else 0.dp,
                            bottom = if (style == MiniStyle.Thin) 4.dp else 8.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (style == MiniStyle.Cover) {
                        AlbumCover(
                            track = currentTrack,
                            modifier = Modifier.size(40.dp)
                        )

                        Spacer(Modifier.width(10.dp))

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center
                        ) {
                            // При включённых жестах прокрутка текста отключена: горизонтальный свайп — это смена трека.
                            Text(
                                text = currentTrack?.title ?: "Трек не выбран",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (gestures) Modifier else Modifier.horizontalScroll(rememberScrollState())),
                                color = MainText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = if (gestures) TextOverflow.Ellipsis else TextOverflow.Clip
                            )

                            Spacer(Modifier.height(2.dp))

                            // Только исполнитель: альбом виден в полном плеере.
                            Text(
                                text = currentTrack?.artist?.takeIf { it.isNotBlank() }
                                    ?: "Неизвестный исполнитель",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (gestures) Modifier else Modifier.horizontalScroll(rememberScrollState())),
                                color = SecondaryText,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = if (gestures) TextOverflow.Ellipsis else TextOverflow.Clip
                            )
                        }

                        MiniButton(Icons.Default.SkipPrevious, "Предыдущий трек", 34, 22, audioTracks.isNotEmpty()) { playPreviousTrack() }
                    } else {
                        // Тонкий вид: одна строка «название · исполнитель» без обложки и без кнопки «назад».
                        val title = currentTrack?.title ?: "Трек не выбран"
                        val artist = currentTrack?.artist?.takeIf { it.isNotBlank() }

                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = MainText, fontWeight = FontWeight.SemiBold)) { append(title) }

                                if (artist != null) {
                                    withStyle(SpanStyle(color = SecondaryText)) { append("  ·  $artist") }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(Modifier.width(6.dp))
                    }

                    // Кнопка Play / Pause.
                    IconButton(
                        onClick = { togglePlayback() },
                        enabled = currentTrack != null,
                        modifier = Modifier
                            .size(if (style == MiniStyle.Thin) 34.dp else 40.dp)
                            .then(
                                if (currentTrack != null) {
                                    Modifier.accentBackground(CircleShape)
                                } else {
                                    Modifier.background(NocturneColors.panelHigh(OpacityElement.MiniPlayer), CircleShape)
                                }
                            )
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Пауза" else "Воспроизвести",
                            tint = if (currentTrack != null) Background else SecondaryText,
                            modifier = Modifier.size(if (style == MiniStyle.Thin) 20.dp else 24.dp)
                        )
                    }

                    MiniButton(Icons.Default.SkipNext, "Следующий трек", 34, 22, audioTracks.isNotEmpty()) { playNextTrack() }
                }
            }
        }
    }
}

@Composable
private fun MiniButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    sizeDp: Int,
    iconDp: Int,
    enabled: Boolean,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(sizeDp.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) MainText else SecondaryText,
            modifier = Modifier.size(iconDp.dp)
        )
    }
}

/** Полоса прогресса вдоль верхнего края мини-плеера: касание и перетаскивание перематывают трек. */
@Composable
private fun NocturneViewModel.MiniProgressBar(heightDp: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .padding(horizontal = 12.dp)
            .pointerInput(trackDuration) {
                detectDragGestures(
                    onDragStart = { offset ->
                        if (trackDuration > 0L && size.width > 0) {
                            isSeeking = true
                            currentPosition = (offset.x / size.width * trackDuration).toLong().coerceIn(0L, trackDuration)
                        }
                    },
                    onDrag = { change, _ ->
                        if (trackDuration > 0L && size.width > 0) {
                            currentPosition = (change.position.x / size.width * trackDuration).toLong().coerceIn(0L, trackDuration)
                        }
                    },
                    onDragEnd = {
                        if (trackDuration > 0L) {
                            nocturnePlayer.seekTo(currentPosition)
                        }
                        isSeeking = false
                    },
                    onDragCancel = { isSeeking = false }
                )
            }
            .pointerInput(trackDuration) {
                detectTapGestures { offset ->
                    if (trackDuration > 0L && size.width > 0) {
                        currentPosition = (offset.x / size.width * trackDuration).toLong().coerceIn(0L, trackDuration)

                        nocturnePlayer.seekTo(currentPosition)
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .background(NocturneColors.overlay(0.10f), androidx.compose.foundation.shape.RoundedCornerShape(50))
        )

        val miniProgressBrush = accentBrush()

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .drawBehind {
                    // Позиция читается здесь, в фазе отрисовки: обновление раз в секунду
                    // перерисовывает только эту полоску, а не весь интерфейс.
                    val fraction = if (trackDuration > 0L) {
                        (currentPosition.toFloat() / trackDuration).coerceIn(0f, 1f)
                    } else {
                        0f
                    }

                    drawRoundRect(
                        brush = miniProgressBrush,
                        size = Size(size.width * fraction, size.height),
                        cornerRadius = CornerRadius(size.height / 2f)
                    )
                }
        )
    }
}
