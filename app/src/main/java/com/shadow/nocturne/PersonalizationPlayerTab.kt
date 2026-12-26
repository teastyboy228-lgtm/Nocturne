package com.shadow.nocturne

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.shadow.nocturne.ui.theme.CoverColors
import com.shadow.nocturne.ui.theme.CoverScope
import com.shadow.nocturne.ui.theme.LYRICS_ALIGN_CENTER
import com.shadow.nocturne.ui.theme.LYRICS_ALIGN_FIT
import com.shadow.nocturne.ui.theme.LYRICS_ALIGN_START
import com.shadow.nocturne.ui.theme.MiniProgress
import com.shadow.nocturne.ui.theme.MiniStyle
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.PlayerBackground
import com.shadow.nocturne.ui.theme.UiExtras
import com.shadow.nocturne.ui.theme.accentBackground
import com.shadow.nocturne.ui.theme.accentBrush
import com.shadow.nocturne.ui.theme.cardShape
import com.shadow.nocturne.ui.theme.ActionsPlacement
import com.shadow.nocturne.ui.theme.ButtonSize
import com.shadow.nocturne.ui.theme.ButtonsLayout
import com.shadow.nocturne.ui.theme.CoverSize
import com.shadow.nocturne.ui.theme.PlayerLayout
import com.shadow.nocturne.ui.theme.ProgressStyle
import com.shadow.nocturne.ui.theme.TitleAlign
import com.shadow.nocturne.ui.theme.TitlePosition

/** Конструктор экрана плеера: страница «Песня» и блок управления. Изменения видны в плеере сразу. */
@Composable
internal fun PlayerLayoutCategory() {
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

    MarketToggleRow(
        title = "Исполнитель",
        subtitle = "Строка под названием трека",
        checked = PlayerLayout.showArtist,
        onChange = { PlayerLayout.setShowArtist(context, it) }
    )

    SectionLabel("Кнопки действий")

    MarketToggleRow(title = "Перемешать", subtitle = "", checked = PlayerLayout.showShuffle, onChange = { PlayerLayout.setShowShuffle(context, it) })
    MarketToggleRow(title = "Повтор", subtitle = "", checked = PlayerLayout.showRepeat, onChange = { PlayerLayout.setShowRepeat(context, it) })
    MarketToggleRow(title = "В избранное", subtitle = "", checked = PlayerLayout.showFavorite, onChange = { PlayerLayout.setShowFavorite(context, it) })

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

    MarketToggleRow(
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

@Composable
internal fun PlayerCategory() {
    val context = LocalContext.current
    val scopes = CoverScope.entries
    val backgrounds = PlayerBackground.entries

    // ---- цвета и фон из обложки ----
    SectionLabel("Цвета из обложки")

    MarketToggleRow(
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

    MarketToggleRow(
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
                    Text("Лунный сад", color = NocturneColors.SecondaryText, fontSize = 12.sp, maxLines = 1)
                }
            } else {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = NocturneColors.MainText, fontWeight = FontWeight.SemiBold)) { append("Тихо льётся ночь") }
                        withStyle(SpanStyle(color = NocturneColors.SecondaryText)) { append("  ·  Лунный сад") }
                    },
                    fontSize = 14.sp,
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
internal fun QueueCategory() {
    val context = LocalContext.current
    val densities = listOf(NocturneThemeState.QUEUE_COMPACT, NocturneThemeState.QUEUE_NORMAL, NocturneThemeState.QUEUE_ROOMY)

    QueuePreview()

    CaptionedChoice(
        caption = "ПЛОТНОСТЬ СТРОК",
        options = listOf("Компактная", "Средняя", "Просторная"),
        selectedIndex = densities.indexOf(NocturneThemeState.queueDensity).coerceAtLeast(0),
        onSelect = { NocturneThemeState.setQueueDensity(context, densities[it]) }
    )

    MarketToggleRow(
        title = "Обложки",
        subtitle = "Маленькая картинка трека в строке",
        checked = NocturneThemeState.queueShowCover,
        onChange = { NocturneThemeState.setQueueShowCover(context, it) }
    )

    MarketToggleRow(
        title = "Вторая строка",
        subtitle = "Длительность и исполнитель под названием",
        checked = NocturneThemeState.queueShowSubtitle,
        onChange = { NocturneThemeState.setQueueShowSubtitle(context, it) }
    )

    MarketToggleRow(
        title = "Номера треков",
        subtitle = "Порядковый номер над ручкой перетаскивания",
        checked = NocturneThemeState.queueShowNumber,
        onChange = { NocturneThemeState.setQueueShowNumber(context, it) }
    )

    MarketToggleRow(
        title = "Кнопка удаления",
        subtitle = "Крестик в строке; убрать трек можно и через меню ⋮",
        checked = NocturneThemeState.queueShowRemove,
        onChange = { NocturneThemeState.setQueueShowRemove(context, it) }
    )

    MarketToggleRow(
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
            .clip(cardShape(18))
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
                                fontSize = 12.sp,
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
                            .clip(cardShape(10))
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

// Пример для предпросмотра текста песни (строки разной длины, чтобы был виден режим «По ширине»).
private val LyricsSample = listOf("Город засыпает у реки", "Свет окон тает вдалеке", "Тихо льётся ночь")

@Composable
internal fun LyricsCategory() {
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
        fontSize = 12.sp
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
