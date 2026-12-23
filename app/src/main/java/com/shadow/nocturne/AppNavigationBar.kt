package com.shadow.nocturne

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.OpacityElement
import com.shadow.nocturne.ui.theme.NocturneThemeState

private val NavigationTabs = listOf("Главная", "Библиотека", "Папки", "Настройки")

// Панель навигации: плоская, без «таблетки» и рамки. Выбранный раздел отмечен только цветом,
// от содержимого панель отделяет тонкая линия.
@Composable
internal fun AppNavigationBar(vm: NocturneViewModel) {

    val onTop = NocturneThemeState.navigationOnTop
    val divider = NocturneColors.overlay(0.07f)

    with<NocturneViewModel, Unit>(vm) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(NocturneColors.background(OpacityElement.Navigation))
        ) {
            if (!onTop) HorizontalDivider(thickness = 1.dp, color = divider)

            Row(modifier = Modifier.fillMaxWidth()) {
                NavigationTabs.forEach { label ->
                    val selected = selectedTab == label
                    val tint = if (selected) Purple else SecondaryText

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { openTab(label) }
                            .padding(top = 8.dp, bottom = 7.dp)
                    ) {
                        Icon(
                            imageVector = when (label) {
                                "Главная" -> Icons.Outlined.Home
                                "Библиотека" -> Icons.Outlined.MusicNote
                                "Папки" -> Icons.Outlined.Folder
                                else -> Icons.Outlined.Settings
                            },
                            contentDescription = label,
                            tint = tint,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = label,
                            color = tint,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }

            if (onTop) HorizontalDivider(thickness = 1.dp, color = divider)
        }
    }
}
