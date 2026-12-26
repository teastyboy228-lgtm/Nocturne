@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.shadow.nocturne

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.launch

/** Правая полоса быстрого перехода по буквам: «#» для цифр и знаков, русский и английский алфавит. */
@Composable
internal fun AlphabetRail(
    available: Set<Char>,
    language: String,
    onLanguageChange: (String) -> Unit,
    onLetter: (Char) -> Unit
) {
    val alphabet = if (language == "RU") "АБВГДЕЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ" else "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    val letters = remember(language) { "#$alphabet".toList() }

    Column(
        modifier = Modifier
            .width(30.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        Text(
            language,
            color = Purple,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clickable { Haptics.tick(); onLanguageChange(if (language == "RU") "EN" else "RU") }
                .padding(bottom = 3.dp, top = 1.dp)
        )

        letters.forEach { letter ->
            val enabled = letter in available

            Text(
                letter.toString(),
                color = if (enabled) MainText else SecondaryText.copy(alpha = 0.25f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = if (enabled) FontWeight.Medium else FontWeight.Normal,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled) { Haptics.tick(); onLetter(letter) }
                    .padding(vertical = 1.5.dp)
            )
        }
    }
}

@Composable
internal fun BoxScope.ListFabs(listState: LazyListState, currentIndex: Int?) {
    val scope = rememberCoroutineScope()
    val showUp by remember { derivedStateOf { listState.firstVisibleItemIndex > 15 } }
    val showLocate by remember(currentIndex) {
        derivedStateOf {
            currentIndex != null && listState.layoutInfo.visibleItemsInfo.none { it.index == currentIndex }
        }
    }

    Column(
        // Слева кнопки закрывают только обложки: названия, «сердце» и меню остаются доступны.
        modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (showLocate && currentIndex != null) {
            FabButton(Icons.Default.MyLocation, "Показать играющий трек") {
                Haptics.click()
                scope.launch { listState.scrollToItem(currentIndex) }
            }
        }

        if (showUp) {
            FabButton(Icons.Default.KeyboardArrowUp, "Наверх") {
                Haptics.click()
                scope.launch { listState.scrollToItem(0) }
            }
        }
    }
}

@Composable
private fun FabButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(NocturneColors.PanelRaised)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = Purple, modifier = Modifier.size(22.dp))
    }
}

// ---------- Фильтры ----------
