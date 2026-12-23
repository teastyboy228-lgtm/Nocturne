package com.shadow.nocturne

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.softAccentBrush

/** Полоса быстрых периодов: 24 часа, 3 дня, 7 дней, 30 дней, всё время и «Свой период». */
@Composable
internal fun RecentFilterBar(
    selected: RecentWindow,
    onSelect: (RecentWindow) -> Unit,
    onCustom: () -> Unit
) {
    val isPreset = selected in RecentWindow.PRESETS

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        RecentChip(
            text = "24 часа",
            active = selected == RecentWindow.PRESETS[0],
            onClick = { onSelect(RecentWindow.PRESETS[0]) }
        )
        RecentChip(
            text = "3 дня",
            active = selected == RecentWindow.PRESETS[1],
            onClick = { onSelect(RecentWindow.PRESETS[1]) }
        )
        RecentChip(
            text = "7 дней",
            active = selected == RecentWindow.PRESETS[2],
            onClick = { onSelect(RecentWindow.PRESETS[2]) }
        )
        RecentChip(
            text = "30 дней",
            active = selected == RecentWindow.PRESETS[3],
            onClick = { onSelect(RecentWindow.PRESETS[3]) }
        )
        RecentChip(
            text = "Всё время",
            active = selected.isAll,
            onClick = { onSelect(RecentWindow.ALL) }
        )
        RecentChip(
            text = if (isPreset) "Свой период…" else "Свой: ${selected.label()}",
            active = !isPreset,
            onClick = onCustom
        )
    }
}

@Composable
private fun RecentChip(text: String, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)

    Box(
        modifier = Modifier
            .clip(shape)
            .then(
                if (active) Modifier.background(softAccentBrush())
                else Modifier.background(NocturneColors.PanelRaised)
            )
            .border(1.dp, if (active) Purple else NocturneColors.Outline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (active) Purple else SecondaryText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/** Точная настройка периода: число и единица (часы, дни, недели, месяцы). */
@Composable
internal fun RecentCustomDialog(
    initial: RecentWindow,
    onDismiss: () -> Unit,
    onApply: (RecentWindow) -> Unit
) {
    var valueText by remember { mutableStateOf(if (initial.isAll) "" else initial.value.toString()) }
    var unit by remember { mutableStateOf(if (initial.isAll) RecentUnit.DAYS else initial.unit) }
    val parsed = RecentWindow.of(valueText, unit)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NocturneColors.PanelRaisedSolid,
        title = { Text("Свой период", color = MainText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Показать треки, добавленные за последние:", color = SecondaryText, fontSize = 13.sp)

                OutlinedTextField(
                    value = valueText,
                    onValueChange = { text -> valueText = text.filter { it.isDigit() }.take(3) },
                    singleLine = true,
                    isError = valueText.isNotEmpty() && parsed == null,
                    colors = appTextFieldColors(),
                    placeholder = { Text("Число от 1 до ${RecentWindow.MAX_VALUE}") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecentChip("Часы", unit == RecentUnit.HOURS) { unit = RecentUnit.HOURS }
                    RecentChip("Дни", unit == RecentUnit.DAYS) { unit = RecentUnit.DAYS }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecentChip("Недели", unit == RecentUnit.WEEKS) { unit = RecentUnit.WEEKS }
                    RecentChip("Месяцы", unit == RecentUnit.MONTHS) { unit = RecentUnit.MONTHS }
                }

                parsed?.let {
                    Text(it.subtitle().replaceFirstChar { c -> c.uppercase() }, color = Purple, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null,
                onClick = { parsed?.let(onApply) }
            ) { Text("Применить", color = if (parsed != null) Purple else SecondaryText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена", color = SecondaryText) }
        }
    )
}
