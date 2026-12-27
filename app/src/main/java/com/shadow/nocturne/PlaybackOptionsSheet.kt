package com.shadow.nocturne

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.cardShape

/**
 * Параметры воспроизведения одной шторкой: скорость, таймер сна, пропуск тишины, эквалайзер.
 * Открывается из меню «⋮» в плеере (`NocturneViewModel.showPlaybackOptions`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaybackOptionsSheet(vm: NocturneViewModel) {
    if (!vm.showPlaybackOptions) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Сохраняет значения и просит сервис применить их к плееру.
    fun commit() {
        PlaybackOptions.save(vm.context)
        vm.nocturnePlayer.applyPlaybackOptions()
    }

    // Подпись «осталось N мин» обновляется раз в 15 секунд, пока таймер идёт.
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    LaunchedEffect(PlaybackOptions.sleepEndsAt) {
        while (PlaybackOptions.sleepEndsAt > 0L) {
            now = SystemClock.elapsedRealtime()
            kotlinx.coroutines.delay(15_000L)
        }
    }

    var customSleep by remember { mutableStateOf(false) }

    if (customSleep) {
        SleepTimeDialog(onDismiss = { customSleep = false }) { minutes ->
            customSleep = false
            now = SystemClock.elapsedRealtime()
            vm.nocturnePlayer.setSleepTimer(minutes)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { vm.showPlaybackOptions = false },
        sheetState = sheetState,
        containerColor = NocturneColors.PanelRaisedSolid,
        dragHandle = { BottomSheetDefaults.DragHandle(color = SecondaryText.copy(alpha = 0.5f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .steadySheetScroll()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // ---- Скорость ----
            OptionsSection(title = "Скорость", value = formatSpeed(PlaybackOptions.speed)) {
                ChipRow {
                    PlaybackOptions.SPEEDS.forEach { speed ->
                        OptionChip(
                            label = formatSpeed(speed),
                            selected = PlaybackOptions.speed == speed
                        ) {
                            PlaybackOptions.speed = speed
                            commit()
                        }
                    }
                }
            }

            // ---- Таймер сна ----
            val sleepActive = PlaybackOptions.sleepEndsAt > 0L || PlaybackOptions.sleepAfterTrack

            OptionsSection(
                title = "Таймер сна",
                value = when {
                    PlaybackOptions.sleepAfterTrack -> "после песни"
                    PlaybackOptions.sleepEndsAt > 0L ->
                        formatSleepLeft(PlaybackOptions.sleepEndsAt - now)
                    else -> "выкл."
                }
            ) {
                ChipRow {
                    OptionChip(label = "Выкл.", selected = !sleepActive) {
                        vm.nocturnePlayer.setSleepTimer(0)
                    }
                    PlaybackOptions.SLEEP_MINUTES.forEach { minutes ->
                        OptionChip(label = "$minutes мин", selected = false) {
                            now = SystemClock.elapsedRealtime()
                            vm.nocturnePlayer.setSleepTimer(minutes)
                        }
                    }
                    OptionChip(label = "Своё время", selected = false) { customSleep = true }
                    OptionChip(
                        label = "До конца песни",
                        selected = PlaybackOptions.sleepAfterTrack
                    ) {
                        vm.nocturnePlayer.setSleepTimer(PlaybackService.SLEEP_AFTER_TRACK)
                    }
                }
            }

            // ---- Оценка ----
            ABRepeat.player()?.currentMediaItem?.mediaId?.toLongOrNull()?.let { trackId ->
                OptionsSection(title = "Оценка трека", value = "") { RatingStars(trackId) }
            }

            // ---- Повтор A-B ----
            OptionsSection(
                title = "Повтор A-B",
                value = listOfNotNull(ABRepeat.a, ABRepeat.b)
                    .joinToString(" – ") { formatDuration(it.toLong()) }
                    .ifEmpty { "выкл." }
            ) {
                ChipRow {
                    OptionChip(label = "Точка A", selected = ABRepeat.a != null) {
                        if (ABRepeat.a == null) ABRepeat.mark()
                    }
                    OptionChip(label = "Точка B", selected = ABRepeat.active) {
                        if (ABRepeat.a != null) ABRepeat.mark()
                    }
                    OptionChip(label = "Сброс", selected = false) { ABRepeat.clear() }
                }
            }

            // ---- Переключатели одной карточкой ----
            OptionsCard {
            // ---- Наушники ----
            val context = androidx.compose.ui.platform.LocalContext.current
            // ---- Пропуск тишины ----
            ToggleRow(
                title = "Пропускать тишину",
                checked = PlaybackOptions.skipSilence
            ) {
                PlaybackOptions.skipSilence = it
                commit()
            }

            // ---- Эквалайзер ----
            ToggleRow(
                title = "Эквалайзер",
                checked = PlaybackOptions.eqEnabled
            ) {
                PlaybackOptions.eqEnabled = it
                commit()
            }

            // Настройка эквалайзера — на отдельном экране, здесь только быстрый вход.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape(14))
                    .background(NocturneColors.overlay(0.06f))
                    .clickable {
                        vm.showPlaybackOptions = false
                        vm.showEqualizer = true
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Настроить эквалайзер",
                    color = NocturneColors.MainText,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (PlaybackOptions.eqPreset == EQ_CUSTOM) "Свой" else EQ_PRESETS[PlaybackOptions.eqPreset].title,
                    color = NocturneColors.SecondaryText,
                    fontSize = 12.sp
                )
            }
            }
        }
    }
}

@Composable
private fun OptionsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(18))
            .background(NocturneColors.overlay(0.04f))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) { content() }
}

@Composable
private fun OptionsSection(title: String, value: String, content: @Composable () -> Unit) {
    OptionsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = MainText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(text = value, color = SecondaryText, fontSize = 14.sp)
        }
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    // Перенос вместо прокрутки вбок: все варианты видны сразу.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
    }
}

@Composable
private fun OptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = cardShape(10)

    Text(
        text = label,
        color = if (selected) Purple else MainText,
        fontSize = 14.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) NocturneColors.PurpleSoft else NocturneColors.overlay(0.06f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    )
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = MainText,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        AppSwitch(checked = checked, onCheckedChange = onChange)
    }
}
