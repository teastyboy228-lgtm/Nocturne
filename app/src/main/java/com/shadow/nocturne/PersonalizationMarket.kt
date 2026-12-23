package com.shadow.nocturne

import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Add
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.launch
import com.shadow.nocturne.ui.theme.AccentOptions
import com.shadow.nocturne.ui.theme.AppTheme
import com.shadow.nocturne.ui.theme.CornerStyle
import com.shadow.nocturne.ui.theme.CoverColors
import com.shadow.nocturne.ui.theme.CoverScope
import com.shadow.nocturne.ui.theme.DayPhase
import com.shadow.nocturne.ui.theme.LYRICS_ALIGN_CENTER
import com.shadow.nocturne.ui.theme.LYRICS_ALIGN_FIT
import com.shadow.nocturne.ui.theme.LYRICS_ALIGN_START
import com.shadow.nocturne.ui.theme.MiniProgress
import com.shadow.nocturne.ui.theme.MiniStyle
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.OpacityElement
import com.shadow.nocturne.ui.theme.PlayerBackground
import com.shadow.nocturne.ui.theme.UiExtras
import com.shadow.nocturne.ui.theme.accentBackground
import com.shadow.nocturne.ui.theme.accentBrush
import com.shadow.nocturne.ui.theme.cardShape
import com.shadow.nocturne.ui.theme.softAccentBrush
import androidx.compose.foundation.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.shadow.nocturne.ui.theme.ActionsPlacement
import com.shadow.nocturne.ui.theme.ButtonSize
import com.shadow.nocturne.ui.theme.ButtonsLayout
import com.shadow.nocturne.ui.theme.CoverSize
import com.shadow.nocturne.ui.theme.HomeLayout
import com.shadow.nocturne.ui.theme.HomeSection
import com.shadow.nocturne.ui.theme.PlayerLayout
import com.shadow.nocturne.ui.theme.ProgressStyle
import com.shadow.nocturne.ui.theme.TitleAlign
import com.shadow.nocturne.ui.theme.TitlePosition
import com.shadow.nocturne.ui.theme.WidgetLook
import com.shadow.nocturne.ui.theme.WidgetSource

private enum class MarketCategory(val title: String) {
    Theme("Тема"),
    Background("Фон"),
    Player("Плеер"),
    Interface("Интерфейс")
}

// Раскрытый раздел каждой вкладки (пустая строка — всё свёрнуто). Живёт, пока жив процесс.
private val openSections = androidx.compose.runtime.mutableStateMapOf<MarketCategory, String>()

/** Сворачиваемый раздел: на вкладке раскрыт не больше одного, поэтому длинных прокруток нет. */
@Composable
private fun Fold(tab: MarketCategory, title: String, first: Boolean = false, content: @Composable () -> Unit) {
    val open = (openSections[tab] ?: if (first) title else "") == title

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(12))
            .background(NocturneColors.PanelRaised)
            .clickable { openSections[tab] = if (open) "" else title }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = if (open) NocturneColors.Purple else NocturneColors.MainText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Icon(
            if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = if (open) "Свернуть" else "Развернуть",
            tint = NocturneColors.SecondaryText
        )
    }

    if (open) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

// Пример для предпросмотра текста песни (строки разной длины, чтобы был виден режим «По ширине»).
private val LyricsSample = listOf("Город засыпает у реки", "Свет окон тает вдалеке", "Тихо льётся ночь")

private fun closestIndex(values: List<Float>, current: Float): Int {
    return values.indices.minByOrNull { kotlin.math.abs(values[it] - current) } ?: 0
}

// Последняя открытая категория: при повторном открытии экран возвращается туда же.
private var lastCategoryIndex = 0

/**
 * Персонализация на всю страницу (открывается из Настроек, см. `NocturneViewModel.showPersonalization`).
 * Вверху — профили оформления (одно касание применяет комплект настроек), ниже категории: свайпом
 * или вкладками; внутри — сворачиваемые разделы. Изменения применяются сразу и сохраняются. Строки настроек компактные (v52).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun PersonalizationMarket(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val categories = MarketCategory.entries
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = lastCategoryIndex.coerceIn(0, categories.lastIndex),
        pageCount = { categories.size }
    )
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    androidx.compose.runtime.LaunchedEffect(pagerState.currentPage) {
        lastCategoryIndex = pagerState.currentPage
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(modifier)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(NocturneColors.PanelRaised)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    "Назад",
                    tint = NocturneColors.MainText,
                    modifier = Modifier.size(20.dp)
                )
            }

            Text(
                text = "Персонализация",
                color = NocturneColors.MainText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp)
            )

            Text(
                text = "Сбросить",
                color = NocturneColors.SecondaryText,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(cardShape(10))
                    .clickable {
                        NocturneThemeState.resetAll(context)
                        UiExtras.resetAll(context)
                        AppBackground.resetAll(context)
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }

        // Профили оформления: комплект настроек под именем, переключается одним касанием.
        ProfilesBar()

        // Все вкладки видны сразу: листать полосу не нужно.
        MiniSegments(
            options = categories.map { it.title },
            selectedIndex = pagerState.targetPage,
            onSelect = { scope.launch { pagerState.animateScrollToPage(it) } },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
        )

        androidx.compose.foundation.pager.HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f)
        ) { page ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (val tab = categories[page]) {
                    MarketCategory.Theme -> {
                        Fold(tab, "Темы", first = true) { ThemesCategory() }
                        Fold(tab, "Акцент") { AccentsCategory() }
                        Fold(tab, "Цвет текста") { TextColorSection() }
                        Fold(tab, "Скругление") { ShapesCategory() }
                    }
                    MarketCategory.Background -> {
                        Fold(tab, "Фоновое изображение", first = true) { BackgroundCategory() }
                        Fold(tab, "Прозрачность") { TransparencyCategory() }
                    }
                    MarketCategory.Player -> {
                        Fold(tab, "Экран плеера", first = true) { PlayerLayoutCategory() }
                        Fold(tab, "Обложка и мини-плеер") { PlayerCategory() }
                        Fold(tab, "Очередь") { QueueCategory() }
                        Fold(tab, "Текст песни") { LyricsCategory() }
                    }
                    MarketCategory.Interface -> {
                        Fold(tab, "Главная", first = true) { HomeCategory() }
                        Fold(tab, "Общие настройки") { InterfaceCategory() }
                    }
                }

                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** Полоса профилей: нажатие применяет профиль, долгое нажатие открывает переименование и удаление. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ProfilesBar() {
    val context = LocalContext.current
    val profiles = StyleProfiles.profiles
    var saving by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<StyleProfile?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Профили", color = NocturneColors.SecondaryText, fontSize = 12.sp, modifier = Modifier.padding(end = 2.dp))

        profiles.forEach { profile ->
            val active = profile.id == StyleProfiles.activeId

            Text(
                text = profile.name,
                color = if (active) NocturneColors.Purple else NocturneColors.MainText,
                fontSize = 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (active) softAccentBrush() else androidx.compose.ui.graphics.SolidColor(NocturneColors.PanelRaised))
                    .combinedClickable(
                        onClick = {
                            Haptics.click()
                            StyleProfiles.apply(context, profile.id)
                        },
                        onLongClick = {
                            Haptics.click()
                            editing = profile
                        }
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(NocturneColors.PanelRaised)
                .clickable { saving = true }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Add, contentDescription = "Сохранить оформление", tint = NocturneColors.Purple, modifier = Modifier.size(18.dp))
            if (profiles.isEmpty()) {
                Text("Сохранить оформление", color = NocturneColors.Purple, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }

    if (saving) {
        ProfileNameDialog(
            title = "Новый профиль",
            hint = "Сохраняются тема, акцент, прозрачность, очередь, плеер, скругления и цвет текста. Фоновая картинка и расписание автотемы не входят.",
            initial = "",
            confirm = "Сохранить",
            onDismiss = { saving = false },
            onConfirm = { name ->
                if (StyleProfiles.saveCurrent(context, name) == null) {
                    Toast.makeText(context, "Не удалось сохранить: нужно имя, профилей не больше 12", Toast.LENGTH_SHORT).show()
                }

                saving = false
            }
        )
    }

    editing?.let { profile ->
        ProfileEditDialog(
            profile = profile,
            onDismiss = { editing = null },
            onRename = { name -> StyleProfiles.rename(context, profile.id, name); editing = null },
            onOverwrite = {
                StyleProfiles.saveCurrent(context, profile.name)
                Toast.makeText(context, "Профиль «${profile.name}» обновлён текущим оформлением", Toast.LENGTH_SHORT).show()
                editing = null
            },
            onDelete = { StyleProfiles.delete(context, profile.id); editing = null }
        )
    }
}

@Composable
private fun ProfileNameDialog(
    title: String,
    hint: String,
    initial: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initial) }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NocturneColors.PanelRaisedSolid,
        title = { Text(title, color = NocturneColors.MainText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    singleLine = true,
                    placeholder = { Text("Например, «Ночь»") },
                    colors = appTextFieldColors()
                )

                Text(hint, color = NocturneColors.SecondaryText, fontSize = 11.sp, lineHeight = 14.sp)
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) {
                Text(confirm, color = NocturneColors.Purple)
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Отмена", color = NocturneColors.SecondaryText) }
        }
    )
}

@Composable
private fun ProfileEditDialog(
    profile: StyleProfile,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onOverwrite: () -> Unit,
    onDelete: () -> Unit
) {
    var name by remember { mutableStateOf(profile.name) }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NocturneColors.PanelRaisedSolid,
        title = { Text("Профиль", color = NocturneColors.MainText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    singleLine = true,
                    colors = appTextFieldColors()
                )

                Text(
                    text = "Обновить текущим оформлением",
                    color = NocturneColors.Purple,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape(10))
                        .clickable(onClick = onOverwrite)
                        .padding(vertical = 10.dp, horizontal = 4.dp)
                )

                Text(
                    text = "Удалить профиль",
                    color = NocturneColors.Danger,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape(10))
                        .clickable(onClick = onDelete)
                        .padding(vertical = 10.dp, horizontal = 4.dp)
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { onRename(name) }, enabled = name.isNotBlank()) {
                Text("Переименовать", color = NocturneColors.Purple)
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Закрыть", color = NocturneColors.SecondaryText) }
        }
    )
}


@Composable
private fun CaptionedChoice(caption: String, options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(12))
            .background(NocturneColors.PanelRaised)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = caption.lowercase().replaceFirstChar { it.uppercase() },
            color = NocturneColors.MainText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        MiniSegments(options = options, selectedIndex = selectedIndex, onSelect = onSelect)
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(12))
            .background(NocturneColors.PanelRaised)
            .clickable { onChange(!checked) }
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = NocturneColors.MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium)

            if (subtitle.isNotBlank()) {
                Text(subtitle, color = NocturneColors.SecondaryText, fontSize = 11.sp, lineHeight = 14.sp)
            }
        }

        AppSwitch(checked = checked, onCheckedChange = onChange)
    }
}

/** Строка «подпись + ползунок» для трёх ползунков цвета: занимает одну строку вместо двух. */
@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = NocturneColors.SecondaryText, fontSize = 12.sp, modifier = Modifier.width(96.dp))
        CompactSlider(value = value, onChange = onChange, range = range, modifier = Modifier.weight(1f))
    }
}

/** Ряд «− время +» для границ дня и ночи в расписании автотемы. Шаг — полчаса. */
@Composable
private fun TimeStepper(label: String, minutes: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = NocturneColors.MainText, fontSize = 14.sp, modifier = Modifier.weight(1f))

        listOf(Icons.Default.Remove to -30, null to 0, Icons.Default.Add to 30).forEach { (sign, step) ->
            if (sign == null) {
                Text(
                    text = DayPhase.label(minutes),
                    color = NocturneColors.Purple,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(64.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(NocturneColors.overlay(0.08f))
                        .clickable { Haptics.tick(); onChange(minutes + step) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(sign, contentDescription = if (step < 0) "Раньше" else "Позже", tint = NocturneColors.MainText, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

private enum class ThemeFilter(val title: String) {
    All("Все"),
    Dark("Тёмные"),
    Light("Светлые")
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ThemesCategory() {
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
            text = "Нажмите на тёмную и на светлую тему: вместе они образуют пару. Сейчас: " +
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
private fun AccentsCategory() {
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
private fun PlayerCategory() {
    val context = LocalContext.current
    val scopes = CoverScope.entries
    val backgrounds = PlayerBackground.entries

    // ---- цвета и фон из обложки ----
    SectionLabel("Цвета из обложки")

    ToggleRow(
        title = "Акцент по обложке",
        subtitle = "Кнопки, выделение и прогресс окрашиваются в главный цвет играющего трека",
        checked = UiExtras.coverAccent,
        onChange = { UiExtras.setCoverAccent(context, it) }
    )

    if (UiExtras.coverAccent) {
        CaptionedChoice(
            caption = "Где действует",
            options = scopes.map { it.title },
            selectedIndex = scopes.indexOf(UiExtras.coverScope).coerceAtLeast(0),
            onSelect = { UiExtras.setCoverScope(context, scopes[it]) }
        )
    }

    CaptionedChoice(
        caption = "Фон экрана плеера",
        options = backgrounds.map { it.title },
        selectedIndex = backgrounds.indexOf(UiExtras.playerBackground).coerceAtLeast(0),
        onSelect = { UiExtras.setPlayerBackground(context, backgrounds[it]) }
    )

    if (UiExtras.playerBackground != PlayerBackground.Theme) {
        PlayerBackgroundPreview()
    }

    if (UiExtras.playerBackground == PlayerBackground.Blur) {
        SliderBlock(
            title = "Размытие",
            valueText = "${UiExtras.coverBlur.toInt()}",
            value = UiExtras.coverBlur,
            range = 0f..UiExtras.MAX_COVER_BLUR,
            onChange = { UiExtras.setCoverBlur(context, it) }
        )

        SliderBlock(
            title = "Затемнение",
            valueText = "${(UiExtras.coverDim * 100).toInt()}%",
            value = UiExtras.coverDim,
            range = UiExtras.MIN_COVER_DIM..UiExtras.MAX_COVER_DIM,
            hint = "Цветом фона темы: чем больше, тем лучше читается текст.",
            onChange = { UiExtras.setCoverDim(context, it) }
        )
    }

    // ---- мини-плеер ----
    SectionLabel("Мини-плеер")

    MiniPlayerPreview()

    val styles = MiniStyle.entries
    val progresses = MiniProgress.entries

    CaptionedChoice(
        caption = "Вид",
        options = styles.map { it.title },
        selectedIndex = styles.indexOf(UiExtras.miniStyle).coerceAtLeast(0),
        onSelect = { UiExtras.setMiniStyle(context, styles[it]) }
    )

    CaptionedChoice(
        caption = "Полоса прогресса",
        options = progresses.map { it.title },
        selectedIndex = progresses.indexOf(UiExtras.miniProgress).coerceAtLeast(0),
        onSelect = { UiExtras.setMiniProgress(context, progresses[it]) }
    )

    ToggleRow(
        title = "Жесты",
        subtitle = "Свайп влево и вправо — следующий и предыдущий трек, вверх — открыть плеер, двойное касание — пауза",
        checked = UiExtras.miniGestures,
        onChange = { UiExtras.setMiniGestures(context, it) }
    )
}

/** Предпросмотр фона плеера на обложке играющего трека. */
@Composable
private fun PlayerBackgroundPreview() {
    val ready = CoverColors.bitmap != null || CoverColors.swatch != null

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(104.dp)
            .clip(cardShape(14))
            .background(NocturneColors.Background),
        contentAlignment = Alignment.Center
    ) {
        PlayerBackdrop()

        if (ready) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf(0.7f, 1f, 0.7f).forEach { scale ->
                    Box(
                        modifier = Modifier
                            .size((38 * scale).dp)
                            .clip(CircleShape)
                            .then(if (scale == 1f) Modifier.accentBackground(CircleShape) else Modifier.background(NocturneColors.overlay(0.16f)))
                    )
                }
            }
        } else {
            Text(
                text = "Запустите трек с обложкой — здесь появится предпросмотр",
                color = NocturneColors.SecondaryText,
                fontSize = 12.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

/** Предпросмотр мини-плеера в выбранном виде. */
@Composable
private fun MiniPlayerPreview() {
    val thin = UiExtras.miniStyle == MiniStyle.Thin
    val progressHeight = UiExtras.miniProgress.heightDp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(14))
            .background(NocturneColors.PanelRaised)
    ) {
        if (progressHeight > 0) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                Box(Modifier.fillMaxWidth().height(progressHeight.dp).clip(RoundedCornerShape(50)).background(NocturneColors.overlay(0.10f)))
                Box(Modifier.fillMaxWidth(0.4f).height(progressHeight.dp).clip(RoundedCornerShape(50)).background(accentBrush()))
            }
        } else {
            Spacer(Modifier.height(6.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, bottom = if (thin) 4.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!thin) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(UiExtras.coverShape(false))
                        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(NocturneColors.Purple, NocturneColors.Accent2)))
                )

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text("Тихо льётся ночь", color = NocturneColors.MainText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("Лунный сад", color = NocturneColors.SecondaryText, fontSize = 11.sp, maxLines = 1)
                }
            } else {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = NocturneColors.MainText, fontWeight = FontWeight.SemiBold)) { append("Тихо льётся ночь") }
                        withStyle(SpanStyle(color = NocturneColors.SecondaryText)) { append("  ·  Лунный сад") }
                    },
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }

            Box(
                modifier = Modifier
                    .size(if (thin) 34.dp else 40.dp)
                    .accentBackground(CircleShape)
            )
        }
    }
}

@Composable
private fun ShapesCategory() {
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
private fun TextColorSection() {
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
            text = "Низкий контраст с фоном: текст будет плохо читаться. Выберите светлее на тёмной теме или темнее на светлой.",
            color = NocturneColors.Danger,
            fontSize = 11.sp,
            lineHeight = 14.sp
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Прозрачность по элементам
// ---------------------------------------------------------------------------------------------

@Composable
private fun TransparencyCategory() {
    val context = LocalContext.current
    val maxTransparency = 1f - NocturneThemeState.MIN_PANEL_OPACITY
    var expanded by remember { mutableStateOf(OpacityElement.entries.any { NocturneThemeState.hasOwnOpacity(it) }) }

    Text(
        text = "Чем выше значение, тем прозрачнее элемент. Лучше всего видно с фоновой картинкой или градиентами. Диалоги, меню и шторки остаются сплошными.",
        color = NocturneColors.SecondaryText,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        modifier = Modifier.padding(horizontal = 4.dp)
    )

    SliderBlock(
        title = "Все элементы",
        valueText = "${((1f - NocturneThemeState.panelOpacity) * 100).toInt()}%",
        value = 1f - NocturneThemeState.panelOpacity,
        range = 0f..maxTransparency,
        onChange = { NocturneThemeState.setPanelOpacity(context, 1f - it) }
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(12))
            .background(NocturneColors.PanelRaised)
            .clickable { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Отдельно по элементам", color = NocturneColors.MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null, tint = NocturneColors.SecondaryText)
    }

    if (expanded) {
        OpacityElement.entries.forEach { element ->
            val own = NocturneThemeState.hasOwnOpacity(element)
            val transparency = 1f - NocturneThemeState.opacityOf(element)
            val percent = (transparency * 100).toInt()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape(12))
                    .background(NocturneColors.PanelRaised)
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(element.title, color = NocturneColors.MainText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(element.hint, color = NocturneColors.SecondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    if (own) {
                        Text(
                            text = "Общая",
                            color = NocturneColors.SecondaryText,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(NocturneColors.overlay(0.08f))
                                .clickable { NocturneThemeState.setElementOpacity(context, element, null) }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )

                        Spacer(Modifier.width(8.dp))
                    }

                    Text("$percent%", color = if (own) NocturneColors.Purple else NocturneColors.SecondaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                CompactSlider(
                    value = transparency,
                    onChange = { NocturneThemeState.setElementOpacity(context, element, 1f - it) },
                    range = 0f..maxTransparency
                )
            }
        }
    }
}


@Composable
private fun LyricsCategory() {
    val context = LocalContext.current

    // Живой предпросмотр: те же настройки применяются на странице «Текст» в плеере.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(18))
            .background(NocturneColors.PanelRaised)
            .padding(horizontal = 16.dp, vertical = 18.dp)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val widthPx = with(LocalDensity.current) { maxWidth.toPx() }

            LyricsStanza(lines = LyricsSample, widthPx = widthPx)
        }
    }

    val sizes = listOf(15f, 18f, 22f, 26f)

    CaptionedChoice(
        caption = "РАЗМЕР",
        options = listOf("Мелкий", "Средний", "Крупный", "Макс"),
        selectedIndex = closestIndex(sizes, NocturneThemeState.lyricsSizeSp.toFloat()),
        onSelect = { NocturneThemeState.setLyricsSize(context, sizes[it].toInt()) }
    )

    val aligns = listOf(LYRICS_ALIGN_CENTER, LYRICS_ALIGN_START, LYRICS_ALIGN_FIT)

    CaptionedChoice(
        caption = "ВЫРАВНИВАНИЕ",
        options = listOf("По центру", "Слева", "По ширине"),
        selectedIndex = aligns.indexOf(NocturneThemeState.lyricsAlign).coerceAtLeast(0),
        onSelect = { NocturneThemeState.setLyricsAlign(context, aligns[it]) }
    )

    Text(
        text = "«По ширине» подбирает размер каждого куплета так, чтобы самая длинная строка заняла всю ширину.",
        color = NocturneColors.SecondaryText,
        fontSize = 11.sp
    )

    val spacings = listOf(1.35f, 1.6f, 1.9f)

    CaptionedChoice(
        caption = "МЕЖСТРОЧНЫЙ ИНТЕРВАЛ",
        options = listOf("Плотный", "Обычный", "Свободный"),
        selectedIndex = closestIndex(spacings, NocturneThemeState.lyricsSpacing),
        onSelect = { NocturneThemeState.setLyricsSpacing(context, spacings[it]) }
    )

    val weights = listOf("normal", "medium", "bold")

    CaptionedChoice(
        caption = "НАЧЕРТАНИЕ",
        options = listOf("Обычный", "Средний", "Жирный"),
        selectedIndex = weights.indexOf(NocturneThemeState.lyricsWeight).coerceAtLeast(0),
        onSelect = { NocturneThemeState.setLyricsWeight(context, weights[it]) }
    )

    val margins = listOf(34f, 24f, 10f)

    CaptionedChoice(
        caption = "ПОЛЯ",
        options = listOf("Широкие", "Обычные", "Узкие"),
        selectedIndex = closestIndex(margins, NocturneThemeState.lyricsMarginDp.toFloat()),
        onSelect = { NocturneThemeState.setLyricsMargin(context, margins[it].toInt()) }
    )
}

@Composable
private fun QueueCategory() {
    val context = LocalContext.current
    val densities = listOf(NocturneThemeState.QUEUE_COMPACT, NocturneThemeState.QUEUE_NORMAL, NocturneThemeState.QUEUE_ROOMY)

    QueuePreview()

    CaptionedChoice(
        caption = "ПЛОТНОСТЬ СТРОК",
        options = listOf("Компактная", "Средняя", "Просторная"),
        selectedIndex = densities.indexOf(NocturneThemeState.queueDensity).coerceAtLeast(0),
        onSelect = { NocturneThemeState.setQueueDensity(context, densities[it]) }
    )

    ToggleRow(
        title = "Обложки",
        subtitle = "Маленькая картинка трека в строке",
        checked = NocturneThemeState.queueShowCover,
        onChange = { NocturneThemeState.setQueueShowCover(context, it) }
    )

    ToggleRow(
        title = "Вторая строка",
        subtitle = "Длительность и исполнитель под названием",
        checked = NocturneThemeState.queueShowSubtitle,
        onChange = { NocturneThemeState.setQueueShowSubtitle(context, it) }
    )

    ToggleRow(
        title = "Номера треков",
        subtitle = "Порядковый номер над ручкой перетаскивания",
        checked = NocturneThemeState.queueShowNumber,
        onChange = { NocturneThemeState.setQueueShowNumber(context, it) }
    )

    ToggleRow(
        title = "Кнопка удаления",
        subtitle = "Крестик в строке; убрать трек можно и через меню ⋮",
        checked = NocturneThemeState.queueShowRemove,
        onChange = { NocturneThemeState.setQueueShowRemove(context, it) }
    )

    ToggleRow(
        title = "Приглушать сыгранные",
        subtitle = "Треки до текущего рисуются бледнее",
        checked = NocturneThemeState.queueDimPlayed,
        onChange = { NocturneThemeState.setQueueDimPlayed(context, it) }
    )
}

// Живой предпросмотр: три строки с теми же размерами, что и в настоящей очереди.
@Composable
private fun QueuePreview() {
    val metrics = queueMetrics(NocturneThemeState.queueDensity, NocturneThemeState.queueShowSubtitle)
    val samples = listOf(
        "Город засыпает у реки" to "Северные огни",
        "Свет окон тает вдалеке" to "Тихий берег",
        "Тихо льётся ночь" to "Лунный сад"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(16))
            .background(NocturneColors.PanelRaised)
    ) {
        samples.forEachIndexed { index, (title, artist) ->
            val current = index == 1
            val dimmed = NocturneThemeState.queueDimPlayed && index == 0

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.rowHeight)
                    .alpha(if (dimmed) 0.5f else 1f)
                    .background(if (current) NocturneColors.PurpleSurface else androidx.compose.ui.graphics.Color.Transparent)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = metrics.handleWidth, height = metrics.handleHeight)
                        .background(if (current) NocturneColors.PurpleSoft else NocturneColors.overlay(0.04f), cardShape(10)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (NocturneThemeState.queueShowNumber) {
                            Text(
                                text = "${index + 1}",
                                color = if (current) NocturneColors.Purple else NocturneColors.SecondaryText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Icon(
                            Icons.Default.DragHandle,
                            null,
                            tint = if (current) NocturneColors.Purple else NocturneColors.SecondaryText,
                            modifier = Modifier.size(metrics.handleIcon)
                        )
                    }
                }

                Spacer(Modifier.width(if (NocturneThemeState.queueShowCover) 10.dp else 6.dp))

                if (NocturneThemeState.queueShowCover) {
                    Box(
                        modifier = Modifier
                            .size(metrics.cover)
                            .clip(cardShape(8))
                            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(NocturneColors.Purple, NocturneColors.Accent2)))
                    )

                    Spacer(Modifier.width(10.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = if (current) NocturneColors.Purple else NocturneColors.MainText,
                        fontSize = metrics.titleSp.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (NocturneThemeState.queueShowSubtitle) {
                        Text(
                            text = "3:4$index · $artist",
                            color = NocturneColors.SecondaryText,
                            fontSize = metrics.subtitleSp.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(modifier = Modifier.size(metrics.actionSize), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.MoreVert, null, tint = NocturneColors.SecondaryText, modifier = Modifier.size(metrics.actionIcon))
                }

                if (NocturneThemeState.queueShowRemove) {
                    Box(modifier = Modifier.size(metrics.actionSize), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, null, tint = NocturneColors.SecondaryText, modifier = Modifier.size(metrics.actionIcon))
                    }
                }
            }
        }
    }
}

@Composable
private fun InterfaceCategory() {
    val context = LocalContext.current
    val scales = listOf(1.0f, 1.1f, 1.2f)

    CaptionedChoice(
        caption = "Размер текста",
        options = listOf("Обычный", "Крупнее", "Крупный"),
        selectedIndex = closestIndex(scales, NocturneThemeState.textScale),
        onSelect = { NocturneThemeState.setTextScale(context, scales[it]) }
    )

    CaptionedChoice(
        caption = "Панель навигации",
        options = listOf("Снизу", "Сверху"),
        selectedIndex = if (NocturneThemeState.navigationOnTop) 1 else 0,
        onSelect = { NocturneThemeState.setNavigationOnTop(context, it == 1) }
    )

    ToggleRow(
        title = "Градиенты",
        subtitle = "Плавные переходы цвета на кнопках и фоне",
        checked = NocturneThemeState.gradients,
        onChange = { NocturneThemeState.setGradients(context, it) }
    )

    if (NocturneThemeState.gradients) {
        SliderBlock(
            title = "Сила свечения фона",
            valueText = "${(NocturneThemeState.gradientStrength * 100).toInt()}%",
            value = NocturneThemeState.gradientStrength,
            range = 0f..1f,
            onChange = { NocturneThemeState.setGradientStrength(context, it) }
        )
    }

    if (!NocturneThemeState.theme.palette.isLight) {
        ToggleRow(
            title = "Чистый чёрный фон",
            subtitle = "AMOLED: пиксели фона выключены, экономит батарею",
            checked = NocturneThemeState.amoled,
            onChange = { NocturneThemeState.setAmoled(context, it) }
        )
    }

    // ---- виджет ----
    SectionLabel("Виджет рабочего стола")

    val widgetSources = WidgetSource.entries

    ChipChoice(
        caption = "Цвета виджета",
        options = widgetSources.map { it.title },
        selectedIndex = widgetSources.indexOf(WidgetLook.source).coerceAtLeast(0),
        onSelect = { WidgetLook.setSource(context, widgetSources[it]) }
    )

    Text(
        text = "«Как в приложении» берёт тему, акцент и скругление активного профиля оформления: переключили профиль — виджет сменил вид. " +
            "«Цвета обложки» окрашивает виджет под играющий трек.",
        color = NocturneColors.SecondaryText,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        modifier = Modifier.padding(horizontal = 4.dp)
    )

    // ---- значок приложения ----
    SectionLabel("Значок приложения")

    var currentIcon by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(AppIcons.current(context)) }
    var iconError by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AppIcon.entries.forEach { icon ->
            val selected = icon == currentIcon
            val preview = rememberIconPreview(icon)

            Column(
                modifier = Modifier
                    .clip(cardShape(14))
                    .clickable {
                        Haptics.click()

                        if (AppIcons.set(context, icon)) {
                            currentIcon = icon
                            iconError = false
                        } else {
                            iconError = true
                        }
                    }
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(NocturneColors.PanelRaised)
                        .then(if (selected) Modifier.border(2.dp, NocturneColors.Purple, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center
                ) {
                    if (preview != null) {
                        Image(bitmap = preview, contentDescription = icon.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(CircleShape))
                    }
                }

                Text(
                    text = icon.title,
                    color = if (selected) NocturneColors.Purple else NocturneColors.MainText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }

    Text(
        text = if (iconError) "Система не позволила сменить значок." else
            "Значок на рабочем столе обновится через несколько секунд. На некоторых лаунчерах ярлык, добавленный вручную, исчезнет — достаточно добавить его заново из списка приложений.",
        color = if (iconError) NocturneColors.Danger else NocturneColors.SecondaryText,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

/** Превью значка приложения: фон и знак, увеличенные так, чтобы видимая в круге часть заполнила плитку. */
@Composable
private fun rememberIconPreview(icon: AppIcon): androidx.compose.ui.graphics.ImageBitmap? {
    val context = LocalContext.current

    return androidx.compose.runtime.remember(icon) {
        runCatching {
            val size = 160
            val margin = size / 4
            val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)

            listOf(icon.background, icon.foreground).forEach { resource ->
                androidx.core.content.ContextCompat.getDrawable(context, resource)?.let { drawable ->
                    drawable.setBounds(-margin, -margin, size + margin, size + margin)
                    drawable.draw(canvas)
                }
            }

            bitmap.asImageBitmap()
        }.getOrNull()
    }
}

/** Выбор из нескольких вариантов в одну прокручиваемую строку: подписи длиннее, чем помещаются в сегменты. */
@Composable
private fun ChipChoice(caption: String, options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(12))
            .background(NocturneColors.PanelRaised)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = caption,
            color = NocturneColors.MainText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEachIndexed { index, title ->
                val selected = index == selectedIndex

                Text(
                    text = title,
                    color = if (selected) NocturneColors.Purple else NocturneColors.MainText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) softAccentBrush() else androidx.compose.ui.graphics.SolidColor(NocturneColors.overlay(0.06f)))
                        .clickable { Haptics.tick(); onSelect(index) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

/** Конструктор экрана плеера: страница «Песня» и блок управления. Изменения видны в плеере сразу. */
@Composable
private fun PlayerLayoutCategory() {
    val context = LocalContext.current

    SectionLabel("Страница «Песня»")

    val covers = CoverSize.entries

    ChipChoice(
        caption = "Размер обложки",
        options = covers.map { it.title },
        selectedIndex = covers.indexOf(PlayerLayout.coverSize).coerceAtLeast(0),
        onSelect = { PlayerLayout.setCoverSize(context, covers[it]) }
    )

    val positions = TitlePosition.entries

    CaptionedChoice(
        caption = "Название",
        options = positions.map { it.title },
        selectedIndex = positions.indexOf(PlayerLayout.titlePosition).coerceAtLeast(0),
        onSelect = { PlayerLayout.setTitlePosition(context, positions[it]) }
    )

    val aligns = TitleAlign.entries

    CaptionedChoice(
        caption = "Выравнивание названия",
        options = aligns.map { it.title },
        selectedIndex = aligns.indexOf(PlayerLayout.titleAlign).coerceAtLeast(0),
        onSelect = { PlayerLayout.setTitleAlign(context, aligns[it]) }
    )

    ToggleRow(
        title = "Исполнитель",
        subtitle = "Строка под названием трека",
        checked = PlayerLayout.showArtist,
        onChange = { PlayerLayout.setShowArtist(context, it) }
    )

    SectionLabel("Кнопки действий")

    ToggleRow(title = "Перемешать", subtitle = "", checked = PlayerLayout.showShuffle, onChange = { PlayerLayout.setShowShuffle(context, it) })
    ToggleRow(title = "Повтор", subtitle = "", checked = PlayerLayout.showRepeat, onChange = { PlayerLayout.setShowRepeat(context, it) })
    ToggleRow(title = "В избранное", subtitle = "", checked = PlayerLayout.showFavorite, onChange = { PlayerLayout.setShowFavorite(context, it) })

    val placements = ActionsPlacement.entries

    CaptionedChoice(
        caption = "Расположение кнопок",
        options = placements.map { it.title },
        selectedIndex = placements.indexOf(PlayerLayout.actionsPlacement).coerceAtLeast(0),
        onSelect = { PlayerLayout.setActionsPlacement(context, placements[it]) }
    )

    SectionLabel("Управление")

    val progresses = ProgressStyle.entries

    ChipChoice(
        caption = "Полоса прогресса",
        options = progresses.map { it.title },
        selectedIndex = progresses.indexOf(PlayerLayout.progressStyle).coerceAtLeast(0),
        onSelect = { PlayerLayout.setProgressStyle(context, progresses[it]) }
    )

    ToggleRow(
        title = "Время под полосой",
        subtitle = "Прошло и общая длительность",
        checked = PlayerLayout.showTimes,
        onChange = { PlayerLayout.setShowTimes(context, it) }
    )

    val layouts = ButtonsLayout.entries

    CaptionedChoice(
        caption = "Кнопки воспроизведения",
        options = layouts.map { it.title },
        selectedIndex = layouts.indexOf(PlayerLayout.buttonsLayout).coerceAtLeast(0),
        onSelect = { PlayerLayout.setButtonsLayout(context, layouts[it]) }
    )

    val sizes = ButtonSize.entries

    CaptionedChoice(
        caption = "Размер кнопок",
        options = sizes.map { it.title },
        selectedIndex = sizes.indexOf(PlayerLayout.buttonSize).coerceAtLeast(0),
        onSelect = { PlayerLayout.setButtonSize(context, sizes[it]) }
    )
}

/** Конструктор главной: порядок и видимость разделов на вкладках «Обзор» и «Микс». */
@Composable
private fun HomeCategory() {
    val context = LocalContext.current

    ToggleRow(
        title = "Приветствие",
        subtitle = "Заголовок с временем суток и числом треков",
        checked = HomeLayout.showGreeting,
        onChange = { HomeLayout.setShowGreeting(context, it) }
    )

    listOf(true to "Вкладка «Обзор»", false to "Вкладка «Микс»").forEach { (overview, label) ->
        SectionLabel(label)

        val sections = HomeLayout.ordered(overview)

        sections.forEachIndexed { index, section ->
            HomeSectionRow(
                section = section,
                canMoveUp = index > 0,
                canMoveDown = index < sections.lastIndex,
                onMove = { delta -> Haptics.tick(); HomeLayout.move(context, section, delta) },
                onVisibleChange = { HomeLayout.setHidden(context, section, !it) }
            )
        }
    }

    Text(
        text = "Стрелки меняют порядок, переключатель скрывает раздел. Подряд идущие быстрые пункты (история, недавние, избранное и другие) остаются в одной карточке.",
        color = NocturneColors.SecondaryText,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun HomeSectionRow(
    section: HomeSection,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
    onVisibleChange: (Boolean) -> Unit
) {
    val visible = !HomeLayout.isHidden(section)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(12))
            .background(NocturneColors.PanelRaised)
            .padding(start = 12.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = section.title,
            color = if (visible) NocturneColors.MainText else NocturneColors.SecondaryText,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )

        listOf(-1 to canMoveUp, 1 to canMoveDown).forEach { (delta, enabled) ->
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(enabled = enabled) { onMove(delta) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (delta < 0) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (delta < 0) "Выше" else "Ниже",
                    tint = if (enabled) NocturneColors.MainText else NocturneColors.overlay(0.2f),
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        AppSwitch(checked = visible, onCheckedChange = onVisibleChange)
    }
}
