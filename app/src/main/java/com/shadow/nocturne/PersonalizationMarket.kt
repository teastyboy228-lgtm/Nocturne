package com.shadow.nocturne

import androidx.compose.material.icons.filled.Add
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.UiExtras
import com.shadow.nocturne.ui.theme.cardShape
import com.shadow.nocturne.ui.theme.softAccentBrush
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp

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
            .clip(cardShape(14))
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
                fontSize = 20.sp,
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
                fontSize = 14.sp,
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
                Text("Сохранить оформление", color = NocturneColors.Purple, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
        title = { Text(title, color = NocturneColors.MainText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    singleLine = true,
                    placeholder = { Text("Например, «Ночь»") },
                    colors = appTextFieldColors()
                )

                Text(hint, color = NocturneColors.SecondaryText, fontSize = 12.sp, lineHeight = 16.sp)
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
        title = { Text("Профиль", color = NocturneColors.MainText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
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
