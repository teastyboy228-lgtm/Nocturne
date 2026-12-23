package com.shadow.nocturne

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/**
 * Собственное фоновое изображение приложения. Файл (JPEG, длинная сторона до 2400 px) лежит в
 * `filesDir/background.jpg`, настройки кадрирования, размытия и затемнения — в `nocturne_background`.
 * Само изображение не меняется: размытие, затемнение, масштаб и сдвиг применяются при рисовании
 * (см. `BackgroundImageLayer`), поэтому настраивать можно сколько угодно без потери качества.
 */
internal object AppBackground {
    private const val PREFS = "nocturne_background"
    private const val FILE_NAME = "background.jpg"
    private const val MAX_SIDE = 2400
    const val MAX_SATURATION = 1.6f

    /** Размытие в dp на реальном экране (0 — без размытия). */
    var blur by mutableFloatStateOf(0f)
        private set

    /** Затемнение: доля цвета фона темы поверх изображения (0..0,9). */
    var dim by mutableFloatStateOf(0.35f)
        private set

    /** Насыщенность изображения: 0 — чёрно-белое, 1 — как есть, до [MAX_SATURATION]. */
    var saturation by mutableFloatStateOf(1f)
        private set

    /** Затемнять чёрным, а не цветом темы (на светлых темах цвет темы высветляет, а не затемняет). */
    var dimBlack by mutableStateOf(false)
        private set

    var zoom by mutableFloatStateOf(1f)
        private set

    // Нормированный сдвиг (−1..1), см. BackgroundMath.
    var panX by mutableFloatStateOf(0f)
        private set

    var panY by mutableFloatStateOf(0f)
        private set

    // Растёт при каждой новой картинке: по нему перезагружается растр.
    var version by mutableIntStateOf(0)
        private set

    var hasImage by mutableStateOf(false)
        private set

    var bitmap by mutableStateOf<ImageBitmap?>(null)
        private set

    /** Фон включён и картинка уже загружена. До загрузки показывается обычный фон темы. */
    val active: Boolean get() = hasImage && bitmap != null

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null

    private val saveRunnable = Runnable { saveNow() }

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE_NAME)

    fun load(context: Context) {
        appContext = context.applicationContext

        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        blur = prefs.getFloat("blur", 0f).coerceIn(0f, BackgroundMath.MAX_BLUR)
        dim = prefs.getFloat("dim", 0.35f).coerceIn(0f, BackgroundMath.MAX_DIM)
        saturation = prefs.getFloat("saturation", 1f).coerceIn(0f, MAX_SATURATION)
        dimBlack = prefs.getBoolean("dim_black", false)
        zoom = prefs.getFloat("zoom", 1f).coerceIn(BackgroundMath.MIN_ZOOM, BackgroundMath.MAX_ZOOM)
        panX = prefs.getFloat("pan_x", 0f).coerceIn(-1f, 1f)
        panY = prefs.getFloat("pan_y", 0f).coerceIn(-1f, 1f)
        hasImage = file(context).exists()
    }

    /** Загружает растр с диска; вызывается из композиции при смене [version]. */
    suspend fun loadBitmap(context: Context) {
        if (!hasImage) {
            bitmap = null
            return
        }

        val decoded = withContext(Dispatchers.IO) {
            try {
                BitmapFactoryDecode(file(context))
            } catch (_: Exception) {
                null
            }
        }

        bitmap = decoded?.asImageBitmap()
    }

    @Suppress("FunctionName")
    private fun BitmapFactoryDecode(file: File): Bitmap? =
        if (file.exists()) android.graphics.BitmapFactory.decodeFile(file.absolutePath) else null

    /**
     * Копирует выбранное изображение в приложение: уменьшает до [MAX_SIDE] и учитывает поворот из EXIF.
     * Возвращает false, если файл не удалось прочитать.
     */
    suspend fun importImage(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val longest = max(info.size.width, info.size.height).coerceAtLeast(1)
                val scale = if (longest > MAX_SIDE) MAX_SIDE.toFloat() / longest else 1f

                decoder.setTargetSize(
                    (info.size.width * scale).toInt().coerceAtLeast(1),
                    (info.size.height * scale).toInt().coerceAtLeast(1)
                )
                // Программный растр нужен, чтобы его можно было сжать в файл.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }

            val target = file(context)
            val temp = File(target.parentFile, "$FILE_NAME.tmp")

            temp.outputStream().use { decoded.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            decoded.recycle()

            if (target.exists()) target.delete()

            temp.renameTo(target)
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Вызывается после успешного [importImage]: сбрасывает кадр и перечитывает растр. */
    fun onImported(context: Context) {
        zoom = 1f
        panX = 0f
        panY = 0f
        hasImage = true
        version++
        saveNow(context)
    }

    fun remove(context: Context) {
        file(context).delete()
        hasImage = false
        bitmap = null
        version++
        saveNow(context)
    }

    fun updateBlur(value: Float) {
        blur = value.coerceIn(0f, BackgroundMath.MAX_BLUR)
        scheduleSave()
    }

    fun updateDim(value: Float) {
        dim = value.coerceIn(0f, BackgroundMath.MAX_DIM)
        scheduleSave()
    }

    fun updateSaturation(value: Float) {
        saturation = value.coerceIn(0f, MAX_SATURATION)
        scheduleSave()
    }

    fun updateDimBlack(value: Boolean) {
        dimBlack = value
        scheduleSave()
    }

    fun setFrame(zoomValue: Float, x: Float, y: Float) {
        zoom = zoomValue.coerceIn(BackgroundMath.MIN_ZOOM, BackgroundMath.MAX_ZOOM)
        panX = x.coerceIn(-1f, 1f)
        panY = y.coerceIn(-1f, 1f)
        scheduleSave()
    }

    fun resetFrame() = setFrame(1f, 0f, 0f)

    /** Сброс настроек и удаление изображения (кнопка «Сбросить» в персонализации). */
    fun resetAll(context: Context) {
        blur = 0f
        dim = 0.35f
        saturation = 1f
        dimBlack = false
        remove(context)
        resetFrame()
        saveNow(context)
    }

    // Слайдеры и жесты шлют десятки изменений в секунду: запись откладываем.
    private fun scheduleSave() {
        handler.removeCallbacks(saveRunnable)
        handler.postDelayed(saveRunnable, 400L)
    }

    private fun saveNow(context: Context? = appContext) {
        val c = context ?: return

        handler.removeCallbacks(saveRunnable)
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("blur", blur)
            .putFloat("dim", dim)
            .putFloat("saturation", saturation)
            .putBoolean("dim_black", dimBlack)
            .putFloat("zoom", zoom)
            .putFloat("pan_x", panX)
            .putFloat("pan_y", panY)
            .apply()
    }
}
