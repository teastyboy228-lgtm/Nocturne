package com.shadow.nocturne

import android.content.ComponentName
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.media3.common.Player
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Box
import androidx.glance.appwidget.SizeMode
import androidx.glance.LocalSize
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import java.io.File
import android.graphics.BitmapFactory
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.glance.ColorFilter
import com.shadow.nocturne.ui.theme.CoverColors
import com.shadow.nocturne.ui.theme.CoverPalette
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Что показывает виджет: сервис воспроизведения пишет это при каждой смене трека и состояния. */
internal class WidgetData(val title: String, val artist: String, val playing: Boolean) {
    companion object {
        private const val PREFS = "nocturne_widget"

        fun read(context: Context): WidgetData {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

            return WidgetData(prefs.getString("title", "") ?: "", prefs.getString("artist", "") ?: "", prefs.getBoolean("playing", false))
        }

        fun save(context: Context, data: WidgetData) {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("title", data.title)
                .putString("artist", data.artist)
                .putBoolean("playing", data.playing)
                .apply()
        }
    }
}

/** Обновляет виджет с небольшой задержкой: серия событий плеера (смена трека, буферизация) даёт одно обновление. */
internal object WidgetUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    fun push(context: Context, title: String, artist: String, playing: Boolean, uri: Uri? = null) {
        val app = context.applicationContext

        job?.cancel()
        job = scope.launch {
            delay(300L)

            // Цвета обложки считаются здесь, в фоне и в процессе сервиса: виджет окрашивается, даже если приложение закрыто.
            if (uri != null && WidgetStyleStore.source(app) == "cover") {
                runCatching { WidgetStyleStore.updateCover(app, uri) }
            }

            WidgetData.save(app, WidgetData(title, artist, playing))
            if (uri != null) runCatching { WidgetCover.update(app, uri) }
            refreshWidget(app)
        }
    }
}

/**
 * Пока сессия Glance жива, `updateAll` только перерисовывает содержимое и не вызывает `provideGlance` заново,
 * поэтому данные читаются внутри композиции и перечитываются по этому счётчику.
 */
private val widgetRevision = MutableStateFlow(0)

internal suspend fun refreshWidget(context: Context) {
    widgetRevision.update { it + 1 }
    runCatching { NocturneWidget().updateAll(context.applicationContext) }
}

/** Уменьшенная обложка текущего трека в файле: виджет читает её, даже если процесс перезапущен. */
internal object WidgetCover {
    private const val PREFS = "nocturne_widget"

    private fun file(context: Context) = File(context.filesDir, "widget_cover.png")

    fun update(context: Context, uri: Uri) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        if (prefs.getString("cover_uri_hd", null) == uri.toString()) return

        val read = readEmbeddedCover(context, uri, 384)
        val bitmap = read.bitmap

        if (bitmap == null) file(context).delete()
        else file(context).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        prefs.edit().putString("cover_uri_hd", uri.toString().takeIf { read.ok }).apply()
    }

    fun read(context: Context): Bitmap? = file(context).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
}

/** Цвета виджета: фон, текст, второстепенный текст, акцент, цвет значка на акценте и радиус углов. */
internal class WidgetColors(val bg: Int, val text: Int, val sub: Int, val accent: Int, val onAccent: Int, val radiusDp: Int) {
    companion object {
        /** Прежний вид виджета: тёмная плашка с фиолетовой кнопкой. */
        val Classic = WidgetColors(0xFF14111F.toInt(), 0xFFF1EEFA.toInt(), 0xFFA79FC4.toInt(), 0xFF8B5CF6.toInt(), 0xFFFFFFFF.toInt(), 22)
    }
}

/**
 * Стиль виджета. Цвета темы пишет интерфейс (`WidgetStyleSync`, при каждой смене темы, акцента или профиля),
 * цвета обложки считает сервис при смене трека. Виджет при отрисовке только читает готовые числа.
 */
internal object WidgetStyleStore {
    private const val PREFS = "nocturne_widget_style"
    private const val UI_PREFS = "nocturne_ui2"

    /** Выбранный источник цветов: «theme», «cover» или «classic» (настройка лежит в файле настроек оформления). */
    fun source(context: Context): String =
        context.applicationContext.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE).getString("widget_source", "theme") ?: "theme"

    fun saveTheme(context: Context, colors: WidgetColors, light: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("t_set", true)
            .putBoolean("t_light", light)
            .putInt("t_bg", colors.bg)
            .putInt("t_text", colors.text)
            .putInt("t_sub", colors.sub)
            .putInt("t_accent", colors.accent)
            .putInt("t_on", colors.onAccent)
            .putInt("t_radius", colors.radiusDp)
            .apply()
    }

    private fun theme(context: Context): WidgetColors? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        if (!prefs.getBoolean("t_set", false)) return null

        return WidgetColors(
            prefs.getInt("t_bg", 0), prefs.getInt("t_text", 0), prefs.getInt("t_sub", 0),
            prefs.getInt("t_accent", 0), prefs.getInt("t_on", 0), prefs.getInt("t_radius", 22)
        )
    }

    /** Главный цвет обложки трека [uri]: пишет фон и акцент; тот же трек повторно не читается. */
    fun updateCover(context: Context, uri: Uri) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        if (prefs.getString("cv_uri", null) == uri.toString()) return

        val read = readEmbeddedCover(app, uri, 96)
        val swatch = read.bitmap?.let { swatchOf(it) }

        val light = prefs.getBoolean("t_light", false)
        val editor = prefs.edit().putString("cv_uri", uri.toString().takeIf { read.ok })

        if (swatch == null) {
            editor.putBoolean("cv_set", false)
        } else {
            editor.putBoolean("cv_set", true)
                .putInt("cv_bg", CoverColors.tintOf(swatch, light).toArgb())
                .putInt("cv_accent", CoverColors.accentOf(swatch).toArgb())
        }

        editor.apply()
    }

    /** Итоговые цвета для отрисовки по выбранному источнику. */
    fun resolve(context: Context): WidgetColors {
        val source = source(context)

        if (source == "classic") return WidgetColors.Classic

        val base = theme(context) ?: return WidgetColors.Classic

        if (source != "cover") return base

        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        if (!prefs.getBoolean("cv_set", false)) return base

        val accent = prefs.getInt("cv_accent", base.accent)

        // Значок на акценте: тёмный на светлом акценте и наоборот.
        val onAccent = if (androidx.compose.ui.graphics.Color(accent).luminance() > 0.55f) 0xFF101010.toInt() else 0xFFFFFFFF.toInt()

        return WidgetColors(prefs.getInt("cv_bg", base.bg), base.text, base.sub, accent, onAccent, base.radiusDp)
    }
}

private val CommandKey = ActionParameters.Key<String>("nocturne_command")

/**
 * Виджет рабочего стола: обложка, название, исполнитель и кнопки. В одну строку всё стоит в ряд,
 * при высоте от двух ячеек кнопки переезжают вниз. Нажатие на обложку или текст открывает приложение.
 */
internal class NocturneWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val revision by widgetRevision.collectAsState()
            val data = remember(revision) { WidgetData.read(context) }
            val colors = remember(revision) { WidgetStyleStore.resolve(context) }
            val cover = remember(revision) { WidgetCover.read(context) }
            val size = LocalSize.current
            val tall = size.height >= 110.dp
            val wide = tall && size.width >= 280.dp && size.height < 220.dp
            val open = actionStartActivity(Intent(context, MainActivity::class.java))

            val surface = GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(Color(colors.bg)))
                .cornerRadius(colors.radiusDp.dp)
                .padding(12.dp)
            // Полупрозрачная подложка боковых кнопок из цвета текста: видна в любой теме.
            val soft = Color(colors.text).copy(alpha = 0.10f)

            if (wide) {
                // Крупная обложка слева во всю высоту, справа название и кнопки с равными промежутками.
                val side = minOf((size.height - 24.dp).value.toInt(), (size.width - 194.dp).value.toInt(), 140)

                Row(modifier = surface, verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = GlanceModifier.clickable(open)) { Cover(cover, colors, side) }
                    Spacer(GlanceModifier.width(14.dp))
                    Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                        TrackText(data, colors, GlanceModifier.fillMaxWidth().defaultWeight().clickable(open), 17, 2)
                        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(GlanceModifier.defaultWeight())
                            TransportButton(R.drawable.ic_widget_prev, "Назад", "prev", soft, Color(colors.text), 44)
                            Spacer(GlanceModifier.defaultWeight())
                            TransportButton(
                                if (data.playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                                "Пауза или пуск", "toggle", Color(colors.accent), Color(colors.onAccent), 52
                            )
                            Spacer(GlanceModifier.defaultWeight())
                            TransportButton(R.drawable.ic_widget_next, "Вперёд", "next", soft, Color(colors.text), 44)
                            Spacer(GlanceModifier.defaultWeight())
                        }
                    }
                }
            } else if (tall) {
                Column(modifier = surface) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().defaultWeight().clickable(open),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Cover(cover, colors, 64)
                        Spacer(GlanceModifier.width(12.dp))
                        TrackText(data, colors, GlanceModifier.defaultWeight(), 17, 2)
                    }
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Controls(data, colors, 48, 16)
                    }
                }
            } else {
                Row(modifier = surface, verticalAlignment = Alignment.CenterVertically) {
                    // В узком виджете обложка уступает место тексту.
                    if (size.width >= 280.dp) {
                        Box(modifier = GlanceModifier.clickable(open)) { Cover(cover, colors, 48) }
                        Spacer(GlanceModifier.width(10.dp))
                    }
                    TrackText(data, colors, GlanceModifier.defaultWeight().clickable(open), 14, 1)
                    Spacer(GlanceModifier.width(4.dp))
                    Controls(data, colors, 40, 2)
                }
            }
        }
    }
}

@Composable
private fun Cover(bitmap: Bitmap?, colors: WidgetColors, side: Int) {
    val shape = GlanceModifier.size(side.dp).cornerRadius((colors.radiusDp / 2).dp)

    if (bitmap != null) {
        Image(provider = ImageProvider(bitmap), contentDescription = null, contentScale = ContentScale.Crop, modifier = shape)
    } else {
        Box(modifier = shape.background(ColorProvider(Color(colors.accent))), contentAlignment = Alignment.Center) {
            Text("♪", style = TextStyle(color = ColorProvider(Color(colors.onAccent)), fontSize = (side / 2).sp))
        }
    }
}

@Composable
private fun TrackText(data: WidgetData, colors: WidgetColors, modifier: GlanceModifier, titleSize: Int, titleLines: Int) {
    Column(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = data.title.ifBlank { "Nocturne" },
            maxLines = titleLines,
            style = TextStyle(color = ColorProvider(Color(colors.text)), fontSize = titleSize.sp, fontWeight = FontWeight.Bold)
        )
        Text(
            text = data.artist.ifBlank { "Нажми, чтобы открыть" },
            maxLines = 1,
            style = TextStyle(color = ColorProvider(Color(colors.sub)), fontSize = 12.sp)
        )
    }
}

@Composable
private fun Controls(data: WidgetData, colors: WidgetColors, side: Int, gap: Int) {
    val clear = Color(colors.text).copy(alpha = 0.10f)

    TransportButton(R.drawable.ic_widget_prev, "Назад", "prev", clear, Color(colors.text), side)
    Spacer(GlanceModifier.width(gap.dp))
    TransportButton(
        if (data.playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
        "Пауза или пуск", "toggle", Color(colors.accent), Color(colors.onAccent), side
    )
    Spacer(GlanceModifier.width(gap.dp))
    TransportButton(R.drawable.ic_widget_next, "Вперёд", "next", clear, Color(colors.text), side)
}

@Composable
private fun TransportButton(icon: Int, description: String, command: String, background: Color, tint: Color, side: Int) {
    Image(
        provider = ImageProvider(icon),
        contentDescription = description,
        colorFilter = ColorFilter.tint(ColorProvider(tint)),
        modifier = GlanceModifier
            .size(side.dp)
            .background(ColorProvider(background))
            .cornerRadius((side / 2).dp)
            .padding((side / 4).dp)
            .clickable(actionRunCallback<TransportAction>(actionParametersOf(CommandKey to command)))
    )
}

internal class NocturneWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NocturneWidget()
}

/** Кнопки виджета: подключается к сервису воспроизведения, отправляет команду и отпускает подключение. */
internal class TransportAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val command = parameters[CommandKey] ?: return

        withContext(Dispatchers.Main) {
            // Контекст получателя широковещания не может подключаться к сервисам: нужен контекст приложения.
            val controller = connect(context.applicationContext)

            try {
                when (command) {
                    "toggle" -> if (controller.isPlaying) controller.pause() else {
                        if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
                        controller.play()
                    }
                    "next" -> controller.seekToNextMediaItem()
                    "prev" -> controller.seekToPreviousMediaItem()
                }

                // Команда уходит в сервис асинхронно: немедленное отключение могло бы её потерять.
                delay(1500L)
            } finally {
                controller.release()
            }
        }
    }

    private suspend fun connect(context: Context): MediaController = suspendCancellableCoroutine { continuation ->
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()

        future.addListener({
            try {
                continuation.resume(future.get())
            } catch (error: Exception) {
                continuation.resumeWithException(error)
            }
        }, ContextCompat.getMainExecutor(context))

        continuation.invokeOnCancellation { future.cancel(false) }
    }
}
