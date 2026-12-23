package com.shadow.nocturne

import android.content.ComponentName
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
            runCatching { NocturneWidget().updateAll(app) }
        }
    }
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

/** Виджет рабочего стола: название, исполнитель и кнопки «назад», «пауза/пуск», «вперёд». Нажатие на текст открывает приложение. */
internal class NocturneWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = WidgetData.read(context)
        val colors = WidgetStyleStore.resolve(context)

        provideContent {
            val title = data.title.ifBlank { "Nocturne" }
            val artist = data.artist.ifBlank { "Нажми, чтобы открыть" }

            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ColorProvider(Color(colors.bg)))
                    .cornerRadius(colors.radiusDp.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = GlanceModifier.defaultWeight().clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(Color(colors.text)), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = artist,
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(Color(colors.sub)), fontSize = 12.sp)
                    )
                }

                Spacer(GlanceModifier.width(6.dp))
                TransportButton(R.drawable.ic_widget_prev, "Назад", "prev", Color(0x00000000), Color(colors.text))
                TransportButton(if (data.playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play, "Пауза или пуск", "toggle", Color(colors.accent), Color(colors.onAccent))
                TransportButton(R.drawable.ic_widget_next, "Вперёд", "next", Color(0x00000000), Color(colors.text))
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun TransportButton(icon: Int, description: String, command: String, background: Color, tint: Color) {
    Image(
        provider = ImageProvider(icon),
        contentDescription = description,
        colorFilter = ColorFilter.tint(ColorProvider(tint)),
        modifier = GlanceModifier
            .size(44.dp)
            .background(ColorProvider(background))
            .cornerRadius(22.dp)
            .padding(10.dp)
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
            val controller = connect(context)

            try {
                when (command) {
                    "toggle" -> if (controller.isPlaying) controller.pause() else controller.play()
                    "next" -> controller.seekToNextMediaItem()
                    "prev" -> controller.seekToPreviousMediaItem()
                }

                // Команда уходит в сервис асинхронно: немедленное отключение могло бы её потерять.
                delay(500L)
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
