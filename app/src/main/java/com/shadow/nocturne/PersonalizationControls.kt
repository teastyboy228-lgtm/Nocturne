package com.shadow.nocturne

import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.DayPhase
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.cardShape
import com.shadow.nocturne.ui.theme.softAccentBrush

internal fun closestIndex(values: List<Float>, current: Float): Int {
    return values.indices.minByOrNull { kotlin.math.abs(values[it] - current) } ?: 0
}

@Composable
internal fun CaptionedChoice(caption: String, options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(14))
            .background(NocturneColors.PanelRaised)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = caption.lowercase().replaceFirstChar { it.uppercase() },
            color = NocturneColors.MainText,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        MiniSegments(options = options, selectedIndex = selectedIndex, onSelect = onSelect)
    }
}

@Composable
internal fun MarketToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(14))
            .background(NocturneColors.PanelRaised)
            .clickable { onChange(!checked) }
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = NocturneColors.MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium)

            if (subtitle.isNotBlank()) {
                Text(subtitle, color = NocturneColors.SecondaryText, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }

        AppSwitch(checked = checked, onCheckedChange = onChange)
    }
}

/** Строка «подпись + ползунок» для трёх ползунков цвета: занимает одну строку вместо двух. */
@Composable
internal fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = NocturneColors.SecondaryText, fontSize = 12.sp, modifier = Modifier.width(96.dp))
        CompactSlider(value = value, onChange = onChange, range = range, modifier = Modifier.weight(1f))
    }
}

/** Ряд «− время +» для границ дня и ночи в расписании автотемы. Шаг — полчаса. */
@Composable
internal fun TimeStepper(label: String, minutes: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = NocturneColors.MainText, fontSize = 14.sp, modifier = Modifier.weight(1f))

        listOf(Icons.Default.Remove to -30, null to 0, Icons.Default.Add to 30).forEach { (sign, step) ->
            if (sign == null) {
                Text(
                    text = DayPhase.label(minutes),
                    color = NocturneColors.Purple,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(64.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            } else {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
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

/** Выбор из нескольких вариантов в одну прокручиваемую строку: подписи длиннее, чем помещаются в сегменты. */
@Composable
internal fun ChipChoice(caption: String, options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(14))
            .background(NocturneColors.PanelRaised)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = caption,
            color = NocturneColors.MainText,
            fontSize = 14.sp,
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
                    fontSize = 14.sp,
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
