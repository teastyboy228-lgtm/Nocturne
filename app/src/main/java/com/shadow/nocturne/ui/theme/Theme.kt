package com.shadow.nocturne.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.remember
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.text.TextStyle

// Радиусы меню, диалогов и кнопок следуют выбранному виду скругления (Персонализация → Формы).
private fun nocturneShapes() = Shapes(
    extraSmall = cardShape(6),
    small = cardShape(10),
    medium = cardShape(14),
    large = cardShape(18),
    extraLarge = cardShape(22)
)

private fun colorSchemeOf(p: NocturnePalette) = if (p.isLight) {
    lightColorScheme(
        primary = NocturneColors.Purple,
        onPrimary = p.background,
        secondary = NocturneColors.Accent2,
        background = NocturneColors.Background,
        onBackground = NocturneColors.MainText,
        surface = p.panel,
        onSurface = NocturneColors.MainText,
        surfaceVariant = p.panelRaised,
        surfaceContainerLow = p.panel,
        surfaceContainer = p.panelRaised,
        surfaceContainerHigh = p.panelRaised,
        surfaceContainerHighest = p.panelHigh,
        onSurfaceVariant = NocturneColors.SecondaryText,
        outline = p.outline,
        error = p.danger
    )
} else {
    darkColorScheme(
        primary = NocturneColors.Purple,
        onPrimary = NocturneColors.Background,
        secondary = NocturneColors.Accent2,
        background = NocturneColors.Background,
        onBackground = NocturneColors.MainText,
        surface = p.panel,
        onSurface = NocturneColors.MainText,
        surfaceVariant = p.panelRaised,
        surfaceContainerLow = p.panel,
        surfaceContainer = p.panelRaised,
        surfaceContainerHigh = p.panelRaised,
        surfaceContainerHighest = p.panelHigh,
        onSurfaceVariant = NocturneColors.SecondaryText,
        outline = p.outline,
        error = p.danger
    )
}

@Composable
fun NocturneTheme(content: @Composable () -> Unit) {
    val palette = NocturneThemeState.theme.palette
    val view = LocalView.current

    // Системная тема телефона нужна режиму «как в системе»: при смене день/ночь тема переключается сама.
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()

    SideEffect { NocturneThemeState.systemIsDark = systemDark }

    // Автотема по времени суток: часы обновляются раз в полминуты, пока расписание включено.
    androidx.compose.runtime.LaunchedEffect(NocturneThemeState.followTime) {
        if (NocturneThemeState.followTime) {
            while (true) {
                NocturneThemeState.tickClock()
                kotlinx.coroutines.delay(30_000L)
            }
        }
    }

    // Цвет системных панелей и контраст их иконок следуют за выбранной темой.
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect

            @Suppress("DEPRECATION")
            window.statusBarColor = NocturneColors.Background.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = NocturneColors.Background.toArgb()

            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = palette.isLight
            controller.isAppearanceLightNavigationBars = palette.isLight
        }
    }

    // Текст крупнее для удобного чтения: масштаб шрифта умножается на выбранный в персонализации.
    val density = LocalDensity.current
    val scaledDensity = remember(density, NocturneThemeState.textScale) {
        Density(density.density, density.fontScale * NocturneThemeState.textScale)
    }

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        MaterialTheme(
            colorScheme = colorSchemeOf(palette).copy(
                primary = NocturneColors.Purple,
                secondary = NocturneColors.Accent2,
                primaryContainer = NocturneColors.PurpleSurface,
                secondaryContainer = NocturneColors.PurpleSurface,
                onBackground = NocturneColors.MainText,
                onSurface = NocturneColors.MainText,
                onSurfaceVariant = NocturneColors.SecondaryText
            ),
            typography = NocturneTypography,
            shapes = remember(UiExtras.cornerStyle) { nocturneShapes() }
        ) {
            // Шрифт из «Маркета»: задаётся один раз для всего текста приложения.
            ProvideTextStyle(TextStyle(fontFamily = fontFamilyOf(NocturneThemeState.fontId))) {
                // Без Surface цвет текста по умолчанию чёрный; задаём цвет темы.
                CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides NocturneColors.MainText
                ) { content() }
            }
        }
    }
}
