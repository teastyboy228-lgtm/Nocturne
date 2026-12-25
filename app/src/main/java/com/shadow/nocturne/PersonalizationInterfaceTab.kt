package com.shadow.nocturne

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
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
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.cardShape
import androidx.compose.foundation.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.shadow.nocturne.ui.theme.HomeLayout
import com.shadow.nocturne.ui.theme.HomeSection
import com.shadow.nocturne.ui.theme.WidgetLook
import com.shadow.nocturne.ui.theme.WidgetSource

/** Конструктор главной: порядок и видимость разделов на вкладках «Обзор» и «Микс». */
@Composable
internal fun HomeCategory() {
    val context = LocalContext.current

    MarketToggleRow(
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

@Composable
internal fun InterfaceCategory() {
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

    MarketToggleRow(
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
        MarketToggleRow(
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
