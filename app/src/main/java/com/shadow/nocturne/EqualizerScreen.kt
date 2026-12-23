package com.shadow.nocturne

import androidx.compose.material.icons.filled.Star
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.cardShape

/**
 * Отдельный экран эквалайзера (открывается из шторки параметров воспроизведения; включается там же).
 * Пресеты, пять ползунков частот, график кривой, бас, объём и усиление громкости.
 * Любая правка включает эквалайзер; правка пресета копирует его в «Свой», чтобы пресеты не менялись.
 */
@Composable
internal fun EqualizerScreen(vm: NocturneViewModel, modifier: Modifier = Modifier) {
    val lastSent = remember { longArrayOf(0L) }

    // Сохраняет и просит сервис применить значения. Во время перетаскивания — не чаще раза в 80 мс.
    fun commit(force: Boolean) {
        val now = SystemClock.elapsedRealtime()

        if (force || now - lastSent[0] >= 80L) {
            lastSent[0] = now
            PlaybackOptions.save(vm.context)
            vm.nocturnePlayer.applyPlaybackOptions()
        }
    }

    fun enableIfNeeded() {
        if (!PlaybackOptions.eqEnabled) PlaybackOptions.eqEnabled = true
    }

    val curve = eqEffectiveCurve(PlaybackOptions.eqPreset, PlaybackOptions.eqCustom)
    val maxLevel = PlaybackOptions.eqMaxLevel
    val freqs = PlaybackOptions.eqBandFreqs.takeIf { it.size == curve.size } ?: EQ_DEFAULT_FREQS
    val dimmed = if (PlaybackOptions.eqEnabled) 1f else 0.45f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(modifier)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(NocturneColors.PanelRaised)
                    .clickable { vm.showEqualizer = false },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Назад",
                    tint = NocturneColors.MainText
                )
            }

            Text(
                text = "Эквалайзер",
                color = NocturneColors.MainText,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp)
            )

            AppSwitch(
                checked = PlaybackOptions.eqEnabled,
                onCheckedChange = {
                    PlaybackOptions.eqEnabled = it
                    commit(force = true)
                }
            )
        }

        // ---- График кривой ----
        EqCurveGraph(
            curve = curve,
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(cardShape(18))
                .background(NocturneColors.PanelRaised),
            alpha = dimmed
        )

        // ---- Пресеты: разделы, избранное, свои ----
        EqPresetSection(
            onApply = { enableIfNeeded(); commit(force = true) },
            onPresetsChanged = { PlaybackOptions.save(vm.context) }
        )

        // Сравнение: пока кнопка зажата, звук идёт без обработки.
        Text(
            text = "Удерживайте, чтобы услышать без эквалайзера",
            color = NocturneColors.MainText,
            fontSize = 13.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape(14))
                .background(NocturneColors.PanelRaised)
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        if (PlaybackOptions.eqEnabled) {
                            PlaybackOptions.eqEnabled = false
                            commit(force = true)
                            tryAwaitRelease()
                            PlaybackOptions.eqEnabled = true
                            commit(force = true)
                        } else {
                            tryAwaitRelease()
                        }
                    })
                }
                .padding(vertical = 13.dp)
        )

        // ---- Ползунки частот ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape(18))
                .background(NocturneColors.PanelRaised)
                .padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            curve.forEachIndexed { band, gain ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = formatGainDb(gain, maxLevel),
                        color = NocturneColors.SecondaryText,
                        fontSize = 10.sp
                    )

                    EqBandSlider(
                        value = gain,
                        alpha = dimmed,
                        onChange = { newValue ->
                            // Правка пресета превращает его в «Свой» с теми же уровнями.
                            if (PlaybackOptions.eqPreset != EQ_CUSTOM) {
                                PlaybackOptions.eqCustom = curve.toList()
                                PlaybackOptions.eqPreset = EQ_CUSTOM
                            }

                            PlaybackOptions.eqCustom = PlaybackOptions.eqCustom
                                .toMutableList()
                                .also { it[band] = newValue }
                            enableIfNeeded()
                            commit(force = false)
                        },
                        onFinished = { commit(force = true) },
                        modifier = Modifier
                            .padding(vertical = 8.dp)
                            .size(width = 44.dp, height = 190.dp)
                    )

                    Text(
                        text = formatFrequency(freqs[band]),
                        color = NocturneColors.MainText,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // ---- Дополнительные эффекты ----
        EqEffectSlider("Бас", PlaybackOptions.bassBoost / 10, PlaybackOptions.bassBoost.toFloat(), 1000f, "%") {
            PlaybackOptions.bassBoost = it.toInt()
            enableIfNeeded()
            commit(force = false)
        }

        EqEffectSlider("Объёмный звук", PlaybackOptions.virtualizer / 10, PlaybackOptions.virtualizer.toFloat(), 1000f, "%") {
            PlaybackOptions.virtualizer = it.toInt()
            enableIfNeeded()
            commit(force = false)
        }

        EqEffectSlider("Усиление громкости", PlaybackOptions.loudness / 100, PlaybackOptions.loudness.toFloat(), 1000f, " дБ") {
            PlaybackOptions.loudness = it.toInt()
            enableIfNeeded()
            commit(force = false)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape(18))
                .background(NocturneColors.PanelRaised)
                .clickable {
                    PlaybackOptions.eqPreset = 0
                    PlaybackOptions.eqCustom = List(EQ_DEFAULT_FREQS.size) { 0f }
                    PlaybackOptions.bassBoost = 0
                    PlaybackOptions.virtualizer = 0
                    PlaybackOptions.loudness = 0
                    commit(force = true)
                }
                .padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Сбросить всё",
                color = NocturneColors.MainText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(Modifier.height(12.dp))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun EqChip(label: String, selected: Boolean, onLongClick: (() -> Unit)? = null, starred: Boolean = false, onClick: () -> Unit) {
    val color = if (selected) NocturneColors.Purple else NocturneColors.MainText

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) NocturneColors.Purple.copy(alpha = 0.22f) else NocturneColors.PanelRaised)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (starred) Icon(Icons.Default.Star, contentDescription = "В избранном", tint = color, modifier = Modifier.padding(end = 4.dp).size(14.dp))
        Text(label, color = color, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun EqEffectSlider(
    title: String,
    shown: Int,
    value: Float,
    max: Float,
    unit: String,
    onChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(18))
            .background(NocturneColors.PanelRaised)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                color = NocturneColors.MainText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Text(text = "$shown$unit", color = NocturneColors.SecondaryText, fontSize = 12.sp)
        }

        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..max,
            colors = SliderDefaults.colors(
                thumbColor = Purple,
                activeTrackColor = Purple,
                inactiveTrackColor = NocturneColors.overlay(0.12f)
            )
        )
    }
}

/** Плавная кривая усиления: рисуется один раз на изменение значений. */
@Composable
private fun EqCurveGraph(curve: FloatArray, modifier: Modifier, alpha: Float) {
    val accent = Purple
    val grid = NocturneColors.overlay(0.12f)

    Canvas(modifier = modifier) {
        val pad = 14.dp.toPx()
        val width = size.width - pad * 2
        val height = size.height - pad * 2
        val mid = pad + height / 2f

        drawLine(grid, Offset(pad, mid), Offset(pad + width, mid), strokeWidth = 1.dp.toPx())

        val path = Path()
        val steps = 48

        for (step in 0..steps) {
            val position = step / steps.toFloat()
            val gain = interpolateCurve(curve, position)
            val x = pad + width * position
            val y = mid - gain * height / 2f

            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        drawPath(
            path = path,
            color = accent.copy(alpha = alpha),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

/** Вертикальный ползунок -1..1: перетаскивание и касание в любой точке дорожки. */
@Composable
private fun EqBandSlider(
    value: Float,
    alpha: Float,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Purple
    val track = NocturneColors.overlay(0.14f)
    val currentChange = rememberUpdatedState(onChange)
    val currentFinished = rememberUpdatedState(onFinished)

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                fun valueAt(y: Float) = (1f - 2f * (y / size.height)).coerceIn(-1f, 1f)

                detectVerticalDragGestures(
                    onDragStart = { currentChange.value(valueAt(it.y)) },
                    onDragEnd = { currentFinished.value() },
                    onDragCancel = { currentFinished.value() }
                ) { change, _ ->
                    change.consume()
                    currentChange.value(valueAt(change.position.y))
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    currentChange.value((1f - 2f * (offset.y / size.height)).coerceIn(-1f, 1f))
                    currentFinished.value()
                }
            }
            .drawBehind {
                val trackWidth = 4.dp.toPx()
                val centerX = size.width / 2f
                val top = 10.dp.toPx()
                val bottom = size.height - 10.dp.toPx()
                val mid = (top + bottom) / 2f
                val thumbY = mid - value * (bottom - top) / 2f

                drawLine(track, Offset(centerX, top), Offset(centerX, bottom), trackWidth, StrokeCap.Round)
                drawLine(
                    accent.copy(alpha = alpha),
                    Offset(centerX, mid),
                    Offset(centerX, thumbY),
                    trackWidth,
                    StrokeCap.Round
                )
                drawLine(track, Offset(centerX - 12.dp.toPx(), mid), Offset(centerX + 12.dp.toPx(), mid), 1.dp.toPx())
                drawCircle(accent.copy(alpha = alpha), radius = 9.dp.toPx(), center = Offset(centerX, thumbY))
            }
    )
}

/** Полноэкранный эквалайзер поверх всего интерфейса (флаг — `NocturneViewModel.showEqualizer`). */
@Composable
internal fun EqualizerOverlay(vm: NocturneViewModel) {
    if (vm.showEqualizer) {
        EqualizerScreen(
            vm = vm,
            modifier = Modifier.systemBarsPadding()
        )
    }
}

private const val GROUP_FAVORITES = "Избранные"
private const val GROUP_MINE = "Мои"
private const val GROUP_ALL = "Все"

/**
 * Список пресетов: вкладки-разделы («Избранные», «Мои», «Все» и по жанрам/ситуациям), чипы переносятся по строкам.
 * Долгое нажатие на встроенный пресет добавляет его в избранное, на свой — предлагает удалить.
 * Под списком — сохранение текущего звука как своего пресета.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun EqPresetSection(onApply: () -> Unit, onPresetsChanged: () -> Unit) {
    val favorites = PlaybackOptions.eqFavorites
    val mine = PlaybackOptions.userPresets
    var group by remember { mutableStateOf(GROUP_ALL) }
    var naming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(-1) }

    val tabs = buildList {
        if (favorites.isNotEmpty()) add(GROUP_FAVORITES)
        if (mine.isNotEmpty()) add(GROUP_MINE)
        add(GROUP_ALL)
        addAll(EQ_GROUPS)
    }
    // Если выбранный раздел исчез (удалили последнее избранное), показываем «Все».
    val shown = if (group in tabs) group else GROUP_ALL

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEach { tab ->
                val on = tab == shown

                Text(
                    text = tab,
                    color = if (on) NocturneColors.Purple else NocturneColors.SecondaryText,
                    fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (on) NocturneColors.Purple.copy(alpha = 0.18f) else NocturneColors.PanelRaised)
                        .clickable { group = tab }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (shown == GROUP_MINE) {
                mine.forEachIndexed { index, preset ->
                    val matches = PlaybackOptions.eqPreset == EQ_CUSTOM &&
                        PlaybackOptions.bassBoost == preset.bass &&
                        PlaybackOptions.virtualizer == preset.virtualizer &&
                        PlaybackOptions.loudness == preset.loudness &&
                        PlaybackOptions.eqCustom.zip(preset.curve).all { (a, b) -> kotlin.math.abs(a - b) < 0.01f }

                    EqChip(
                        label = preset.name,
                        selected = matches,
                        onClick = {
                            PlaybackOptions.eqCustom = preset.curve
                            PlaybackOptions.eqPreset = EQ_CUSTOM
                            PlaybackOptions.bassBoost = preset.bass
                            PlaybackOptions.virtualizer = preset.virtualizer
                            PlaybackOptions.loudness = preset.loudness
                            onApply()
                        },
                        onLongClick = { deleting = index }
                    )
                }
            } else {
                if (shown == GROUP_ALL) {
                    EqChip(label = "Свой", selected = PlaybackOptions.eqPreset == EQ_CUSTOM, onClick = {
                        PlaybackOptions.eqPreset = EQ_CUSTOM
                        onApply()
                    })
                }

                EQ_PRESETS.forEachIndexed { index, preset ->
                    val visible = when (shown) {
                        GROUP_ALL -> true
                        GROUP_FAVORITES -> index in favorites
                        else -> preset.group == shown
                    }

                    if (visible) {
                        EqChip(
                            label = preset.title,
                            starred = index in favorites,
                            selected = PlaybackOptions.eqPreset == index,
                            onClick = {
                                PlaybackOptions.eqPreset = index
                                onApply()
                            },
                            onLongClick = {
                                PlaybackOptions.eqFavorites = if (index in favorites) favorites - index else favorites + index
                                onPresetsChanged()
                            }
                        )
                    }
                }
            }
        }

        Text(
            text = if (shown == GROUP_MINE) "Долгое нажатие — удалить пресет" else "Долгое нажатие — в избранное",
            color = NocturneColors.SecondaryText,
            fontSize = 11.sp
        )

        Text(
            text = if (mine.size >= MAX_USER_EQ_PRESETS) "Сохранено максимум пресетов ($MAX_USER_EQ_PRESETS)" else "Сохранить текущий звук как пресет",
            color = NocturneColors.MainText,
            fontSize = 13.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape(14))
                .background(NocturneColors.PanelRaised)
                .clickable(enabled = mine.size < MAX_USER_EQ_PRESETS) { naming = true }
                .padding(vertical = 13.dp)
        )
    }

    if (naming) {
        var name by remember { mutableStateOf("") }

        androidx.compose.material3.AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Название пресета") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(20) },
                    singleLine = true
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    val clean = cleanPresetName(name).ifEmpty { "Мой пресет ${mine.size + 1}" }
                    val curve = eqEffectiveCurve(PlaybackOptions.eqPreset, PlaybackOptions.eqCustom).toList()

                    PlaybackOptions.userPresets = mine + UserEqPreset(
                        clean, curve, PlaybackOptions.bassBoost, PlaybackOptions.virtualizer, PlaybackOptions.loudness
                    )
                    // Сохранённый звук становится «Своим» с теми же уровнями: пресет сразу подсвечен.
                    PlaybackOptions.eqCustom = curve
                    PlaybackOptions.eqPreset = EQ_CUSTOM
                    onPresetsChanged()
                    group = GROUP_MINE
                    naming = false
                }) { Text("Сохранить") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { naming = false }) { Text("Отмена") }
            }
        )
    }

    if (deleting in mine.indices) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleting = -1 },
            title = { Text("Удалить пресет?") },
            text = { Text("«${mine[deleting].name}» будет удалён.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    PlaybackOptions.userPresets = mine.filterIndexed { i, _ -> i != deleting }
                    onPresetsChanged()
                    deleting = -1
                }) { Text("Удалить") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { deleting = -1 }) { Text("Отмена") }
            }
        )
    }
}
