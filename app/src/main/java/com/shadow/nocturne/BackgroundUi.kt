package com.shadow.nocturne

import androidx.compose.ui.BiasAlignment
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.Icons
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import kotlinx.coroutines.launch
import com.shadow.nocturne.ui.theme.cardShape

/**
 * Фоновое изображение приложения (см. [AppBackground]): слой для рисования под всем интерфейсом и
 * экран настройки в персонализации. Слой и предпросмотр рисуют одним кодом, поэтому на экране
 * получается ровно то, что видно в предпросмотре.
 */

/**
 * Подложка под экраны-оверлеи (эквалайзер, плейлисты, управление библиотекой, персонализация…): сплошной
 * цвет темы и, если выбрано, то же фоновое изображение. Сами оверлеи фона не рисуют, иначе их сплошная
 * заливка закрывала бы картинку.
 */
@Composable
internal fun OverlayBackdrop() {
    Box(modifier = Modifier.fillMaxSize().background(NocturneColors.Background)) {
        BackgroundImageLayer(Modifier.fillMaxSize())
    }
}

/** Слой с изображением, размытием и затемнением. Ничего не рисует, пока изображения нет. */
@Composable
internal fun BackgroundImageLayer(modifier: Modifier = Modifier, blurScale: Float = 1f) {
    val bitmap = AppBackground.bitmap

    if (!AppBackground.hasImage || bitmap == null) return

    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val zoom = AppBackground.zoom
        val (maxX, maxY) = BackgroundMath.maxPanPx(bitmap.width, bitmap.height, width, height, zoom)
        val panX = AppBackground.panX.coerceIn(-1f, 1f)
        val panY = AppBackground.panY.coerceIn(-1f, 1f)
        // Картинка обрезается по границам Image. Обрезанные края показываются выравниванием внутри них,
        // а сдвигом слоя — только запас от масштаба, иначе вместе с картинкой уезжает край и видна пустая полоса.
        val zoomX = (width * (zoom - 1f) / 2f).coerceIn(0f, maxX)
        val zoomY = (height * (zoom - 1f) / 2f).coerceIn(0f, maxY)
        val translationX = BackgroundMath.translationPx(panX, zoomX)
        val translationY = BackgroundMath.translationPx(panY, zoomY)

        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(-panX, -panY),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    this.translationX = translationX
                    this.translationY = translationY
                }
                .blur((AppBackground.blur * blurScale).dp),
            colorFilter = if (AppBackground.saturation == 1f) {
                null
            } else {
                ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(AppBackground.saturation) })
            }
        )

        // Затемнение цветом фона темы: на светлых темах изображение, наоборот, высветляется.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background((if (AppBackground.dimBlack) Color.Black else NocturneColors.Background).copy(alpha = AppBackground.dim))
        )
    }
}

@Composable
internal fun SliderBlock(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    hint: String? = null,
    onChange: (Float) -> Unit
) {
    // Компактный блок: название и значение в одной строке, тонкий ползунок, подсказка мелким шрифтом.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(14))
            .background(NocturneColors.PanelRaised)
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title.lowercase().replaceFirstChar { it.uppercase() }, color = NocturneColors.MainText, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(valueText, color = NocturneColors.Purple, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }

        if (hint != null) Text(hint, color = NocturneColors.SecondaryText, fontSize = 12.sp, lineHeight = 16.sp)

        CompactSlider(value = value, onChange = onChange, range = range)
    }
}

@Composable
private fun ActionPill(text: String, modifier: Modifier = Modifier, accent: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text = text,
        color = when {
            !enabled -> NocturneColors.SecondaryText.copy(alpha = 0.5f)
            accent -> NocturneColors.Purple
            else -> NocturneColors.MainText
        },
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(cardShape(14))
            .background(if (accent && enabled) NocturneColors.PurpleSoft else NocturneColors.PanelRaised)
            .clickable(enabled = enabled) { Haptics.click(); onClick() }
            .padding(horizontal = 14.dp, vertical = 9.dp)
    )
}

/** Категория «Фон» в персонализации. */
@Composable
internal fun BackgroundCategory() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenW = configuration.screenWidthDp * density.density
    val screenH = configuration.screenHeightDp * density.density
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true

                if (AppBackground.importImage(context, uri)) {
                    AppBackground.onImported(context)
                } else {
                    Toast.makeText(context, "Не удалось открыть изображение", Toast.LENGTH_LONG).show()
                }

                busy = false
            }
        }
    }

    // Предпросмотр: рамка с пропорциями экрана. Жесты те же, что и на самом экране: тянуть и щипком менять масштаб.
    // Пока картинки нет, вместо пустой рамки в пол-экрана — компактная заглушка.
    if (!AppBackground.hasImage && !busy) {
        Icon(
            Icons.Default.Image,
            contentDescription = null,
            tint = NocturneColors.Purple,
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp).size(48.dp)
        )
    } else Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .aspectRatio(screenW / screenH)
                .clip(cardShape(18))
                .background(NocturneColors.Background)
                .pointerInput(AppBackground.bitmap) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        val bitmap = AppBackground.bitmap ?: return@detectTransformGestures
                        val width = size.width.toFloat()
                        val height = size.height.toFloat()
                        val oldZoom = AppBackground.zoom
                        val newZoom = (oldZoom * zoomChange).coerceIn(BackgroundMath.MIN_ZOOM, BackgroundMath.MAX_ZOOM)
                        val (oldX, oldY) = BackgroundMath.maxPanPx(bitmap.width, bitmap.height, width, height, oldZoom)
                        val (newX, newY) = BackgroundMath.maxPanPx(bitmap.width, bitmap.height, width, height, newZoom)
                        val x = BackgroundMath.dragged(BackgroundMath.rescaled(AppBackground.panX, oldX, newX), pan.x, newX)
                        val y = BackgroundMath.dragged(BackgroundMath.rescaled(AppBackground.panY, oldY, newY), pan.y, newY)

                        AppBackground.setFrame(newZoom, x, y)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (AppBackground.hasImage && AppBackground.bitmap != null) {
                // Размытие в предпросмотре уменьшается пропорционально рамке, чтобы выглядело как на экране.
                BackgroundImageLayer(
                    modifier = Modifier.fillMaxSize(),
                    blurScale = 0.55f * 1f
                )
            } else {
                Text(
                    text = if (busy) "Загрузка…" else "Изображение не выбрано",
                    color = NocturneColors.SecondaryText,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }

    Text(
        text = if (AppBackground.hasImage) "Двигай изображение пальцем, масштабируй щипком — как на экране" else "Выбери картинку из галереи: она станет фоном всего приложения.",
        color = NocturneColors.SecondaryText,
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        ActionPill(
            text = if (AppBackground.hasImage) "Заменить" else "Выбрать изображение",
            accent = true,
            modifier = Modifier.weight(1f),
            enabled = !busy
        ) {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        if (AppBackground.hasImage) {
            ActionPill(text = "Убрать", modifier = Modifier.weight(0.6f)) { AppBackground.remove(context) }
        }
    }

    SliderBlock(
        title = "ОБЩАЯ ПРОЗРАЧНОСТЬ",
        valueText = "${((1f - NocturneThemeState.panelOpacity) * 100).toInt()}%",
        value = 1f - NocturneThemeState.panelOpacity,
        range = 0f..(1f - NocturneThemeState.MIN_PANEL_OPACITY),
        hint = "Для всех панелей сразу. Отдельно для каждого элемента — на вкладке «Прозрачность». Диалоги и меню остаются сплошными.",
        onChange = { NocturneThemeState.setPanelOpacity(context, 1f - it) }
    )

    if (!AppBackground.hasImage) return

    SliderBlock(
        title = "РАЗМЫТИЕ",
        valueText = "${AppBackground.blur.toInt()}",
        value = AppBackground.blur,
        range = 0f..BackgroundMath.MAX_BLUR,
        onChange = { AppBackground.updateBlur(it) }
    )

    SliderBlock(
        title = "ЗАТЕМНЕНИЕ",
        valueText = "${(AppBackground.dim * 100).toInt()}%",
        value = AppBackground.dim,
        range = 0f..BackgroundMath.MAX_DIM,
        hint = "Цвет берётся из темы: на светлых темах фон осветляется. Чем больше, тем лучше читается текст.",
        onChange = { AppBackground.updateDim(it) }
    )

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        ActionPill(
            text = "Затемнять цветом темы",
            accent = !AppBackground.dimBlack,
            modifier = Modifier.weight(1f)
        ) { AppBackground.updateDimBlack(false) }

        ActionPill(
            text = "Затемнять чёрным",
            accent = AppBackground.dimBlack,
            modifier = Modifier.weight(1f)
        ) { AppBackground.updateDimBlack(true) }
    }

    SliderBlock(
        title = "НАСЫЩЕННОСТЬ",
        valueText = "${(AppBackground.saturation * 100).toInt()}%",
        value = AppBackground.saturation,
        range = 0f..AppBackground.MAX_SATURATION,
        hint = "0% — чёрно-белое изображение, 100% — как есть.",
        onChange = { AppBackground.updateSaturation(it) }
    )

    SliderBlock(
        title = "МАСШТАБ",
        valueText = "${(AppBackground.zoom * 100).toInt()}%",
        value = AppBackground.zoom,
        range = BackgroundMath.MIN_ZOOM..BackgroundMath.MAX_ZOOM,
        onChange = { newZoom ->
            val bitmap = AppBackground.bitmap

            if (bitmap == null) {
                AppBackground.setFrame(newZoom, AppBackground.panX, AppBackground.panY)
            } else {
                val (oldX, oldY) = BackgroundMath.maxPanPx(bitmap.width, bitmap.height, screenW, screenH, AppBackground.zoom)
                val (newX, newY) = BackgroundMath.maxPanPx(bitmap.width, bitmap.height, screenW, screenH, newZoom)

                AppBackground.setFrame(
                    newZoom,
                    BackgroundMath.rescaled(AppBackground.panX, oldX, newX),
                    BackgroundMath.rescaled(AppBackground.panY, oldY, newY)
                )
            }
        }
    )

    ActionPill(text = "Сбросить кадр", modifier = Modifier.fillMaxWidth()) { AppBackground.resetFrame() }
}
