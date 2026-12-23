package com.shadow.nocturne

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.cardShape

/**
 * Настройки кроссфейда, выравнивания громкости (ReplayGain) и тактильного отклика. Используются на экране
 * настроек. Изменения сразу сохраняются и отправляются сервису воспроизведения.
 */

private fun commitPlayback(vm: NocturneViewModel) {
    PlaybackOptions.save(vm.context)
    vm.nocturnePlayer.applyPlaybackOptions()
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(18))
            .background(NocturneColors.PanelRaised)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
private fun ToggleRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium)

            if (subtitle != null) Text(subtitle, color = SecondaryText, fontSize = 11.sp)
        }

        AppSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
    onDone: () -> Unit
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(valueText, color = SecondaryText, fontSize = 12.sp)
        }

        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onDone,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = Purple,
                activeTrackColor = Purple,
                inactiveTrackColor = NocturneColors.overlay(0.12f)
            )
        )
    }
}

@Composable
internal fun CrossfadeSettings(vm: NocturneViewModel) {
    SettingsCard {
        ToggleRow(
            title = "Кроссфейд",
            subtitle = "Конец одного трека плавно переходит в начало следующего",
            checked = PlaybackOptions.crossfadeEnabled,
            onChange = {
                Haptics.click()
                PlaybackOptions.crossfadeEnabled = it
                commitPlayback(vm)
            }
        )

        if (PlaybackOptions.crossfadeEnabled) {
            SliderRow(
                title = "Длина перехода",
                valueText = "${PlaybackOptions.crossfadeSeconds.toInt()} с",
                value = PlaybackOptions.crossfadeSeconds,
                range = CrossfadeMath.MIN_SECONDS..CrossfadeMath.MAX_SECONDS,
                steps = (CrossfadeMath.MAX_SECONDS - CrossfadeMath.MIN_SECONDS).toInt() - 1,
                onChange = { PlaybackOptions.crossfadeSeconds = it },
                onDone = { commitPlayback(vm) }
            )

            ToggleRow(
                title = "Не смешивать треки одного альбома",
                subtitle = "Альбомы без пауз (концертные, сборники миксов) остаются цельными",
                checked = PlaybackOptions.crossfadeSkipSameAlbum,
                onChange = {
                    Haptics.click()
                    PlaybackOptions.crossfadeSkipSameAlbum = it
                    commitPlayback(vm)
                }
            )

            Text(
                "Не действует при повторе одного трека, при остановке после трека и на последнем треке очереди. " +
                    "При ручном переключении переход обычный.",
                color = SecondaryText, fontSize = 11.sp
            )
        }
    }
}

@Composable
internal fun ReplayGainSettings(vm: NocturneViewModel) {
    SettingsCard {
        Text("Выравнивание громкости", color = MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(
            "Тихие и громкие треки звучат с одинаковой громкостью. Используются теги ReplayGain из файлов, " +
                "а для остальных громкость измеряется приложением.",
            color = SecondaryText, fontSize = 11.sp
        )

        SegmentedChoice(
            options = listOf("Выкл", "По трекам", "По альбомам"),
            selectedIndex = PlaybackOptions.rgMode,
            onSelect = {
                Haptics.tick()
                PlaybackOptions.rgMode = it
                commitPlayback(vm)
            }
        )

        if (PlaybackOptions.rgMode != PlaybackOptions.RG_OFF) {
            if (PlaybackOptions.rgMode == PlaybackOptions.RG_ALBUM) {
                Text(
                    "По альбомам сохраняется разница в громкости между треками одного альбома. " +
                        "Для альбомов без тегов используется усиление трека, пока не проанализирована вся библиотека.",
                    color = SecondaryText, fontSize = 11.sp
                )
            }

            SliderRow(
                title = "Общая поправка",
                valueText = ReplayGainMath.formatDb(PlaybackOptions.rgPreampDb),
                value = PlaybackOptions.rgPreampDb,
                range = -6f..6f,
                steps = 11,
                onChange = { PlaybackOptions.rgPreampDb = it },
                onDone = { commitPlayback(vm) }
            )

            SliderRow(
                title = "Для треков без данных",
                valueText = ReplayGainMath.formatDb(PlaybackOptions.rgFallbackDb),
                value = PlaybackOptions.rgFallbackDb,
                range = -12f..0f,
                steps = 11,
                onChange = { PlaybackOptions.rgFallbackDb = it },
                onDone = { commitPlayback(vm) }
            )

            ToggleRow(
                title = "Защита от перегрузки",
                subtitle = "Не усиливать трек выше уровня, при котором пик достигнет предела",
                checked = PlaybackOptions.rgPreventClip,
                onChange = {
                    Haptics.click()
                    PlaybackOptions.rgPreventClip = it
                    commitPlayback(vm)
                }
            )

            ToggleRow(
                title = "Измерять громкость при воспроизведении",
                subtitle = "Для треков без тегов: играющий и два следующих измеряются автоматически",
                checked = PlaybackOptions.rgAutoAnalyze,
                onChange = {
                    Haptics.click()
                    PlaybackOptions.rgAutoAnalyze = it
                    commitPlayback(vm)
                }
            )

            ToggleRow(
                title = "Точный анализ",
                subtitle = "Измерять трек целиком (медленнее); иначе фрагмент около 45 секунд",
                checked = PlaybackOptions.rgAnalyzeFull,
                onChange = {
                    Haptics.click()
                    PlaybackOptions.rgAnalyzeFull = it
                    commitPlayback(vm)
                }
            )

            Text(
                "Данные о громкости: ${ReplayGainEngine.knownCount} из ${vm.audioTracks.size} треков. " +
                    "Измерить всю библиотеку сразу можно в разделе «Управление библиотекой».",
                color = SecondaryText, fontSize = 11.sp
            )
        }
    }
}

/**
 * Профили звука по выходу: у динамика, наушников и каждого Bluetooth-устройства свои эквалайзер,
 * эффекты, выравнивание громкости и кроссфейд. См. [OutputProfiles].
 */
@Composable
internal fun OutputProfilesSettings(vm: NocturneViewModel) {
    SettingsCard {
        ToggleRow(
            title = "Свой звук для каждого выхода",
            subtitle = OutputProfiles.statusLine(),
            checked = OutputProfiles.enabled,
            onChange = {
                Haptics.click()
                OutputProfiles.setEnabled(vm.context, it)
            }
        )

        if (!OutputProfiles.enabled) {
            Text(
                "Эквалайзер, громкость треков и кроссфейд сейчас общие. Включите режим: настройки, которые вы меняете, " +
                    "будут запоминаться за выходом, на который идёт звук (динамик, наушники, Bluetooth-колонка), " +
                    "и подставляться, когда он снова подключится.",
                color = SecondaryText, fontSize = 11.sp
            )
        } else {
            val keys = OutputProfiles.profiles.keys.sortedWith(compareBy({ it != OutputProfiles.route.key }, { OutputProfiles.titleOf(it) }))

            keys.forEach { key ->
                val snapshot = OutputProfiles.profiles[key] ?: return@forEach
                val current = key == OutputProfiles.route.key

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape(12))
                        .background(if (current) NocturneColors.PurpleSoft else NocturneColors.overlay(0.05f))
                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = OutputProfiles.titleOf(key) + if (current) " · сейчас" else "",
                            color = if (current) NocturneColors.Purple else MainText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = snapshot.summary { index -> if (index == EQ_CUSTOM) "свой" else EQ_PRESETS.getOrNull(index)?.title ?: "—" },
                            color = SecondaryText,
                            fontSize = 11.sp,
                            lineHeight = 14.sp
                        )
                    }

                    Text(
                        text = "Сбросить",
                        color = SecondaryText,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(cardShape(10))
                            .clickable { Haptics.click(); OutputProfiles.remove(vm.context, key) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            if (OutputProfiles.profiles.size > 1) {
                Text(
                    text = "Скопировать настройки этого выхода на все остальные",
                    color = NocturneColors.Purple,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(cardShape(10))
                        .clickable { Haptics.click(); OutputProfiles.copyCurrentToAll(vm.context) }
                        .padding(vertical = 6.dp)
                )
            }

            Text(
                "Правки эквалайзера, громкости и кроссфейда относятся к выходу «${OutputProfiles.route.title}». " +
                    "Скорость, пропуск тишины и таймер сна общие. Новый выход начинает с текущих настроек. " +
                    "«Сбросить» возвращает выход к текущим общим настройкам.",
                color = SecondaryText, fontSize = 11.sp
            )
        }
    }
}

@Composable
internal fun HapticsSettings(vm: NocturneViewModel) {
    SettingsCard {
        ToggleRow(
            title = "Тактильный отклик",
            subtitle = "Лёгкая вибрация при нажатиях, выборе треков и прокрутке по буквам",
            checked = Haptics.enabled,
            onChange = {
                Haptics.enabled = it
                Haptics.save(vm.context)

                if (it) Haptics.click()
            }
        )

        if (Haptics.enabled) {
            Text("Сила отклика", color = MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            SegmentedChoice(
                options = listOf("Слабая", "Средняя", "Сильная"),
                selectedIndex = Haptics.strength,
                onSelect = {
                    Haptics.strength = it
                    Haptics.save(vm.context)
                    Haptics.perform(HapticKind.CLICK)
                }
            )

            Spacer(Modifier.height(0.dp))
            Text(
                "Отклик подчиняется системной настройке «Вибрация при касании».",
                color = SecondaryText, fontSize = 11.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}
