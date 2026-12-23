package com.shadow.nocturne.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * Токены цвета текущей темы. Читают состояние Compose, поэтому интерфейс
 * перерисовывается сразу после смены темы в настройках.
 */
object NocturneColors {
    private val p: NocturnePalette get() = NocturneThemeState.theme.palette

    // На тёмных темах «чистый чёрный» заменяет фон; свечение при этом приглушается.
    private val blackBackground: Boolean get() = NocturneThemeState.amoled && !p.isLight

    val Background: Color get() = if (blackBackground) Color.Black else tinted(p.background, 0.05f)
    val BackgroundGlow: Color get() = if (blackBackground) lerp(Color.Black, p.backgroundGlow, 0.6f) else tinted(p.backgroundGlow, 0.2f)
    // Панели следуют настройке прозрачности (Персонализация → Фон). Всплывающие слои — диалоги, меню,
    // шторки — берут *Solid: сквозь них не должен просвечивать список под ними.
    // Без указания элемента панели относятся к «Карточкам и плиткам»; у остальных элементов своя прозрачность.
    val Panel: Color get() = panel(OpacityElement.Cards)
    val PanelRaised: Color get() = panelRaised(OpacityElement.Cards)
    val PanelHigh: Color get() = panelHigh(OpacityElement.Cards)

    fun panel(element: OpacityElement): Color = tinted(p.panel, 0.08f).copy(alpha = NocturneThemeState.opacityOf(element))
    fun panelRaised(element: OpacityElement): Color = tinted(p.panelRaised, 0.1f).copy(alpha = NocturneThemeState.opacityOf(element))
    fun panelHigh(element: OpacityElement): Color = tinted(p.panelHigh, 0.12f).copy(alpha = NocturneThemeState.opacityOf(element))

    /** Цвет фона темы с прозрачностью элемента (для панелей, которые сливаются с фоном). */
    fun background(element: OpacityElement): Color = Background.copy(alpha = NocturneThemeState.opacityOf(element))
    val PanelSolid: Color get() = tinted(p.panel, 0.08f)
    val PanelRaisedSolid: Color get() = tinted(p.panelRaised, 0.1f)
    val PanelHighSolid: Color get() = tinted(p.panelHigh, 0.12f)
    // Выбранный в «Маркете» акцент заменяет акцент темы; на светлых темах его затемняем для контраста.
    private fun tuned(color: Color): Color = if (p.isLight) lerp(color, Color.Black, 0.3f) else color

    /** Подмешивает цвет обложки в базовый цвет темы, сохраняя его прозрачность. */
    private fun tinted(base: Color, amount: Float): Color =
        CoverColors.activeAccent()?.let { lerp(base, tuned(it), amount).copy(alpha = base.alpha) } ?: base

    // Цвет обложки играющего трека (Персонализация → Плеер) важнее выбранного акцента, пока подмена действует.
    val Purple: Color get() = CoverColors.activeAccent()?.let { tuned(it) }
        ?: NocturneThemeState.accent?.let { tuned(it.color) } ?: p.accent
    val Accent2: Color get() = CoverColors.activeAccent()?.let { tuned(CoverColors.shifted(it)) }
        ?: NocturneThemeState.accent?.let { tuned(it.color2) } ?: p.accent2
    val PurpleSurface: Color
        get() = if (NocturneThemeState.accent != null || CoverColors.activeAccent() != null) {
            lerp(p.background, Purple, if (p.isLight) 0.12f else 0.16f)
        } else {
            p.accentSurface
        }
    val PurpleSoft: Color get() = Purple.copy(alpha = if (p.isLight) 0.12f else 0.14f)
    val MainText: Color get() = NocturneThemeState.customTextColor ?: tinted(p.mainText, 0.22f)
    val SecondaryText: Color
        get() = NocturneThemeState.customTextColor?.copy(alpha = SECONDARY_TEXT_ALPHA) ?: tinted(p.secondaryText, 0.35f)
    val Outline: Color get() = tinted(p.outline, 0.25f)
    val Danger: Color get() = p.danger

    // Приглушение второстепенного текста при своём цвете текста.
    private const val SECONDARY_TEXT_ALPHA = 0.62f

    /** Отношение контрастности двух цветов по WCAG: 1 (нет контраста) .. 21. */
    fun contrastRatio(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()

        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    /** Полупрозрачная «вуаль» для разделителей и дорожек: светлая на тёмных темах, тёмная на светлой. */
    fun overlay(alpha: Float): Color {
        return (if (p.isLight) Color.Black else Color.White).copy(alpha = alpha)
    }
}
