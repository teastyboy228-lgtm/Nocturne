package com.shadow.nocturne.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Главный цвет обложки: оттенок 0..360, насыщенность и яркость 0..1. */
class CoverSwatch(val hue: Float, val saturation: Float, val value: Float)

/**
 * Выбор главного цвета обложки без Android (покрыто тестами `CoverPaletteTest`).
 * Серые, почти чёрные и почти белые пиксели не считаются: у чёрно-белой обложки цвета нет, и тогда
 * остаётся акцент темы. Оттенки делятся на 24 корзины по 15°; побеждает корзина с наибольшим весом
 * (насыщенность × яркость), а оттенок внутри неё усредняется по кругу.
 */
object CoverPalette {
    private const val BINS = 24
    private const val MIN_SATURATION = 0.20f
    private const val MIN_VALUE = 0.25f
    private const val MIN_SHARE = 0.015f
    private const val SOFT_SATURATION = 0.10f
    private const val SOFT_VALUE = 0.12f
    private const val SOFT_AREA = 0.06f
    private const val MIN_CHROMA = 0.04f

    fun pick(pixels: IntArray): CoverSwatch? =
        pick(pixels, MIN_SATURATION, MIN_VALUE, MIN_SHARE, 0f)
            // Второй проход для пастельных и тёмных обложек: цвет должен занимать заметную площадь.
            ?: pick(pixels, SOFT_SATURATION, SOFT_VALUE, 0f, SOFT_AREA)

    private fun pick(pixels: IntArray, minSat: Float, minValue: Float, minShare: Float, minArea: Float): CoverSwatch? {
        if (pixels.isEmpty()) return null

        val weight = DoubleArray(BINS)
        val count = IntArray(BINS)
        val sumSat = DoubleArray(BINS)
        val sumVal = DoubleArray(BINS)
        val sumSin = DoubleArray(BINS)
        val sumCos = DoubleArray(BINS)

        for (argb in pixels) {
            if ((argb ushr 24) < 128) continue

            val r = ((argb shr 16) and 0xFF) / 255f
            val g = ((argb shr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val hi = max(r, max(g, b))
            val delta = hi - min(r, min(g, b))
            val s = if (hi <= 0f) 0f else delta / hi

            // delta отсекает цветной шум сжатия на почти серых и чёрных пикселях.
            if (s < minSat || hi < minValue || delta < MIN_CHROMA) continue

            val h = when (hi) {
                r -> 60f * (((g - b) / delta) % 6f)
                g -> 60f * (((b - r) / delta) + 2f)
                else -> 60f * (((r - g) / delta) + 4f)
            }.let { if (it < 0f) it + 360f else it }

            val bin = (h / (360f / BINS)).toInt().coerceIn(0, BINS - 1)
            val w = (s * (0.3f + hi)).toDouble()
            val rad = h * PI / 180.0

            weight[bin] += w
            count[bin]++
            sumSat[bin] += s * w
            sumVal[bin] += hi * w
            sumSin[bin] += sin(rad) * w
            sumCos[bin] += cos(rad) * w
        }

        // Окно из трёх соседних корзин: оттенок на границе корзин не дробит цвет на части.
        fun around(i: Int) = intArrayOf((i + BINS - 1) % BINS, i, (i + 1) % BINS)

        var best = 0
        var bestScore = -1.0

        for (i in 0 until BINS) {
            val score = around(i).sumOf { weight[it] } + weight[i] * 0.5
            if (score > bestScore) {
                best = i
                bestScore = score
            }
        }

        val window = around(best)
        val w = window.sumOf { weight[it] }

        if (w <= 0.0 || w / pixels.size < minShare) return null
        if (window.sumOf { count[it] }.toFloat() / pixels.size < minArea) return null

        var hue = (atan2(window.sumOf { sumSin[it] }, window.sumOf { sumCos[it] }) * 180.0 / PI).toFloat()

        if (hue < 0f) hue += 360f

        return CoverSwatch(hue, (window.sumOf { sumSat[it] } / w).toFloat(), (window.sumOf { sumVal[it] } / w).toFloat())
    }
}

/**
 * Цвета из обложки играющего трека. Состояние читают `NocturneColors` (акцент) и экран плеера (фон).
 * Заполняется из `CoverColorsDriver`, пока включена хотя бы одна из функций.
 */
object CoverColors {
    /** Цвет, к которому идёт акцент (null — у обложки нет цвета или функция выключена). */
    var targetAccent by mutableStateOf<Color?>(null)

    /** Показываемый акцент: плавно переходит к [targetAccent] при смене трека. */
    var shownAccent by mutableStateOf<Color?>(null)

    var swatch by mutableStateOf<CoverSwatch?>(null)

    var bitmap by mutableStateOf<ImageBitmap?>(null)

    /** Открыт ли экран плеера: при режиме «Только плеер» акцент подменяется лишь на нём. */
    var playerOpen by mutableStateOf(false)

    /** Акцент для интерфейса или null, если подмена сейчас не действует. */
    fun activeAccent(): Color? {
        if (!UiExtras.coverAccent) return null

        val color = shownAccent ?: return null

        return if (UiExtras.coverScope == CoverScope.App || playerOpen) color else null
    }

    /** Второй цвет градиента: тот же оттенок, сдвинутый на 35° (как у «своего» акцента). */
    fun shifted(color: Color): Color {
        val hsv = FloatArray(3)

        android.graphics.Color.colorToHSV(android.graphics.Color.argb(255, (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt()), hsv)

        return Color(android.graphics.Color.HSVToColor(floatArrayOf((hsv[0] + 35f) % 360f, hsv[1], hsv[2])))
    }

    fun accentOf(swatch: CoverSwatch): Color = Color.hsv(
        swatch.hue.coerceIn(0f, 360f),
        swatch.saturation.coerceIn(0.5f, 0.95f),
        swatch.value.coerceIn(0.78f, 1f)
    )

    /** Цвет подложки плеера: тёмный на тёмных темах и очень светлый на светлых. */
    fun tintOf(swatch: CoverSwatch, light: Boolean): Color = if (light) {
        Color.hsv(swatch.hue.coerceIn(0f, 360f), 0.12f, 0.97f)
    } else {
        Color.hsv(swatch.hue.coerceIn(0f, 360f), (swatch.saturation * 0.8f).coerceIn(0.25f, 0.65f), 0.22f)
    }

    fun clear() {
        targetAccent = null
        shownAccent = null
        swatch = null
        bitmap = null
    }
}
