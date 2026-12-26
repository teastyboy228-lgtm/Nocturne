package com.shadow.nocturne

import com.shadow.nocturne.ui.theme.ActionsPlacement
import com.shadow.nocturne.ui.theme.PlayerLayout
import com.shadow.nocturne.ui.theme.TitleAlign
import com.shadow.nocturne.ui.theme.TitlePosition
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Страница «Песня»: обложка, название и быстрые переключатели. */
@Composable
internal fun SongPage(
    track: AudioTrack?,
    isFavorite: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onShuffleQueue: () -> Unit,
    onRepeatModeChange: (Int) -> Unit,
    onFavorite: () -> Unit
) {
    val centered = PlayerLayout.titleAlign == TitleAlign.Center
    val actionsInTitle = PlayerLayout.actionsPlacement == ActionsPlacement.InTitle && PlayerLayout.anyAction

    // Название, исполнитель и (если выбрано) кнопки действий рядом: блок один, его положение — над обложкой или под ней.
    val titleBlock: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
            ) {
                AnimatedContent(
                    targetState = track?.title ?: "Трек не выбран",
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "TrackTitleTransition"
                ) { title ->
                    Text(
                        text = title,
                        color = MainText,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = if (centered) TextAlign.Center else TextAlign.Start
                    )
                }

                if (PlayerLayout.showArtist) {
                    Spacer(Modifier.height(7.dp))

                    AnimatedContent(
                        targetState = track?.artist ?: "Выбери музыку в библиотеке",
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "TrackArtistTransition"
                    ) { artist ->
                        Text(
                            text = artist,
                            color = SecondaryText,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = if (centered) TextAlign.Center else TextAlign.Start
                        )
                    }
                }
            }

            if (actionsInTitle) {
                PlayerActionButtons(
                    track = track,
                    isFavorite = isFavorite,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    onShuffleQueue = onShuffleQueue,
                    onRepeatModeChange = onRepeatModeChange,
                    onFavorite = onFavorite
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
    ) {
        Spacer(Modifier.height(if (PlayerLayout.titlePosition == TitlePosition.Above) 8.dp else 28.dp))

        if (PlayerLayout.titlePosition == TitlePosition.Above) {
            titleBlock()
            Spacer(Modifier.height(16.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = track,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "AlbumCoverTransition",
                modifier = Modifier
                    .fillMaxWidth(PlayerLayout.coverSize.fraction)
                    .aspectRatio(1f)
            ) { displayedTrack ->
                AlbumCover(
                    track = displayedTrack,
                    modifier = Modifier.fillMaxSize(),
                    large = true
                )
            }
        }

        if (PlayerLayout.titlePosition == TitlePosition.Below) {
            Spacer(Modifier.height(28.dp))
            titleBlock()
        }
    }
}

/** Кнопки «перемешать очередь», «повтор» и «в избранное»; показываются те, что включены в настройках плеера. */
@Composable
internal fun PlayerActionButtons(
    track: AudioTrack?,
    isFavorite: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onShuffleQueue: () -> Unit,
    onRepeatModeChange: (Int) -> Unit,
    onFavorite: () -> Unit
) {
    if (PlayerLayout.showShuffle) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(enabled = track != null, onClick = onShuffleQueue),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Shuffle,
                contentDescription = "Перемешать очередь",
                tint = if (shuffleEnabled) Purple else SecondaryText,
                modifier = Modifier.size(21.dp)
            )
        }
    }

    if (PlayerLayout.showRepeat) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(enabled = track != null) {
                    onRepeatModeChange(
                        when (repeatMode) {
                            2 -> 3 // Выкл. -> повтор очереди
                            3 -> 1 // Повтор очереди -> повтор одного трека
                            1 -> 2 // Повтор одного трека -> выкл.
                            else -> 3
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (repeatMode == 1) Icons.Default.RepeatOne else Icons.Default.Repeat,
                contentDescription = when (repeatMode) {
                    0 -> "Повтор: остановка после текущего трека"
                    1 -> "Повтор: текущий трек"
                    2 -> "Повтор: очередь до конца"
                    else -> "Повтор: вся очередь"
                },
                tint = if (repeatMode == 1 || repeatMode == 3) Purple else SecondaryText,
                modifier = Modifier.size(21.dp)
            )
        }
    }

    if (PlayerLayout.showFavorite) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(enabled = track != null, onClick = onFavorite),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = if (isFavorite) "Убрать из избранного" else "Добавить в избранное",
                tint = if (isFavorite) Purple else SecondaryText,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}
