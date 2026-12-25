package com.shadow.nocturne

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import java.io.File
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import androidx.compose.foundation.shape.CircleShape
import com.shadow.nocturne.ui.theme.NocturneThemeState

internal data class CachedAlbumCover(
    val bitmap: Bitmap?
)

internal object AlbumCoverCache {
    private val cache =
        object : LruCache<String, CachedAlbumCover>(32 * 1024) {
            override fun sizeOf(
                key: String,
                value: CachedAlbumCover
            ): Int {
                return (value.bitmap?.byteCount?.div(1024) ?: 1)
                    .coerceAtLeast(1)
            }
        }

    fun get(key: String): CachedAlbumCover? {
        return cache.get(key)
    }

    fun put(key: String, cover: CachedAlbumCover) {
        cache.put(key, cover)
    }

    /** Забывает обложки трека (после загрузки из интернета прежнее «обложки нет» уже неверно). */
    fun forget(uri: android.net.Uri) {
        cache.remove("$uri#$THUMBNAIL_COVER_SIZE")
        cache.remove("$uri#$LARGE_COVER_SIZE")
    }
}

// Ограничиваем число одновременных извлечений обложек: при быстрой прокрутке
// длинного списка иначе запускались десятки MediaMetadataRetriever сразу.
internal val coverDecodeLimiter = kotlinx.coroutines.sync.Semaphore(3)

// В списках хватает миниатюры, полноразмерная обложка нужна только плееру.
internal const val THUMBNAIL_COVER_SIZE = 192

internal const val LARGE_COVER_SIZE = 768

internal fun decodeAlbumCover(data: ByteArray, maxDimension: Int): Bitmap? {
    // Сначала определяем размеры изображения без загрузки в память.
    val bounds = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }

    BitmapFactory.decodeByteArray(data, 0, data.size, bounds)

    var sampleSize = 1

    while (
        bounds.outWidth / sampleSize > maxDimension ||
        bounds.outHeight / sampleSize > maxDimension
    ) {
        sampleSize *= 2
    }

    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        // Миниатюрам хватает 16 бит на пиксель — вдвое меньше памяти в кэше.
        if (maxDimension <= THUMBNAIL_COVER_SIZE) {
            inPreferredConfig = Bitmap.Config.RGB_565
        }
    }

    return BitmapFactory.decodeByteArray(data, 0, data.size, options)
}

/** [ok] = false — файл прочитать не удалось; такой результат нельзя запоминать как «обложки нет». */
internal class CoverRead(val bitmap: Bitmap?, val ok: Boolean)

/** Единственное место, где обложка достаётся из тегов файла. Вызывать вне главного потока. */
internal fun readEmbeddedCover(context: android.content.Context, uri: android.net.Uri, maxDimension: Int): CoverRead {
    val retriever = MediaMetadataRetriever()

    return try {
        retriever.setDataSource(context, uri)
        // Нет обложки в файле: берём загруженную из интернета (если пользователь её скачивал), без обращения к сети.
        CoverRead(
            retriever.embeddedPicture?.let { decodeAlbumCover(it, maxDimension) } ?: OnlineCovers.read(context, uri, maxDimension),
            true
        )
    } catch (_: Exception) {
        CoverRead(null, false)
    } finally {
        retriever.release()
    }
}

@Composable
internal fun AlbumCover(
    track: AudioTrack?,
    modifier: Modifier = Modifier,
    large: Boolean = false
) {
    val context = LocalContext.current
    val maxDimension = if (large) LARGE_COVER_SIZE else THUMBNAIL_COVER_SIZE

    // Попадание в кэш памяти берём синхронно: строка списка, вернувшаяся в кадр, показывает обложку
    // сразу, без перехода на IO и пустого первого кадра.
    val cachedNow = track?.uri?.let { AlbumCoverCache.get("$it#$maxDimension") }

    val bitmap = androidx.compose.runtime.produceState<Bitmap?>(
        initialValue = cachedNow?.bitmap,
        key1 = track?.uri,
        key2 = large
    ) {
        val hit = track?.uri?.let { AlbumCoverCache.get("$it#$maxDimension") }

        if (hit != null) {
            value = hit.bitmap
            return@produceState
        }

        value = withContext(Dispatchers.IO) {
            val trackUri = track?.uri

            if (trackUri == null) {
                null
            } else {
                val cacheKey = "$trackUri#$maxDimension"
                val cached = AlbumCoverCache.get(cacheKey)

                if (cached != null) {
                    cached.bitmap
                } else {
                    // Миниатюры сначала ищутся в дисковом кэше: чтение занимает около миллисекунды,
                    // а извлечение обложки из файла музыки — десятки миллисекунд.
                    val onDisk = if (large) null else CoverDiskCache.read(context, track!!, maxDimension)

                    if (onDisk != null) {
                        AlbumCoverCache.put(cacheKey, CachedAlbumCover(onDisk.bitmap))
                        onDisk.bitmap
                    } else coverDecodeLimiter.withPermit {
                        // Пока ждали очередь, обложку мог загрузить соседний запрос.
                        val loadedMeanwhile = AlbumCoverCache.get(cacheKey)

                        if (loadedMeanwhile != null) {
                            loadedMeanwhile.bitmap
                        } else {
                            val read = Diagnostics.measure("Обложка: декодирование") {
                                readEmbeddedCover(context, trackUri, maxDimension)
                            }

                            // Ошибка чтения не кэшируется: при следующем показе будет новая попытка.
                            if (read.ok) {
                                AlbumCoverCache.put(cacheKey, CachedAlbumCover(read.bitmap))
                                if (!large) CoverDiskCache.write(context, track!!, maxDimension, read.bitmap)
                            }
                            read.bitmap
                        }
                    }
                }
            }
        }
    }

    // Квадратные, мягкие или круглые обложки: Персонализация → Формы.
    val coverShape: androidx.compose.ui.graphics.Shape = com.shadow.nocturne.ui.theme.UiExtras.coverShape(large)

    Box(
        modifier = modifier
            .then(
                if (large) {
                    Modifier.shadow(
                        elevation = 8.dp,
                        shape = coverShape,
                        ambientColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f),
                        spotColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f)
                    )
                } else {
                    Modifier
                }
            )
            .clip(coverShape)
            .background(
                Brush.linearGradient(
                    listOf(NocturneColors.PurpleSurface, NocturneColors.Panel)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        val loaded = bitmap.value

        if (loaded != null) {
            Image(
                bitmap = remember(loaded) { loaded.asImageBitmap() },
                contentDescription = "Обложка альбома",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.MusicNote,
                contentDescription = null,
                tint = Purple.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxSize(if (large) 0.34f else 0.46f)
            )
        }
    }
}

// Обложка пользовательского плейлиста. Изображение декодируется вне UI-потока.
@Composable
internal fun PlaylistArtwork(
    imageUri: String?,
    modifier: Modifier = Modifier,
    placeholderSeed: Int = 0,
    tracks: List<AudioTrack> = emptyList()
) {
    val context = LocalContext.current
    val artwork by produceState<Bitmap?>(initialValue = null, key1 = imageUri) {
        value = if (imageUri.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                try {
                    val uri = Uri.parse(imageUri)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, bounds)
                    }
                    var sampleSize = 1
                    val maxDimension = 512
                    while (
                        bounds.outWidth > 0 && bounds.outHeight > 0 &&
                        (bounds.outWidth / sampleSize > maxDimension ||
                                bounds.outHeight / sampleSize > maxDimension)
                    ) {
                        sampleSize *= 2
                    }
                    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, options)
                    }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    Box(
        modifier = modifier.background(
            androidx.compose.ui.graphics.Brush.linearGradient(
                colors = listOf(NocturneColors.PurpleSurface, NocturneColors.Panel, NocturneColors.PurpleSurface)
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        if (artwork != null) {
            Image(
                bitmap = artwork!!.asImageBitmap(),
                contentDescription = "Обложка плейлиста",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else if (imageUri.isNullOrBlank() && tracks.isNotEmpty()) {
            CoverMosaic(tracks)
        } else {
            BrandedCover(seed = placeholderSeed, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Четыре обложки из разных альбомов; если альбомов меньше четырёх, одна обложка первого трека. */
@Composable
private fun CoverMosaic(tracks: List<AudioTrack>) {
    val picks = remember(tracks) {
        val distinct = tracks.asSequence().distinctBy { it.album }.take(4).toList()
        if (distinct.size < 4) tracks.take(1) else distinct
    }

    Column(Modifier.fillMaxSize()) {
        picks.chunked(2).forEach { pair ->
            Row(Modifier.weight(1f).fillMaxWidth()) {
                pair.forEach { AlbumCover(track = it, modifier = Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

/**
 * Дисковый кэш миниатюр обложек (папка cache/covers). Ключ включает id и длительность трека:
 * при замене файла длительность обычно меняется, и кэш обновляется. Система может очистить
 * кэш в любой момент — тогда обложки просто извлекаются заново.
 */
internal object CoverDiskCache {
    private const val DIRECTORY = "covers"
    private const val MAX_BYTES = 64L * 1024 * 1024
    private const val TRIM_TO_BYTES = 48L * 1024 * 1024
    private const val TRIM_EVERY_WRITES = 200

    private var writesSinceTrim = 0

    class Entry(val bitmap: Bitmap?)

    private fun directory(context: Context): File {
        return File(context.cacheDir, DIRECTORY).apply { mkdirs() }
    }

    private fun file(context: Context, track: AudioTrack, size: Int, extension: String): File {
        return File(directory(context), "${track.id}_${track.duration}_$size.$extension")
    }

    /** null — в кэше ничего нет; Entry с пустой картинкой — у трека нет обложки. */
    fun read(context: Context, track: AudioTrack, size: Int): Entry? {
        return try {
            val cover = file(context, track, size, "webp")

            if (cover.exists()) {
                val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                val bitmap = BitmapFactory.decodeFile(cover.path, options)

                if (bitmap != null) {
                    Entry(bitmap)
                } else {
                    cover.delete()
                    null
                }
            } else if (file(context, track, size, "none").exists()) {
                Entry(null)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Убирает записи «обложки нет» трека: после загрузки из интернета они неверны. */
    fun forget(context: Context, track: AudioTrack) {
        runCatching {
            val prefix = "${track.id}_${track.duration}_"

            directory(context).listFiles()?.filter { it.name.startsWith(prefix) && it.extension == "none" }?.forEach { it.delete() }
        }
    }

    fun write(context: Context, track: AudioTrack, size: Int, bitmap: Bitmap?) {
        try {
            if (bitmap != null) {
                file(context, track, size, "webp").outputStream().use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 80, stream)
                }
            } else {
                file(context, track, size, "none").createNewFile()
            }

            if (++writesSinceTrim >= TRIM_EVERY_WRITES) {
                writesSinceTrim = 0
                trim(context)
            }
        } catch (_: Exception) {
            // Кэш — ускорение, а не данные: при ошибке записи обложка просто не сохранится.
        }
    }

    private fun trim(context: Context) {
        val files = directory(context).listFiles() ?: return
        var total = files.sumOf { it.length() }

        if (total <= MAX_BYTES) return

        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= TRIM_TO_BYTES) break

            total -= file.length()
            file.delete()
        }
    }
}
