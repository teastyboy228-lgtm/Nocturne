package com.shadow.nocturne

import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TextButton
import com.shadow.nocturne.ui.theme.NocturnePalette
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.AppTheme
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.accentBackground
import com.shadow.nocturne.ui.theme.softAccentBrush
import com.shadow.nocturne.ui.theme.cardShape

@Composable
internal fun SettingsScreen(
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onRunDiagnostics: () -> Unit = {},
    smartMix: Boolean = true,
    onSmartMixChange: (Boolean) -> Unit = {},
    shuffleMode: ShuffleMode = ShuffleMode.FAVORITES,
    onShuffleModeChange: (ShuffleMode) -> Unit = {},
    onOpenPersonalization: () -> Unit = {},
    onOpenMetadataFix: () -> Unit = {},
    onOpenLibraryManager: () -> Unit = {},
    vm: NocturneViewModel? = null
) {
    val context = LocalContext.current
    var modeListOpen by remember { mutableStateOf(false) }
    // Открытый раздел; пустая строка — список разделов. Системную «Назад» обрабатывает NocturneApp.
    val page = vm?.settingsPage.orEmpty()
    var whatsNewOpen by remember { mutableStateOf(false) }
    if (whatsNewOpen) WhatsNewDialog { whatsNewOpen = false }

    Column(
        modifier = modifier
            .verticalScroll(remember(page) { androidx.compose.foundation.ScrollState(0) })
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(NocturneColors.PanelRaised)
                    .clickable { if (page.isEmpty()) onBack() else vm?.settingsPage = "" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Назад",
                    tint = NocturneColors.MainText,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(Modifier.width(14.dp))

            Column {
                Text(
                    text = SETTINGS_PAGES.firstOrNull { it.id == page }?.title ?: "Настройки",
                    color = NocturneColors.MainText,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                if (page.isEmpty()) Text(
                    text = "Версия " + appVersion(context),
                    color = NocturneColors.SecondaryText,
                    fontSize = 12.sp
                )
            }
        }

        if (page.isEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SETTINGS_PAGES.forEach { entry ->
                    SettingsPageRow(entry) {
                        // В разделе «Оформление» всего один экран, поэтому он открывается сразу.
                        if (entry.id == "look") onOpenPersonalization() else vm?.settingsPage = entry.id
                    }
                }
            }
        }

        if (page == "about") WhatsNewCard(onClick = { whatsNewOpen = true })

        if (page == "library") SettingsSection(title = "МЕДИАТЕКА") {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape(18))
                    .background(NocturneColors.PanelRaised)
                    .clickable(onClick = onOpenLibraryManager)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Управление библиотекой",
                        color = NocturneColors.MainText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Скрытые папки и треки, дубликаты, минимальная длина, громкость треков",
                        color = NocturneColors.SecondaryText,
                        fontSize = 12.sp
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape(18))
                    .background(NocturneColors.PanelRaised)
                    .clickable(onClick = onOpenMetadataFix)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Редактор тегов",
                        color = NocturneColors.MainText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Правка, предложения, жанры и обложки из интернета",
                        color = NocturneColors.SecondaryText,
                        fontSize = 12.sp
                    )
                }
            }
          }
        }

        if (page == "playback") SettingsSection(title = "ПЕРЕМЕШИВАНИЕ") {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape(18))
                    .background(NocturneColors.PanelRaised)
                    .clickable {
                        modeListOpen = !smartMix
                        onSmartMixChange(!smartMix)
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Умное перемешивание",
                        color = NocturneColors.MainText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Любимые, обычные и новые треки в заданной пропорции",
                        color = NocturneColors.SecondaryText,
                        fontSize = 12.sp
                    )
                }

                AppSwitch(
                    checked = smartMix,
                    onCheckedChange = {
                        modeListOpen = it
                        onSmartMixChange(it)
                    }
                )
            }

            // Режим выбирается из выпадающего списка: он раскрывается при включении и по нажатию на строку режима.
            androidx.compose.animation.AnimatedVisibility(visible = smartMix) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape(18))
                            .background(NocturneColors.PanelRaised)
                            .clickable { modeListOpen = !modeListOpen }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Режим: ${shuffleMode.title}",
                                color = NocturneColors.MainText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${shuffleMode.ratioLabel} · любимые : обычные : новые",
                                color = NocturneColors.SecondaryText,
                                fontSize = 12.sp
                            )
                        }

                        Icon(
                            imageVector = if (modeListOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (modeListOpen) "Свернуть список режимов" else "Выбрать режим",
                            tint = NocturneColors.SecondaryText
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(visible = modeListOpen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(cardShape(18))
                                .background(NocturneColors.PanelRaised)
                        ) {
                            ShuffleMode.values().forEach { mode ->
                                val selected = mode == shuffleMode

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onShuffleModeChange(mode)
                                            modeListOpen = false
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${mode.title}  ·  ${mode.ratioLabel}",
                                            color = if (selected) NocturneColors.Purple else NocturneColors.MainText,
                                            fontSize = 14.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                        Text(
                                            text = when (mode) {
                                                ShuffleMode.FAVORITES -> "Больше любимых треков"
                                                ShuffleMode.BALANCED -> "Поровну из каждой группы"
                                                ShuffleMode.DISCOVERY -> "Больше треков, которые ещё не слушали"
                                            },
                                            color = NocturneColors.SecondaryText,
                                            fontSize = 12.sp
                                        )
                                    }

                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Выбран",
                                            tint = NocturneColors.Purple,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "Любимые — избранное и от 5 прослушиваний · обычные — 1–4 раза · новые — ещё не слушали",
                                color = NocturneColors.SecondaryText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }

                    if (vm != null) ToggleRow(
                        title = "Плавные переходы между жанрами",
                        subtitle = "Без скачков вроде «метал → эмбиент»",
                        checked = PlaybackOptions.smoothGenres,
                        onChange = {
                            Haptics.click()
                            PlaybackOptions.smoothGenres = it
                            commitPlayback(vm)
                        }
                    )
                }
            }
          }
        }

        if (vm != null) {
            if (page == "library") SettingsSection(title = "ТЕКСТЫ ПЕСЕН", collapsible = true) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LyricsFolderSettings(vm)
                    LyricsSourcesSettings(vm)
                }
            }
            if (page == "backup") BackupSettings(vm)
            if (page == "playback") SettingsSection(title = "ПРОФИЛИ УСТРОЙСТВ") { OutputProfilesSettings(vm) }
            if (page == "playback") SettingsSection(title = "КРОССФЕЙД") { CrossfadeSettings(vm) }
            if (page == "playback") SettingsSection(title = "ВЫРАВНИВАНИЕ ГРОМКОСТИ") { ReplayGainSettings(vm) }
            if (page == "auto") AutoSettings(vm)
        }


        if (DiagFeature.ENABLED && page == "about") SettingsSection(title = "ДИАГНОСТИКА") {
            val shape = cardShape(18)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(NocturneColors.PanelRaised)
                        .clickable { LiveRecorder.switchEnabled(!LiveRecorder.enabled) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Запись в реальном времени",
                            color = NocturneColors.MainText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "События плеера, переходы, кроссфейд и живые проверки звука пишутся в файл по ходу работы",
                            color = NocturneColors.SecondaryText,
                            fontSize = 12.sp
                        )
                    }

                    AppSwitch(checked = LiveRecorder.enabled, onCheckedChange = { LiveRecorder.switchEnabled(it) })
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(NocturneColors.PanelRaised)
                        .clickable {
                            Thread {
                                LiveRecorder.flush()

                                val file = LiveRecorder.currentFile()

                                if (file != null && file.exists()) {
                                    val saved = DiagnosticStorage.save(context, file.readText(), kind = "live-export")

                                    DiagnosticStorage.share(context, saved)
                                }
                            }.start()
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Отправить запись сессии",
                            color = NocturneColors.MainText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Файл копируется в «Загрузки/Nocturne» и открывается меню «Поделиться»",
                            color = NocturneColors.SecondaryText,
                            fontSize = 12.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .accentBackground(shape)
                        .clickable(enabled = !DiagnosticRun.running) { onRunDiagnostics() }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (DiagnosticRun.running) "Идёт диагностика…" else "Запустить полную диагностику",
                            color = NocturneColors.Background,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Проверит устройство, библиотеку, форматы, диск, аудиотракт, очередь, память и потоки, сохранит отчёт в «Загрузки/Nocturne»",
                            color = NocturneColors.Background.copy(alpha = 0.75f),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

private class SettingsPage(val id: String, val title: String, val summary: String, val icon: ImageVector)

private val SETTINGS_PAGES = listOf(
    SettingsPage("look", "Оформление", "Темы, акценты, шрифты, текст песни", Icons.Default.Palette),
    SettingsPage("playback", "Воспроизведение", "Перемешивание, кроссфейд, громкость, устройства", Icons.Default.PlayArrow),
    SettingsPage("library", "Библиотека", "Папки, дубликаты, редактор тегов, тексты", Icons.Default.LibraryMusic),
    SettingsPage("auto", "Автоматизация", "Жанры, тексты, обложки и копии в фоне", Icons.Default.Autorenew),
    SettingsPage("backup", "Резервная копия", "Сохранить и восстановить", Icons.Default.Backup),
    SettingsPage("about", "О приложении", "Что нового в этой версии", Icons.Default.Info)
)

@Composable
private fun SettingsPageRow(page: SettingsPage, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(18))
            .background(NocturneColors.PanelRaised)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(page.icon, contentDescription = null, tint = NocturneColors.Purple, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(page.title, color = NocturneColors.MainText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(page.summary, color = NocturneColors.SecondaryText, fontSize = 12.sp)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = NocturneColors.SecondaryText,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    collapsible: Boolean = false,
    content: @Composable () -> Unit
) {
    var open by rememberSaveable(title) { mutableStateOf(!collapsible) }

    Column {
        Row(
            modifier = if (collapsible) {
                Modifier
                    .fillMaxWidth()
                    .clip(cardShape(14))
                    .background(NocturneColors.PanelRaised)
                    .clickable { open = !open }
                    .padding(horizontal = 14.dp, vertical = 14.dp)
            } else Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = NocturneColors.SecondaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                modifier = Modifier.weight(1f)
            )
            if (collapsible) {
                Icon(
                    imageVector = if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (open) "Свернуть" else "Развернуть",
                    tint = NocturneColors.SecondaryText
                )
            }
        }
        if (open) {
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
internal fun ThemeCard(
    theme: AppTheme,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = theme.palette
    val shape = cardShape(14)

    Column(
        modifier = modifier
            .clip(shape)
            .background(NocturneColors.PanelRaised)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) NocturneColors.Purple else NocturneColors.Outline,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ThemePreview(
            palette = palette,
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = theme.title,
                    color = NocturneColors.MainText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = theme.description,
                    color = NocturneColors.SecondaryText,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }

            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Выбрана",
                    tint = NocturneColors.Purple,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun SegmentedChoice(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val shape = cardShape(18)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(NocturneColors.PanelRaised)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(cardShape(14))
                    .then(if (selected) Modifier.background(softAccentBrush()) else Modifier)
                    .clickable { onSelect(index) }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) NocturneColors.Purple else NocturneColors.SecondaryText,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                )
            }
        }
    }
}

/** Миниатюра темы в её собственных цветах. */
@Composable
internal fun ThemePreview(palette: NocturnePalette, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(cardShape(14))
            .background(
                Brush.verticalGradient(
                    listOf(palette.background, palette.backgroundGlow, palette.background)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(palette.accent, palette.accent2)))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(cardShape(10))
                    .background(palette.panel)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(12.dp)
                    .clip(cardShape(10))
                    .background(palette.panelHigh)
            )
        }
    }
}
