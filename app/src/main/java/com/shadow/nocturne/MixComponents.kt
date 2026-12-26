package com.shadow.nocturne

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.cardShape

/** Недельные миксы горизонтальным списком, как плейлисты: фирменная обложка, название, число треков. */
@Composable
internal fun WeeklyMixRow(
    mixes: List<WeeklyMix>,
    tracksOf: (WeeklyMix) -> List<AudioTrack>,
    onOpen: (WeeklyMix) -> Unit
) {
    val visible = mixes.filter { it.trackIds.isNotEmpty() }

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(horizontal = 0.dp)
    ) {
        itemsIndexed(items = visible, key = { _, mix -> mix.id }) { position, mix ->
            WeeklyMixCard(
                mix = mix,
                number = position + 1,
                tracks = remember(mix, tracksOf) { tracksOf(mix) },
                modifier = Modifier.width(148.dp),
                onClick = { onOpen(mix) }
            )
        }
    }
}

@Composable
private fun WeeklyMixCard(
    mix: WeeklyMix,
    number: Int,
    tracks: List<AudioTrack>,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(cardShape(18))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(cardShape(18))
        ) {
            PlaylistArtwork(imageUri = null, modifier = Modifier.fillMaxSize(), placeholderSeed = number, tracks = tracks)
            // Затемнение, чтобы белые подписи читались поверх светлых обложек.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.75f)))
                )
            )

            Text(
                text = "MIX ${number.toString().padStart(2, '0')}",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
            )

            Text(
                text = mix.title.removePrefix("Микс ").ifBlank { mix.title },
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
            )
        }

        Spacer(Modifier.height(8.dp))

        // Отступы убирают подпись из зоны скругления карточки, иначе угол срезает цифру.
        Column(modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp)) {
            Text(
                text = mix.title,
                color = MainText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatRussianTrackCount(mix.trackIds.size),
                color = SecondaryText,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
