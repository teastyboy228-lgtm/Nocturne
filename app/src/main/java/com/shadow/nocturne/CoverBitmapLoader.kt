@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Загрузчик обложек для уведомления и экрана блокировки. В `artworkUri` трека лежит адрес самого
 * аудиофайла, а обложка достаётся из его тегов (так же, как в интерфейсе приложения), поэтому
 * отдельных файлов и разрешений не нужно. Декодирование идёт в фоне, последние обложки кэшируются.
 */
internal class CoverBitmapLoader(private val context: Context) : BitmapLoader {
    private val executor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val cache = LruCache<String, Bitmap>(4)

    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        return executor.submit(Callable<Bitmap> {
            decodeAlbumCover(data, NOTIFICATION_COVER_SIZE)
                ?: throw IllegalStateException("Обложку не удалось декодировать")
        })
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        return executor.submit(Callable<Bitmap> {
            val key = uri.toString()
            val cached = cache.get(key)

            if (cached != null && !cached.isRecycled) {
                cached
            } else {
                val bitmap = readEmbeddedCover(context, uri, NOTIFICATION_COVER_SIZE).bitmap
                    ?: throw IllegalStateException("Обложку не удалось прочитать")

                cache.put(key, bitmap)
                bitmap
            }
        })
    }

    private companion object {
        const val NOTIFICATION_COVER_SIZE = 512
    }
}
