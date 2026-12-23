package com.shadow.nocturne.ui.theme

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor

/** Акцентный градиент (кнопки, прогресс, баннеры). При выключенных градиентах — сплошной цвет. */
fun accentBrush(): Brush {
    return if (NocturneThemeState.gradients) {
        Brush.linearGradient(listOf(NocturneColors.Purple, NocturneColors.Accent2))
    } else {
        SolidColor(NocturneColors.Purple)
    }
}

/** Мягкая акцентная заливка для выбранных элементов и иконок-плиток. */
fun softAccentBrush(): Brush {
    return if (NocturneThemeState.gradients) {
        Brush.horizontalGradient(
            listOf(
                NocturneColors.Purple.copy(alpha = 0.26f),
                NocturneColors.Accent2.copy(alpha = 0.10f)
            )
        )
    } else {
        SolidColor(NocturneColors.PurpleSoft)
    }
}

/** Фон приложения: мягкое свечение сверху вниз. */
fun backgroundBrush(): Brush {
    // Своё фоновое изображение рисуется отдельным слоем под интерфейсом: заливка не нужна.
    return if (com.shadow.nocturne.AppBackground.active) {
        SolidColor(androidx.compose.ui.graphics.Color.Transparent)
    } else if (NocturneThemeState.gradients) {
        Brush.verticalGradient(
            listOf(
                NocturneColors.Background,
                androidx.compose.ui.graphics.lerp(
                    NocturneColors.Background,
                    NocturneColors.BackgroundGlow,
                    NocturneThemeState.gradientStrength
                ),
                NocturneColors.Background
            )
        )
    } else {
        SolidColor(NocturneColors.Background)
    }
}

fun Modifier.accentBackground(shape: Shape = RectangleShape): Modifier {
    return this.background(accentBrush(), shape)
}
