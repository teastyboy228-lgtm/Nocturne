package com.shadow.nocturne

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

// Когда список в нижней шторке упирается в конец, остаток жеста вверх получала сама шторка и начинала
// дёргаться вверх-вниз. Забираем только движение вверх: потянуть вниз и закрыть шторку по-прежнему можно.
private val keepUpwardScroll = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        Offset(0f, minOf(available.y, 0f))

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        Velocity(0f, minOf(available.y, 0f))
}

/** Ставить перед `verticalScroll` внутри ModalBottomSheet. */
internal fun Modifier.steadySheetScroll(): Modifier = nestedScroll(keepUpwardScroll)
