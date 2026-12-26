package com.shadow.nocturne

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.cardShape
import com.shadow.nocturne.ui.theme.softAccentBrush

/*
 * Компактные элементы настроек (v52). Раньше каждая настройка занимала карточку с рамкой, крупными
 * подписями ЗАГЛАВНЫМИ БУКВАМИ и ползунком высотой 48 dp; теперь строка настройки — около 44 dp.
 */

/** Ползунок высотой 30 dp: стандартный занимает 48 dp из-за минимальной области касания. */
@Composable
internal fun CompactSlider(
    value: Float,
    onChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {}
) {
    // Тонкий ползунок: дорожка 3 dp и точка 14 dp; касание ставит значение, ведение пальцем меняет его.
    val span = range.endInclusive - range.start
    val fraction = if (span > 0f) ((value - range.start) / span).coerceIn(0f, 1f) else 0f
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val active = NocturneColors.Purple
    val inactive = NocturneColors.overlay(0.14f)

    fun pick(x: Float, width: Int, radius: Float) {
        val track = width - radius * 2
        if (track > 0f) change(range.start + ((x - radius) / track).coerceIn(0f, 1f) * span)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .progressSemantics(value.coerceIn(range.start, range.endInclusive), range)
            .semantics { setProgress { target -> change(target.coerceIn(range.start, range.endInclusive)); done(); true } }
            .pointerInput(range) {
                detectTapGestures { pick(it.x, size.width, 7.dp.toPx()); done() }
            }
            .pointerInput(range) {
                detectHorizontalDragGestures(onDragEnd = { done() }, onDragCancel = { done() }) { input, _ ->
                    input.consume()
                    pick(input.position.x, size.width, 7.dp.toPx())
                }
            }
    ) {
        val radius = 7.dp.toPx()
        val y = size.height / 2
        val x = radius + (size.width - radius * 2) * fraction
        val stroke = 3.dp.toPx()

        drawLine(inactive, Offset(radius, y), Offset(size.width - radius, y), stroke, StrokeCap.Round)
        drawLine(active, Offset(radius, y), Offset(x, y), stroke, StrokeCap.Round)
        drawCircle(active, radius, Offset(x, y))
    }
}

/** Подпись раздела: мелкая, без заглавных букв и разрядки. */
@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = NocturneColors.SecondaryText,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(start = 4.dp, top = 6.dp)
    )
}

/** Компактные сегменты: выбранный подсвечен мягким акцентом. Высота 32 dp. */
@Composable
internal fun MiniSegments(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape(10))
            .background(NocturneColors.overlay(0.06f))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(cardShape(10))
                    .then(if (selected) Modifier.background(softAccentBrush()) else Modifier)
                    .selectable(selected = selected, role = Role.RadioButton) { Haptics.click(); onSelect(index) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) NocturneColors.Purple else NocturneColors.SecondaryText,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
