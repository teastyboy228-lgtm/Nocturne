package com.shadow.nocturne

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlin.random.Random

// Оттенки для разных миксов: подмешиваются к акцентному цвету темы, поэтому заглушки всегда «в стиле» приложения.
private val CoverHues = listOf(
    Color(0xFF7C5CFF), Color(0xFF00B8D9), Color(0xFFFF5C8A), Color(0xFFFFB020),
    Color(0xFF2ECC71), Color(0xFFFF6B3D), Color(0xFF4F8CFF), Color(0xFFC04DFF)
)

/**
 * Фирменная заглушка обложки: градиент акцентного цвета темы с мягким свечением и полосками
 * эквалайзера. Внешний вид задаётся числом [seed], поэтому у каждого микса свой, но один и тот же
 * при каждом показе. Рисуется на Canvas без изображений: ничего не декодируется.
 */
@Composable
internal fun BrandedCover(seed: Int, modifier: Modifier = Modifier) {
    val accent = Purple
    val base = NocturneColors.PurpleSurface
    val hue = CoverHues[Math.floorMod(seed, CoverHues.size)]
    val tint = lerp(accent, hue, 0.55f)

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(tint.copy(alpha = 0.85f), lerp(tint, base, 0.7f), base),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
            )

            // Свечение в углу.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(w * 0.8f, h * 0.2f),
                    radius = w * 0.55f
                ),
                radius = w * 0.55f,
                center = Offset(w * 0.8f, h * 0.2f)
            )

            // Полоски эквалайзера: высота зависит от seed.
            val random = Random(seed * 7919 + 13)
            val bars = 7
            val gap = w * 0.035f
            val barWidth = (w * 0.72f - gap * (bars - 1)) / bars
            val left = w * 0.14f
            val bottom = h * 0.86f

            for (bar in 0 until bars) {
                val barHeight = h * (0.18f + random.nextFloat() * 0.42f)

                drawRoundRect(
                    color = Color.White.copy(alpha = 0.30f),
                    topLeft = Offset(left + bar * (barWidth + gap), bottom - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f)
                )
            }
        }
    }
}
