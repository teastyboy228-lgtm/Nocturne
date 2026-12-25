package com.shadow.nocturne

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors

/** Пояснение к настройке: короткая строка, подробности открываются по «Подробнее». */
@Composable
internal fun Hint(short: String, details: String) {
    var open by rememberSaveable { mutableStateOf(false) }

    Column {
        Text(if (open) "$short $details" else short, color = NocturneColors.SecondaryText, fontSize = 12.sp)
        Text(
            if (open) "Свернуть" else "Подробнее",
            color = NocturneColors.Purple,
            fontSize = 12.sp,
            modifier = Modifier.clickable { open = !open }.padding(vertical = 6.dp)
        )
    }
}
