package com.shadow.nocturne

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.toArgb
import com.shadow.nocturne.ui.theme.AccentOptions
import com.shadow.nocturne.ui.theme.AppTheme
import com.shadow.nocturne.ui.theme.CornerStyle
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.UiExtras
import com.shadow.nocturne.ui.theme.cardShape
import com.shadow.nocturne.ui.theme.softAccentBrush
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp

private enum class ThemeFilter(val title: String) {
    All("Все"),
    Dark("Тёмные"),
    Light("Светлые")
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ThemesCategory() {
    val context = LocalContext.current
    var filter by remember { mutableStateOf(ThemeFilter.All) }
    val follow = NocturneThemeState.followSystem
    val modeIndex = when {
        NocturneThemeState.followTime -> 2
        follow -> 1
        else -> 0
    }

    CaptionedChoice(
        caption = "Выбор темы",
        options = listOf("Вручную", "Как в системе", "По времени"),
        selectedIndex = modeIndex,
        onSelect = { NocturneThemeState.setAutoMode(context, system = it == 1, time = it == 2) }
    )

    if (NocturneThemeState.followTime) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape(12))
                .background(NocturneColors.PanelRaised)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TimeStepper("Светлая тема с", UiExtras.dayStart) { UiExtras.setDayStart(context, it) }
            TimeStepper("Тёмная тема с", UiExtras.nightStart) { UiExtras.setNightStart(context, it) }

            Text(
                text = "Сейчас ${if (NocturneThemeState.darkNow) "ночь: тёмная" else "день: светлая"} тема по часам телефона.",
                color = NocturneColors.SecondaryText,
                fontSize = 11.sp
            )
        }
    }

    if (follow) {
        Text(
            text = "Нажми на тёмную и на светлую тему: вместе они образуют пару. Сейчас: " +
                "${NocturneThemeState.systemDarkTheme.title} / ${NocturneThemeState.systemLightTheme.title}.",
            color = NocturneColors.SecondaryText,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 2.dp)) {
        ThemeFilter.values().forEach { item ->
            val on = item == filter

            Text(
                text = item.title,
                color = if (on) NocturneColors.Purple else NocturneColors.SecondaryText,
                fontSize = 12.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) softAccentBrush() else androidx.compose.ui.graphics.SolidColor(NocturneColors.overlay(0.06f)))
                    .clickable { filter = item }
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }

    val dark = AppTheme.entries.filter { !it.palette.isLight }
    val light = AppTheme.entries.filter { it.palette.isLight }

    // «Все» — две группы с заголовками, чтобы не терять ориентацию в длинном списке.
    val groups = when (filter) {
        ThemeFilter.All -> listOf("Тёмные · ${dark.size}" to dark, "Светлые · ${light.size}" to light)
        ThemeFilter.Dark -> listOf("" to dark)
        ThemeFilter.Light -> listOf("" to light)
    }

    groups.forEach { (title, themes) ->
        if (title.isNotEmpty()) SectionLabel(title)

        themes.chunked(4).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { theme ->
                    val selected = if (follow) {
                        theme == NocturneThemeState.systemDarkTheme || theme == NocturneThemeState.systemLightTheme
                    } else {
                        NocturneThemeState.theme == theme
                    }

                    ThemeTile(
                        theme = theme,
                        selected = selected,
                        modifier = Modifier.weight(1f),
                        onClick = { Haptics.click(); NocturneThemeState.selectTheme(context, theme) }
                    )
                }

                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Плитка темы для сетки в четыре столбца: миниатюра и название. */
@Composable
private fun ThemeTile(theme: AppTheme, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = cardShape(12)

    Column(
        modifier = modifier
            .clip(shape)
            .background(NocturneColors.PanelRaised)
            .then(if (selected) Modifier.border(2.dp, NocturneColors.Purple, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box {
            ThemePreview(
                palette = theme.palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            )

            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(NocturneColors.Purple),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Check, "Применена", tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(10.dp))
                }
            }
        }

        Text(
            text = theme.title,
            color = NocturneColors.MainText,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

/** Свой цвет акцента: оттенок, насыщенность и яркость с живым предпросмотром. */
@Composable
private fun CustomAccentPicker() {
    val context = LocalContext.current
    val hsv = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(NocturneThemeState.customAccent, it) }
    }
    var hue by remember { mutableStateOf(hsv[0]) }
    var saturation by remember { mutableStateOf(hsv[1].coerceAtLeast(0.2f)) }
    var value by remember { mutableStateOf(hsv[2].coerceAtLeast(0.5f)) }

    fun apply() {
        NocturneThemeState.setCustomAccent(context, android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value)))
    }

    val shape = cardShape(12)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(NocturneColors.PanelRaised)
            .then(if (NocturneThemeState.isCustomAccent) Modifier.border(2.dp, NocturneColors.Purple, shape) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Свой цвет",
                color = NocturneColors.MainText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(androidx.compose.ui.graphics.Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value))))
            )
        }

        LabeledSlider("Оттенок", hue, 0f..359f) { hue = it; apply() }
        LabeledSlider("Насыщенность", saturation, 0.2f..1f) { saturation = it; apply() }
        LabeledSlider("Яркость", value, 0.5f..1f) { value = it; apply() }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun AccentsCategory() {
    val context = LocalContext.current
    val themePalette = NocturneThemeState.theme.palette

    val coverActive = UiExtras.coverAccent
    val currentName = when {
        coverActive -> "из обложки трека"
        NocturneThemeState.isCustomAccent -> "свой цвет"
        else -> NocturneThemeState.accent?.title ?: "как в теме"
    }

    Text(
        text = "Акцент: $currentName",
        color = NocturneColors.MainText,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 4.dp)
    )

    if (coverActive) {
        Text(
            text = "Включены цвета из обложки (Плеер → Обложка и мини-плеер): они важнее выбранного здесь акцента, пока играет трек с цветной обложкой.",
            color = NocturneColors.SecondaryText,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }

    // Первый кружок — «Как в теме»: цвета самой выбранной темы.
    val entries = listOf(Triple("", "Как в теме", themePalette.accent to themePalette.accent2)) +
        AccentOptions.map { Triple(it.id, it.title, it.color to it.color2) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(12))
            .background(NocturneColors.PanelRaised)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        entries.chunked(6).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { (id, _, colors) ->
                    val applied = NocturneThemeState.accentId == id && !NocturneThemeState.isCustomAccent

                    AccentDot(
                        colors = colors,
                        applied = applied,
                        onClick = { Haptics.click(); NocturneThemeState.setAccent(context, id) }
                    )
                }

                repeat(6 - row.size) { Spacer(Modifier.size(40.dp)) }
            }
        }
    }

    CustomAccentPicker()
}

/** Кружок акцента: основной цвет и маленькая точка второго цвета градиента. */
@Composable
private fun AccentDot(
    colors: Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>,
    applied: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(colors.first)
                .then(if (applied) Modifier.border(2.dp, NocturneColors.MainText, CircleShape) else Modifier)
        )

        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .size(10.dp)
                .clip(CircleShape)
                .background(colors.second)
        )

        if (applied) {
            Icon(Icons.Default.Check, "Применён", tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun ShapesCategory() {
    val context = LocalContext.current

    SectionLabel("Скругление карточек и обложек")

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CornerStyle.entries.forEach { style ->
            val selected = UiExtras.cornerStyle == style
            val tileShape = cardShape(12)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(tileShape)
                    .background(NocturneColors.PanelRaised)
                    .then(if (selected) Modifier.border(2.dp, NocturneColors.Purple, tileShape) else Modifier)
                    .clickable { Haptics.click(); UiExtras.setCornerStyle(context, style) }
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Карточка и обложка в том виде, который даст этот вариант.
                    Box(
                        modifier = Modifier
                            .size(width = 34.dp, height = 28.dp)
                            .clip(RoundedCornerShape(UiExtras.radiusFor(style, 14.dp)))
                            .background(NocturneColors.overlay(0.14f))
                    )

                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(
                                when (style) {
                                    CornerStyle.Square -> RoundedCornerShape(0.dp)
                                    CornerStyle.Soft -> RoundedCornerShape(8.dp)
                                    CornerStyle.Round -> CircleShape
                                }
                            )
                            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(NocturneColors.Purple, NocturneColors.Accent2)))
                    )
                }

                Text(
                    text = style.title,
                    color = if (selected) NocturneColors.Purple else NocturneColors.MainText,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }

    Text(
        text = "Меняет карточки, плитки, панели, меню и обложки. Кнопки-таблетки и переключатели остаются овальными.",
        color = NocturneColors.SecondaryText,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

// Готовые цвета текста: пара «основной» (второстепенный получается из него приглушением).
private val TextColorPresets = listOf(
    "Белый" to 0xFFFFFFFF.toInt(),
    "Тёплый" to 0xFFF3E9D8.toInt(),
    "Холодный" to 0xFFDCE8FF.toInt(),
    "Серый" to 0xFFC4C4CC.toInt(),
    "Золотой" to 0xFFFFE2A0.toInt(),
    "Мята" to 0xFFD2F5E6.toInt(),
    "Чёрный" to 0xFF111111.toInt()
)

/** Цвет текста: «как в теме», готовые варианты и свой (оттенок, насыщенность, яркость) с проверкой контраста. */
@Composable
internal fun TextColorSection() {
    val context = LocalContext.current
    val current = NocturneThemeState.customTextColor
    val start = current ?: NocturneColors.MainText
    val hsv = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(start.toArgb(), it) }
    }
    var hue by remember { mutableStateOf(hsv[0]) }
    var saturation by remember { mutableStateOf(hsv[1]) }
    var value by remember { mutableStateOf(hsv[2].coerceAtLeast(0.1f)) }
    var custom by remember { mutableStateOf(false) }

    fun applyCustom() {
        NocturneThemeState.setTextColor(context, android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value)))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // «Как в теме»: кружок с буквами цвета темы.
        val themeApplied = current == null

        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(NocturneColors.PanelRaised)
                .border(if (themeApplied) 2.dp else 1.dp, if (themeApplied) NocturneColors.Purple else NocturneColors.Outline, CircleShape)
                .clickable { NocturneThemeState.setTextColor(context, null) },
            contentAlignment = Alignment.Center
        ) {
            Text("Aa", color = NocturneThemeState.theme.palette.mainText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }

        TextColorPresets.forEach { (_, argb) ->
            val applied = NocturneThemeState.textColorArgb == argb

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(androidx.compose.ui.graphics.Color(argb))
                    .border(if (applied) 3.dp else 1.dp, if (applied) NocturneColors.Purple else NocturneColors.Outline, CircleShape)
                    .clickable {
                        NocturneThemeState.setTextColor(context, argb)
                        android.graphics.Color.colorToHSV(argb, hsv)
                        hue = hsv[0]; saturation = hsv[1]; value = hsv[2].coerceAtLeast(0.1f)
                    }
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(12))
            .background(NocturneColors.PanelRaised)
            .clickable { custom = !custom }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Свой цвет текста", color = NocturneColors.MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                text = if (current == null) "Сейчас: цвет выбранной темы" else "Включён свой цвет",
                color = NocturneColors.SecondaryText,
                fontSize = 11.sp
            )
        }

        Icon(if (custom) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null, tint = NocturneColors.SecondaryText)
    }

    if (custom) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape(12))
                .background(NocturneColors.PanelRaised)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text("Тихая ночь, любимый трек", color = NocturneColors.MainText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Исполнитель · Альбом · 3:42", color = NocturneColors.SecondaryText, fontSize = 12.sp)

            LabeledSlider("Оттенок", hue, 0f..359f) { hue = it; applyCustom() }
            LabeledSlider("Насыщенность", saturation, 0f..1f) { saturation = it; applyCustom() }
            LabeledSlider("Яркость", value, 0.1f..1f) { value = it; applyCustom() }
        }
    }

    // Контраст считается относительно цвета фона темы; на картинке он может отличаться.
    if (current != null && NocturneColors.contrastRatio(current, NocturneColors.Background) < 3f) {
        Text(
            text = "Низкий контраст с фоном: текст будет плохо читаться. Выбери светлее на тёмной теме или темнее на светлой.",
            color = NocturneColors.Danger,
            fontSize = 11.sp,
            lineHeight = 14.sp
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Прозрачность по элементам
// ---------------------------------------------------------------------------------------------
