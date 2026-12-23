package com.shadow.nocturne

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.shadow.nocturne.ui.theme.CoverColors
import com.shadow.nocturne.ui.theme.CoverPalette
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.PlayerBackground
import com.shadow.nocturne.ui.theme.UiExtras
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Обложка играющего трека для цветов и фона плеера. Берётся из общего кэша обложек (тот же ключ, что
 * у большой обложки на странице «Песня»), поэтому файл читается один раз. Вызывать вне главного потока.
 */
internal suspend fun loadCoverBitmap(context: Context, track: AudioTrack): Bitmap? {
    val key = "${track.uri}#$LARGE_COVER_SIZE"

    AlbumCoverCache.get(key)?.let { return it.bitmap }

    return coverDecodeLimiter.withPermit {
        AlbumCoverCache.get(key)?.let { return@withPermit it.bitmap }

        val read = readEmbeddedCover(context, track.uri, LARGE_COVER_SIZE)
        if (read.ok) AlbumCoverCache.put(key, CachedAlbumCover(read.bitmap))
        read.bitmap
    }
}

/** Главный цвет битмапа: уменьшаем до 48×48 и отдаём в чистую логику выбора. */
internal fun swatchOf(bitmap: Bitmap) = run {
    val small = Bitmap.createScaledBitmap(bitmap, 64, 64, true)
    val pixels = IntArray(64 * 64)

    small.getPixels(pixels, 0, 64, 0, 0, 64, 64)

    if (small !== bitmap) small.recycle()

    CoverPalette.pick(pixels)
}

/**
 * Следит за играющим треком и держит в [CoverColors] его обложку и главный цвет. Ничего не делает,
 * пока выключены и «Цвета из обложки», и фон плеера из обложки. Живёт в `NocturneApp`.
 */
@Composable
internal fun CoverColorsDriver(vm: NocturneViewModel) {
    val context = LocalContext.current
    val track = vm.currentTrack
    val wanted = UiExtras.coverFeaturesOn

    // Экран плеера открыт или нет: при режиме «Только плеер» акцент подменяется лишь на нём.
    androidx.compose.runtime.SideEffect { CoverColors.playerOpen = vm.showingNowPlaying }

    LaunchedEffect(track?.id, wanted) {
        if (!wanted || track == null) {
            CoverColors.clear()
            return@LaunchedEffect
        }

        var bitmap = withContext(Dispatchers.IO) { loadCoverBitmap(context, track) }
        if (bitmap == null) {
            // Файл мог быть временно занят; «нет обложки» уже в кэше и повторно не читается.
            kotlinx.coroutines.delay(1500)
            bitmap = withContext(Dispatchers.IO) { loadCoverBitmap(context, track) }
        }
        val swatch = bitmap?.let { withContext(Dispatchers.Default) { runCatching { swatchOf(it) }.getOrNull() } }

        CoverColors.bitmap = bitmap?.asImageBitmap()
        CoverColors.swatch = swatch
        CoverColors.targetAccent = swatch?.let { CoverColors.accentOf(it) }
    }

    val target = CoverColors.targetAccent

    // Смена цвета плавная, когда открыт плеер; на остальных экранах — мгновенная, чтобы не перерисовывать списки.
    LaunchedEffect(target) {
        val to = target
        val from = CoverColors.shownAccent

        if (to == null || from == null || !vm.showingNowPlaying) {
            CoverColors.shownAccent = to
            return@LaunchedEffect
        }

        val progress = Animatable(0f)

        progress.animateTo(1f, tween(450)) {
            CoverColors.shownAccent = lerp(from, to, value)
        }
    }
}

/**
 * Фон экрана плеера по выбору в персонализации: цвет темы (ничего не рисуется), подкраска цветом
 * обложки или размытая обложка. Затемнение цветом фона темы держит текст читаемым на любой картинке.
 */
@Composable
internal fun PlayerBackdrop(modifier: Modifier = Modifier) {
    val mode = UiExtras.playerBackground

    if (mode == PlayerBackground.Theme) return

    val light = NocturneThemeState.theme.palette.isLight

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        when (mode) {
            PlayerBackground.Tint -> {
                val swatch = CoverColors.swatch
                val tint = if (swatch != null) CoverColors.tintOf(swatch, light) else NocturneColors.Background

                Crossfade(targetState = tint, animationSpec = tween(500), label = "playerTint") { color ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    listOf(color, lerp(color, NocturneColors.Background, 0.7f), NocturneColors.Background)
                                )
                            )
                    )
                }
            }

            else -> {
                val bitmap = CoverColors.bitmap

                Crossfade(targetState = bitmap, animationSpec = tween(500), label = "playerBlur") { image ->
                    if (image != null) {
                        Image(
                            bitmap = image,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(UiExtras.coverBlur.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(NocturneColors.Background.copy(alpha = UiExtras.coverDim))
                )
            }
        }
    }
}
