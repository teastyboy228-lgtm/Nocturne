package com.shadow.nocturne

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.glance.appwidget.updateAll
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.UiExtras
import com.shadow.nocturne.ui.theme.WidgetLook
import com.shadow.nocturne.ui.theme.WidgetSource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Передаёт виджету цвета текущей темы, акцента и скругления и обновляет его при любой смене оформления
 * (в том числе при переключении профиля). Живёт в `NocturneApp`; в приложении ничего не рисует.
 */
@Composable
internal fun WidgetStyleSync(vm: NocturneViewModel) {
    val context = LocalContext.current

    val bg = NocturneColors.PanelRaisedSolid
    val text = NocturneColors.MainText
    val sub = NocturneColors.SecondaryText
    val accent = NocturneColors.Purple
    val onAccent = NocturneColors.Background
    val radius = UiExtras.radius(22.dp).value.toInt()
    val light = NocturneThemeState.theme.palette.isLight
    val source = WidgetLook.source
    val trackUri = vm.currentTrack?.uri

    LaunchedEffect(bg, text, sub, accent, onAccent, radius, light, source, trackUri) {
        // Серия быстрых изменений (ползунок прозрачности, перебор тем) даёт одно обновление.
        delay(700L)

        withContext(Dispatchers.IO) {
            WidgetStyleStore.saveTheme(
                context,
                WidgetColors(bg.toArgb(), text.toArgb(), sub.toArgb(), accent.toArgb(), onAccent.toArgb(), radius),
                light
            )

            // Выбрали «Цвета обложки» при играющем треке: цвет берём сразу, а не при следующей смене трека.
            if (source == WidgetSource.Cover && trackUri != null) runCatching { WidgetStyleStore.updateCover(context, trackUri) }

            runCatching { NocturneWidget().updateAll(context.applicationContext) }
        }
    }
}
