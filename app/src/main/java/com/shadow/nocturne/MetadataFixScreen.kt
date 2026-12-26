package com.shadow.nocturne

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import kotlinx.coroutines.launch
import com.shadow.nocturne.ui.theme.cardShape

private enum class MetaFilter(val title: String) {
    All("Все"),
    Sure("Уверенные"),
    Check("Проверить")
}

/**
 * Экран «Заполнить метаданные»: показывает, что можно заполнить или исправить локально
 * (по имени файла, названию и папкам), и применяет только отмеченное. Теги файлов не меняются.
 */
@Composable
internal fun MetadataFixOverlay(vm: NocturneViewModel) {
    if (!vm.showMetadataFix) return

    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf(MetaFilter.All) }
    var busy by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val suggestions = vm.metadataSuggestions

    // Сканирование при первом открытии; выбраны уверенные предложения.
    LaunchedEffect(Unit) {
        if (vm.metadataSuggestions == null) vm.scanMetadata()

        selected = vm.metadataSuggestions.orEmpty().filter { it.confidence == Confidence.HIGH }.mapTo(HashSet()) { it.id }
    }

    val visible = remember(suggestions, filter) {
        suggestions.orEmpty().filter {
            when (filter) {
                MetaFilter.All -> true
                MetaFilter.Sure -> it.confidence == Confidence.HIGH
                MetaFilter.Check -> it.confidence == Confidence.MEDIUM
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(NocturneColors.PanelRaised)
                    .clickable { vm.showMetadataFix = false },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад", tint = MainText)
            }

            Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                Text("Метаданные", color = MainText, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = when {
                        suggestions == null -> "Анализирую библиотеку…"
                        suggestions.isEmpty() -> "Всё заполнено, предложений нет"
                        else -> "Предложений: ${suggestions.size} · отмечено: ${selected.size}"
                    },
                    color = SecondaryText,
                    fontSize = 12.sp
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetaFilter.values().forEach { item ->
                val on = item == filter

                Text(
                    text = item.title,
                    color = if (on) Purple else MainText,
                    fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (on) Purple.copy(alpha = 0.2f) else NocturneColors.PanelRaised)
                        .clickable { filter = item }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetaAction("Выбрать видимые", Modifier.weight(1f)) { selected = selected + visible.map { it.id } }
            MetaAction("Снять выбор", Modifier.weight(1f)) { selected = selected - visible.map { it.id }.toSet() }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(items = visible, key = { it.id }) { suggestion ->
                val on = suggestion.id in selected

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape(14))
                        .background(NocturneColors.PanelRaised)
                        .clickable { selected = if (on) selected - suggestion.id else selected + suggestion.id }
                        .padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (on) Purple else NocturneColors.overlay(0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (on) Icon(Icons.Default.Check, null, tint = NocturneColors.Background, modifier = Modifier.size(15.dp))
                    }

                    Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(
                            text = suggestion.fileName.ifBlank { "Без имени файла" },
                            color = SecondaryText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        suggestion.changes.forEach { change ->
                            Text(
                                text = "${change.field.label}: ${change.old.ifBlank { "—" }} → ${change.new}",
                                color = MainText,
                                fontSize = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }

                        Text(
                            text = suggestion.reason + if (suggestion.confidence == Confidence.MEDIUM) " · проверьте" else "",
                            color = if (suggestion.confidence == Confidence.MEDIUM) Purple else SecondaryText,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (vm.metadataOverrides.isNotEmpty()) {
                MetaAction("Отменить исправления", Modifier.weight(1f)) {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            vm.resetMetadataOverrides()
                            selected = vm.metadataSuggestions.orEmpty().filter { it.confidence == Confidence.HIGH }.mapTo(HashSet()) { it.id }
                            busy = false
                        }
                    }
                }
            }

            Text(
                text = if (busy) "Применяю…" else "Применить (${selected.size})",
                color = NocturneColors.Background,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .clip(cardShape(14))
                    .background(if (selected.isEmpty()) NocturneColors.overlay(0.2f) else Purple)
                    .clickable(enabled = selected.isNotEmpty() && !busy) {
                        busy = true
                        scope.launch {
                            vm.applyMetadataSuggestions(suggestions.orEmpty().filter { it.id in selected })
                            selected = emptySet()
                            busy = false
                        }
                    }
                    .padding(vertical = 12.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }

        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun MetaAction(label: String, modifier: Modifier, onClick: () -> Unit) {
    Text(
        text = label,
        color = MainText,
        fontSize = 14.sp,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier
            .clip(cardShape(14))
            .background(NocturneColors.PanelRaised)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp)
    )
}
