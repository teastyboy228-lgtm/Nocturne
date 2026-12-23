package com.shadow.nocturne

import kotlin.math.max

/**
 * Чистая математика кадрирования фонового изображения (без Android, тесты `BackgroundMathTest`).
 * Изображение рисуется с режимом «заполнить» (Crop), затем масштабируется на [zoom] и сдвигается.
 * Сдвиг хранится нормированным (−1..1) относительно максимально допустимого, поэтому на любом
 * экране изображение по-прежнему закрывает его целиком.
 */
internal object BackgroundMath {
    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 3f
    const val MAX_BLUR = 25f
    const val MAX_DIM = 0.9f

    /** Размер изображения после «заполнить» (Crop) в контейнере: (ширина, высота) в пикселях. */
    fun filledSize(imageW: Int, imageH: Int, containerW: Float, containerH: Float): Pair<Float, Float> {
        if (imageW <= 0 || imageH <= 0 || containerW <= 0f || containerH <= 0f) return containerW to containerH

        val scale = max(containerW / imageW, containerH / imageH)

        return imageW * scale to imageH * scale
    }

    /**
     * Наибольший допустимый сдвиг в пикселях по осям (X, Y): изображение с масштабом [zoom]
     * не должно оставлять пустых краёв.
     */
    fun maxPanPx(imageW: Int, imageH: Int, containerW: Float, containerH: Float, zoom: Float): Pair<Float, Float> {
        val (w, h) = filledSize(imageW, imageH, containerW, containerH)
        val z = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)

        return max(0f, (w * z - containerW) / 2f) to max(0f, (h * z - containerH) / 2f)
    }

    /** Сдвиг в пикселях по нормированному значению. */
    fun translationPx(normalized: Float, maxPan: Float): Float = normalized.coerceIn(-1f, 1f) * maxPan

    /** Новое нормированное значение сдвига после перетаскивания на [deltaPx] пикселей. */
    fun dragged(normalized: Float, deltaPx: Float, maxPan: Float): Float {
        if (maxPan < 1f) return 0f

        return (normalized + deltaPx / maxPan).coerceIn(-1f, 1f)
    }

    /**
     * Нормированный сдвиг при смене масштаба: точка, на которую смотрел пользователь, остаётся
     * на месте (сдвиг в пикселях сохраняется, насколько позволяет новый предел).
     */
    fun rescaled(normalized: Float, oldMaxPan: Float, newMaxPan: Float): Float {
        if (newMaxPan < 1f) return 0f

        return (normalized * oldMaxPan / newMaxPan).coerceIn(-1f, 1f)
    }
}
