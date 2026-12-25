package com.shadow.nocturne

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.shadow.nocturne.ui.theme.ActionsPlacement
import com.shadow.nocturne.ui.theme.ButtonsLayout
import com.shadow.nocturne.ui.theme.PlayerLayout
import com.shadow.nocturne.ui.theme.ProgressStyle
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.accentBackground

/** Прогресс и основные кнопки управления для страниц «Песня» и «Текст». */
@Composable
internal fun PlayerTransport(
    track: AudioTrack?,
    positionProvider: () -> Long,
    trackDuration: Long,
    isPlaying: Boolean,
    onSeekChange: (Long) -> Unit,
    onSeekFinished: (Long) -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    actions: @Composable () -> Unit = {}
) {

    // Позиция читается здесь: каждые 300 мс перекомпонуется только этот блок.
    val currentPosition = positionProvider()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        Spacer(Modifier.height(16.dp))

            // Прогресс воспроизведения.
            var seekPosition by remember(trackDuration) {
                mutableStateOf(currentPosition)
            }

            val progress = if (trackDuration > 0L) {
                (currentPosition.toFloat() / trackDuration.toFloat())
                    .coerceIn(0f, 1f)
            } else {
                0f
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .pointerInput(trackDuration) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                if (trackDuration > 0L && size.width > 0) {
                                    Haptics.tick()

                                    val position = (
                                            offset.x / size.width * trackDuration
                                            ).toLong().coerceIn(0L, trackDuration)

                                    seekPosition = position
                                    onSeekChange(position)
                                }
                            },
                            onDrag = { change, _ ->
                                if (trackDuration > 0L && size.width > 0) {
                                    val position = (
                                            change.position.x / size.width * trackDuration
                                            ).toLong().coerceIn(0L, trackDuration)

                                    seekPosition = position
                                    onSeekChange(position)
                                }
                            },
                            onDragEnd = {
                                Haptics.tick()
                                onSeekFinished(seekPosition)
                            },
                            onDragCancel = {
                                onSeekFinished(seekPosition)
                            }
                        )
                    }
                    .pointerInput(trackDuration) {
                        detectTapGestures { offset ->
                            if (trackDuration > 0L && size.width > 0) {
                                val position = (
                                        offset.x / size.width * trackDuration
                                        ).toLong().coerceIn(0L, trackDuration)

                                seekPosition = position
                                onSeekChange(position)
                                onSeekFinished(position)
                            }
                        }
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                PlayerProgressVisual(
                    style = PlayerLayout.progressStyle,
                    progress = progress,
                    showThumb = track != null && trackDuration > 0L,
                    playing = isPlaying
                )
            }

            Spacer(Modifier.height(4.dp))

            // Текущее время и длительность трека.
            if (PlayerLayout.showTimes) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDuration(currentPosition),
                        color = Purple,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Text(
                        text = formatDuration(trackDuration),
                        color = SecondaryText,
                        fontSize = 12.sp
                    )
                }
            }

            // Кнопки действий под полосой (если выбрано в настройках плеера).
            if (PlayerLayout.actionsPlacement == ActionsPlacement.UnderProgress && PlayerLayout.anyAction) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    actions()
                }
            }

            // Управление воспроизведением
            // Анимация нажатия кнопок.
            val previousInteraction = remember { MutableInteractionSource() }
            val previousPressed by previousInteraction.collectIsPressedAsState()
            val previousScale by animateFloatAsState(
                targetValue = if (previousPressed) 0.90f else 1f,
                animationSpec = spring(),
                label = "PreviousButtonScale"
            )

            val playInteraction = remember { MutableInteractionSource() }
            val playPressed by playInteraction.collectIsPressedAsState()
            val playScale by animateFloatAsState(
                targetValue = if (playPressed) 0.92f else 1f,
                animationSpec = spring(),
                label = "PlayButtonScale"
            )

            val nextInteraction = remember { MutableInteractionSource() }
            val nextPressed by nextInteraction.collectIsPressedAsState()
            val nextScale by animateFloatAsState(
                targetValue = if (nextPressed) 0.90f else 1f,
                animationSpec = spring(),
                label = "NextButtonScale"
            )

            // Управление воспроизведением.
            val sideSize = PlayerLayout.buttonSize.sideDp.dp
            val mainSize = PlayerLayout.buttonSize.mainDp.dp

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (PlayerLayout.buttonsLayout == ButtonsLayout.Compact) {
                    Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally)
                } else {
                    Arrangement.SpaceEvenly
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Предыдущий трек.
                Box(
                    modifier = Modifier
                        .size(sideSize)
                        .graphicsLayer {
                            scaleX = previousScale
                            scaleY = previousScale
                        }
                        .background(
                            SecondaryText.copy(alpha = 0.12f),
                            CircleShape
                        )
                        .clickable(
                            interactionSource = previousInteraction,
                            enabled = track != null,
                            onClick = onPrevious
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = "Предыдущий трек",
                        tint = if (track != null) MainText else SecondaryText,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Главная кнопка Play/Pause.
                Box(
                    modifier = Modifier
                        .size(mainSize)
                        .graphicsLayer {
                            scaleX = playScale
                            scaleY = playScale
                        }
                        .accentBackground(CircleShape)
                        .clickable(
                            interactionSource = playInteraction,
                            enabled = track != null,
                            onClick = onPlayPause
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = isPlaying,
                        transitionSpec = {
                            fadeIn() togetherWith fadeOut()
                        },
                        label = "PlayPauseTransition"
                    ) { playing ->
                        Icon(
                            imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (playing) "Пауза" else "Воспроизвести",
                            tint = Background,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Следующий трек.
                Box(
                    modifier = Modifier
                        .size(sideSize)
                        .graphicsLayer {
                            scaleX = nextScale
                            scaleY = nextScale
                        }
                        .background(
                            SecondaryText.copy(alpha = 0.12f),
                            CircleShape
                        )
                        .clickable(
                            interactionSource = nextInteraction,
                            enabled = track != null,
                            onClick = onNext
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Следующий трек",
                        tint = if (track != null) MainText else SecondaryText,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

        Spacer(Modifier.height(8.dp))
    }
}

/** Полоса прогресса выбранного вида; касания и перетаскивание обрабатывает внешний контейнер высотой 24 dp. */
@Composable
private fun PlayerProgressVisual(style: ProgressStyle, progress: Float, showThumb: Boolean, playing: Boolean) {
    when (style) {
        ProgressStyle.Wave -> WaveProgress(progress = progress, showThumb = showThumb, playing = playing)

        else -> {
            val trackHeight = when (style) {
                ProgressStyle.Thin -> 2.dp
                ProgressStyle.Thick -> 10.dp
                else -> 4.dp
            }
            val thumbSize = when (style) {
                ProgressStyle.Thin -> 0.dp
                ProgressStyle.Thick -> 20.dp
                else -> 12.dp
            }

            // Фоновая дорожка.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .background(NocturneColors.overlay(0.10f), RoundedCornerShape(50))
            )

            // Заполненная часть.
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(trackHeight)
                    .accentBackground(RoundedCornerShape(50))
            )

            // Круглый ползунок.
            if (showThumb && thumbSize > 0.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(24.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        modifier = Modifier
                            .size(thumbSize)
                            .background(Purple, CircleShape)
                    )
                }
            }
        }
    }
}

/** Волнистая полоса: сыгранная часть — бегущая волна, остальное — прямая линия. Волна движется, только пока играет музыка. */
@Composable
private fun WaveProgress(progress: Float, showThumb: Boolean, playing: Boolean) {
    if (playing) {
        val transition = rememberInfiniteTransition(label = "WaveShift")
        val shift: State<Float> = transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
            label = "WavePhase"
        )

        WaveCanvas(progress = progress, showThumb = showThumb, phase = { shift.value })
    } else {
        WaveCanvas(progress = progress, showThumb = showThumb, phase = { 0f })
    }
}

@Composable
private fun WaveCanvas(progress: Float, showThumb: Boolean, phase: () -> Float) {
    val accent = Purple
    val rest = NocturneColors.overlay(0.14f)

    Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
        val width = size.width
        val centerY = size.height / 2f
        val stroke = 3.dp.toPx()
        val amplitude = 4.dp.toPx()
        val wavelength = 20.dp.toPx()
        val currentPhase = phase()
        val x = width * progress.coerceIn(0f, 1f)

        fun waveY(px: Float): Float {
            // Волна плавно нарастает от начала полосы, чтобы линия не «прыгала» у левого края.
            val ramp = (px / (wavelength * 0.75f)).coerceIn(0f, 1f)

            return centerY + amplitude * ramp * sin((px / wavelength) * 2f * PI.toFloat() - currentPhase)
        }

        drawLine(rest, Offset(x, centerY), Offset(width, centerY), strokeWidth = stroke, cap = StrokeCap.Round)

        if (x > 0f) {
            val path = Path()

            path.moveTo(0f, waveY(0f))

            var px = 2f

            while (px < x) {
                path.lineTo(px, waveY(px))
                px += 2f
            }

            path.lineTo(x, waveY(x))
            drawPath(path, accent, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        if (showThumb) drawCircle(accent, radius = 6.dp.toPx(), center = Offset(x, waveY(x)))
    }
}
