package com.shadow.nocturne.ui.theme

import android.content.Context
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Вид скругления карточек и обложек. Id хранится в настройках и в профилях — не менять. */
enum class CornerStyle(val id: String, val title: String) {
    Square("square", "Квадратные"),
    Soft("soft", "Мягкие"),
    Round("round", "Круглые")
}

/** Вид мини-плеера. */
enum class MiniStyle(val id: String, val title: String) {
    Cover("cover", "С обложкой"),
    Thin("thin", "Тонкий")
}

/** Полоса прогресса мини-плеера. */
enum class MiniProgress(val id: String, val title: String, val heightDp: Int) {
    Off("off", "Нет", 0),
    Thin("thin", "Тонкая", 2),
    Normal("normal", "Заметная", 4)
}

/** Откуда берётся фон экрана плеера. */
enum class PlayerBackground(val id: String, val title: String) {
    Theme("theme", "Как в теме"),
    Tint("tint", "Цвет обложки"),
    Blur("blur", "Размытая обложка")
}

/** Где действуют цвета из обложки. */
enum class CoverScope(val id: String, val title: String) {
    Player("player", "Только плеер"),
    App("app", "Всё приложение")
}

/**
 * Чистая логика времени суток для автопереключения темы (без Android, покрыта тестами).
 * Время — минуты от полуночи. Ночь начинается в [nightStart] и длится до [dayStart].
 */
object DayPhase {
    const val MINUTES_IN_DAY = 24 * 60

    fun isNight(minutes: Int, dayStart: Int, nightStart: Int): Boolean {
        val m = ((minutes % MINUTES_IN_DAY) + MINUTES_IN_DAY) % MINUTES_IN_DAY

        return when {
            dayStart == nightStart -> false
            dayStart < nightStart -> m < dayStart || m >= nightStart
            else -> m >= nightStart && m < dayStart
        }
    }

    fun label(minutes: Int): String {
        val m = ((minutes % MINUTES_IN_DAY) + MINUTES_IN_DAY) % MINUTES_IN_DAY

        return "%d:%02d".format(m / 60, m % 60)
    }
}

/**
 * Дополнительные настройки внешнего вида (файл `nocturne_ui2`): скругления, мини-плеер, цвета и фон
 * из обложки, расписание автотемы. Профили оформления сохраняют этот файл вместе с `nocturne_ui`.
 */
object UiExtras {
    const val PREFS = "nocturne_ui2"

    private const val KEY_CORNER = "corner_style"
    private const val KEY_MINI_STYLE = "mini_style"
    private const val KEY_MINI_PROGRESS = "mini_progress"
    private const val KEY_MINI_GESTURES = "mini_gestures"
    private const val KEY_COVER_ACCENT = "cover_accent"
    private const val KEY_COVER_SCOPE = "cover_scope"
    private const val KEY_PLAYER_BG = "player_bg"
    private const val KEY_COVER_BLUR = "cover_blur"
    private const val KEY_COVER_DIM = "cover_dim"

    // Расписание не входит в профили: оно относится к устройству, а не к оформлению.
    const val KEY_DAY_START = "sched_day_start"
    const val KEY_NIGHT_START = "sched_night_start"

    const val MAX_COVER_BLUR = 80f
    const val MIN_COVER_DIM = 0.15f
    const val MAX_COVER_DIM = 0.85f

    var cornerStyle by mutableStateOf(CornerStyle.Soft)
        private set

    var miniStyle by mutableStateOf(MiniStyle.Cover)
        private set

    var miniProgress by mutableStateOf(MiniProgress.Thin)
        private set

    var miniGestures by mutableStateOf(false)
        private set

    var coverAccent by mutableStateOf(false)
        private set

    var coverScope by mutableStateOf(CoverScope.Player)
        private set

    var playerBackground by mutableStateOf(PlayerBackground.Theme)
        private set

    /** Размытие обложки на экране плеера, dp. */
    var coverBlur by mutableFloatStateOf(40f)
        private set

    /** Затемнение размытой обложки цветом фона темы: нужно, чтобы текст читался. */
    var coverDim by mutableFloatStateOf(0.45f)
        private set

    var dayStart by mutableIntStateOf(7 * 60)
        private set

    var nightStart by mutableIntStateOf(21 * 60)
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        // Старая настройка «круглые обложки» переходит в новый вид скругления.
        val legacyCircle = context.getSharedPreferences("nocturne_ui", Context.MODE_PRIVATE).getBoolean("circle_covers", false)
        val defaultCorner = if (legacyCircle) CornerStyle.Round.id else CornerStyle.Soft.id

        cornerStyle = CornerStyle.entries.firstOrNull { it.id == prefs.getString(KEY_CORNER, defaultCorner) } ?: CornerStyle.Soft
        miniStyle = MiniStyle.entries.firstOrNull { it.id == prefs.getString(KEY_MINI_STYLE, null) } ?: MiniStyle.Cover
        miniProgress = MiniProgress.entries.firstOrNull { it.id == prefs.getString(KEY_MINI_PROGRESS, null) } ?: MiniProgress.Thin
        miniGestures = prefs.getBoolean(KEY_MINI_GESTURES, false)
        coverAccent = prefs.getBoolean(KEY_COVER_ACCENT, false)
        coverScope = CoverScope.entries.firstOrNull { it.id == prefs.getString(KEY_COVER_SCOPE, null) } ?: CoverScope.Player
        playerBackground = PlayerBackground.entries.firstOrNull { it.id == prefs.getString(KEY_PLAYER_BG, null) } ?: PlayerBackground.Theme
        coverBlur = prefs.getFloat(KEY_COVER_BLUR, 40f).coerceIn(0f, MAX_COVER_BLUR)
        coverDim = prefs.getFloat(KEY_COVER_DIM, 0.45f).coerceIn(MIN_COVER_DIM, MAX_COVER_DIM)
        dayStart = prefs.getInt(KEY_DAY_START, 7 * 60).coerceIn(0, DayPhase.MINUTES_IN_DAY - 1)
        nightStart = prefs.getInt(KEY_NIGHT_START, 21 * 60).coerceIn(0, DayPhase.MINUTES_IN_DAY - 1)

        // Раскладка плеера и главной и стиль виджета лежат в том же файле (LayoutExtras.kt).
        PlayerLayout.load(context)
        HomeLayout.load(context)
        WidgetLook.load(context)
    }

    fun setCornerStyle(context: Context, value: CornerStyle) { cornerStyle = value; save(context) { putString(KEY_CORNER, value.id) } }

    fun setMiniStyle(context: Context, value: MiniStyle) { miniStyle = value; save(context) { putString(KEY_MINI_STYLE, value.id) } }

    fun setMiniProgress(context: Context, value: MiniProgress) { miniProgress = value; save(context) { putString(KEY_MINI_PROGRESS, value.id) } }

    fun setMiniGestures(context: Context, value: Boolean) { miniGestures = value; save(context) { putBoolean(KEY_MINI_GESTURES, value) } }

    fun setCoverAccent(context: Context, value: Boolean) { coverAccent = value; save(context) { putBoolean(KEY_COVER_ACCENT, value) } }

    fun setCoverScope(context: Context, value: CoverScope) { coverScope = value; save(context) { putString(KEY_COVER_SCOPE, value.id) } }

    fun setPlayerBackground(context: Context, value: PlayerBackground) { playerBackground = value; save(context) { putString(KEY_PLAYER_BG, value.id) } }

    fun setCoverBlur(context: Context, value: Float) {
        coverBlur = value.coerceIn(0f, MAX_COVER_BLUR)
        save(context) { putFloat(KEY_COVER_BLUR, coverBlur) }
    }

    fun setCoverDim(context: Context, value: Float) {
        coverDim = value.coerceIn(MIN_COVER_DIM, MAX_COVER_DIM)
        save(context) { putFloat(KEY_COVER_DIM, coverDim) }
    }

    /** Время смены на дневную тему, минуты от полуночи. Шаг — 30 минут. */
    fun setDayStart(context: Context, minutes: Int) {
        dayStart = ((minutes % DayPhase.MINUTES_IN_DAY) + DayPhase.MINUTES_IN_DAY) % DayPhase.MINUTES_IN_DAY
        save(context) { putInt(KEY_DAY_START, dayStart) }
    }

    fun setNightStart(context: Context, minutes: Int) {
        nightStart = ((minutes % DayPhase.MINUTES_IN_DAY) + DayPhase.MINUTES_IN_DAY) % DayPhase.MINUTES_IN_DAY
        save(context) { putInt(KEY_NIGHT_START, nightStart) }
    }

    /** Нужна ли сейчас работа с обложкой (цвета или фон плеера). */
    val coverFeaturesOn: Boolean get() = coverAccent || playerBackground != PlayerBackground.Theme

    // ---- скругления ----

    /** Радиус с учётом выбранного вида: квадратные — 0, мягкие — как задумано, круглые — заметно больше. */
    fun radius(base: Dp): Dp = radiusFor(cornerStyle, base)

    /** Радиус для заданного вида (нужен предпросмотру в персонализации). */
    fun radiusFor(style: CornerStyle, base: Dp): Dp = when (style) {
        CornerStyle.Square -> 0.dp
        CornerStyle.Soft -> base
        CornerStyle.Round -> (base.value * 1.8f).coerceAtMost(30f).dp
    }

    /** Форма обложки трека: квадратная, мягкая или круг. */
    fun coverShape(large: Boolean): Shape = when (cornerStyle) {
        CornerStyle.Square -> RoundedCornerShape(0.dp)
        CornerStyle.Soft -> RoundedCornerShape(if (large) 20.dp else 10.dp)
        CornerStyle.Round -> CircleShape
    }

    fun resetAll(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        load(context)
    }

    private fun save(context: Context, block: android.content.SharedPreferences.Editor.() -> Unit) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply(block).apply()
    }
}

/** Форма карточки, панели или плитки с радиусом [base] dp, пересчитанным по выбранному виду скругления. */
fun cardShape(base: Int): RoundedCornerShape = RoundedCornerShape(UiExtras.radius(base.dp))
