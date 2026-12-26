package com.shadow.nocturne

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.OpacityElement
import com.shadow.nocturne.ui.theme.cardShape
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp

@Composable
internal fun TransparencyCategory() {
    val context = LocalContext.current
    val maxTransparency = 1f - NocturneThemeState.MIN_PANEL_OPACITY
    var expanded by remember { mutableStateOf(OpacityElement.entries.any { NocturneThemeState.hasOwnOpacity(it) }) }

    Text(
        text = "Чем выше значение, тем прозрачнее элемент. Лучше всего видно с фоновой картинкой или градиентами. Диалоги, меню и шторки остаются сплошными.",
        color = NocturneColors.SecondaryText,
        fontSize = 12.sp,
        lineHeight = 16.sp,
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
            .clip(cardShape(14))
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
                    .clip(cardShape(14))
                    .background(NocturneColors.PanelRaised)
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(element.title, color = NocturneColors.MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(element.hint, color = NocturneColors.SecondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    if (own) {
                        Text(
                            text = "Общая",
                            color = NocturneColors.SecondaryText,
                            fontSize = 12.sp,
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
