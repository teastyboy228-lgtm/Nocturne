package com.shadow.nocturne.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/*
 * Настройки раскладки: экран плеера, главная и стиль виджета. Хранятся в файле `nocturne_ui2` вместе
 * с остальными настройками UiExtras, поэтому профили оформления подхватывают их без доработки.
 * Id вариантов записаны в настройках и профилях — не менять.
 */

/** Размер обложки на странице «Песня»: доля ширины экрана. */
enum class CoverSize(val id: String, val title: String, val fraction: Float) {
    Small("small", "Малая", 0.60f),
    Medium("medium", "Средняя", 0.76f),
    Large("large", "Большая", 0.88f),
    Full("full", "Во всю ширину", 1f)
}

enum class TitlePosition(val id: String, val title: String) {
    Below("below", "Под обложкой"),
    Above("above", "Над обложкой")
}

enum class TitleAlign(val id: String, val title: String) {
    Start("start", "По левому краю"),
    Center("center", "По центру")
}

/** Где стоят кнопки «перемешать», «повтор» и «в избранное». */
enum class ActionsPlacement(val id: String, val title: String) {
    InTitle("title", "Рядом с названием"),
    UnderProgress("progress", "Под полосой")
}

/** Вид полосы прогресса на экране плеера. */
enum class ProgressStyle(val id: String, val title: String) {
    Classic("classic", "Обычная"),
    Thin("thin", "Тонкая линия"),
    Wave("wave", "Волна"),
    Thick("thick", "Толстый ползунок")
}

enum class ButtonsLayout(val id: String, val title: String) {
    Spread("spread", "По ширине"),
    Compact("compact", "Вместе")
}

/** Размер кнопок управления: боковые и главная, dp. */
enum class ButtonSize(val id: String, val title: String, val sideDp: Int, val mainDp: Int) {
    Small("small", "Малые", 44, 60),
    Normal("normal", "Обычные", 52, 72),
    Large("large", "Крупные", 60, 84)
}

private fun <T> pickById(entries: List<T>, id: String?, idOf: (T) -> String, default: T): T =
    entries.firstOrNull { idOf(it) == id } ?: default

/** Конструктор экрана плеера: что показывать на странице «Песня» и в блоке управления. */
object PlayerLayout {
    private const val K_COVER = "pl_cover"
    private const val K_TITLE_POS = "pl_title_pos"
    private const val K_TITLE_ALIGN = "pl_title_align"
    private const val K_ACTIONS = "pl_actions"
    private const val K_PROGRESS = "pl_progress"
    private const val K_BUTTONS = "pl_buttons"
    private const val K_BTN_SIZE = "pl_btn_size"
    private const val K_SHUFFLE = "pl_show_shuffle"
    private const val K_REPEAT = "pl_show_repeat"
    private const val K_FAV = "pl_show_fav"
    private const val K_ARTIST = "pl_show_artist"
    private const val K_TIMES = "pl_show_times"

    var coverSize by mutableStateOf(CoverSize.Large)
        private set

    var titlePosition by mutableStateOf(TitlePosition.Below)
        private set

    var titleAlign by mutableStateOf(TitleAlign.Start)
        private set

    var actionsPlacement by mutableStateOf(ActionsPlacement.InTitle)
        private set

    var progressStyle by mutableStateOf(ProgressStyle.Classic)
        private set

    var buttonsLayout by mutableStateOf(ButtonsLayout.Spread)
        private set

    var buttonSize by mutableStateOf(ButtonSize.Normal)
        private set

    var showShuffle by mutableStateOf(true)
        private set

    var showRepeat by mutableStateOf(true)
        private set

    var showFavorite by mutableStateOf(true)
        private set

    var showArtist by mutableStateOf(true)
        private set

    var showTimes by mutableStateOf(true)
        private set

    /** Есть ли хотя бы одна кнопка действий (иначе строку не рисуем). */
    val anyAction: Boolean get() = showShuffle || showRepeat || showFavorite

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(UiExtras.PREFS, Context.MODE_PRIVATE)

        coverSize = pickById(CoverSize.entries, prefs.getString(K_COVER, null), { it.id }, CoverSize.Large)
        titlePosition = pickById(TitlePosition.entries, prefs.getString(K_TITLE_POS, null), { it.id }, TitlePosition.Below)
        titleAlign = pickById(TitleAlign.entries, prefs.getString(K_TITLE_ALIGN, null), { it.id }, TitleAlign.Start)
        actionsPlacement = pickById(ActionsPlacement.entries, prefs.getString(K_ACTIONS, null), { it.id }, ActionsPlacement.InTitle)
        progressStyle = pickById(ProgressStyle.entries, prefs.getString(K_PROGRESS, null), { it.id }, ProgressStyle.Classic)
        buttonsLayout = pickById(ButtonsLayout.entries, prefs.getString(K_BUTTONS, null), { it.id }, ButtonsLayout.Spread)
        buttonSize = pickById(ButtonSize.entries, prefs.getString(K_BTN_SIZE, null), { it.id }, ButtonSize.Normal)
        showShuffle = prefs.getBoolean(K_SHUFFLE, true)
        showRepeat = prefs.getBoolean(K_REPEAT, true)
        showFavorite = prefs.getBoolean(K_FAV, true)
        showArtist = prefs.getBoolean(K_ARTIST, true)
        showTimes = prefs.getBoolean(K_TIMES, true)
    }

    private fun save(context: Context, block: android.content.SharedPreferences.Editor.() -> Unit) {
        context.getSharedPreferences(UiExtras.PREFS, Context.MODE_PRIVATE).edit().apply(block).apply()
    }

    fun setCoverSize(context: Context, value: CoverSize) { coverSize = value; save(context) { putString(K_COVER, value.id) } }

    fun setTitlePosition(context: Context, value: TitlePosition) { titlePosition = value; save(context) { putString(K_TITLE_POS, value.id) } }

    fun setTitleAlign(context: Context, value: TitleAlign) { titleAlign = value; save(context) { putString(K_TITLE_ALIGN, value.id) } }

    fun setActionsPlacement(context: Context, value: ActionsPlacement) { actionsPlacement = value; save(context) { putString(K_ACTIONS, value.id) } }

    fun setProgressStyle(context: Context, value: ProgressStyle) { progressStyle = value; save(context) { putString(K_PROGRESS, value.id) } }

    fun setButtonsLayout(context: Context, value: ButtonsLayout) { buttonsLayout = value; save(context) { putString(K_BUTTONS, value.id) } }

    fun setButtonSize(context: Context, value: ButtonSize) { buttonSize = value; save(context) { putString(K_BTN_SIZE, value.id) } }

    fun setShowShuffle(context: Context, value: Boolean) { showShuffle = value; save(context) { putBoolean(K_SHUFFLE, value) } }

    fun setShowRepeat(context: Context, value: Boolean) { showRepeat = value; save(context) { putBoolean(K_REPEAT, value) } }

    fun setShowFavorite(context: Context, value: Boolean) { showFavorite = value; save(context) { putBoolean(K_FAV, value) } }

    fun setShowArtist(context: Context, value: Boolean) { showArtist = value; save(context) { putBoolean(K_ARTIST, value) } }

    fun setShowTimes(context: Context, value: Boolean) { showTimes = value; save(context) { putBoolean(K_TIMES, value) } }
}

/** Разделы главной. Порядок и видимость настраиваются; id хранится в настройках. */
enum class HomeSection(val id: String, val title: String, val inOverview: Boolean) {
    Playlists("playlists", "Мои плейлисты", true),
    History("history", "История", true),
    Recent("recent", "Недавно добавленные", true),
    Frequent("frequent", "Часто прослушиваемые", true),
    Weekly("weekly", "Миксы", false),
    Daily("daily", "Плейлист дня", false),
    Random("random", "Случайный микс", false),
    Again("again", "Послушать снова", false),
    Favorites("favorites", "Избранное", false)
}

/**
 * Порядок из сохранённой строки «id,id,…»: известные id в сохранённом порядке, без повторов, недостающие из
 * [defaults] — в конце (так новые разделы появляются сами). Чистая логика, покрыта тестами.
 */
fun normalizeOrder(saved: String?, defaults: List<String>): List<String> {
    val result = ArrayList<String>()

    saved?.split(',')?.map { it.trim() }?.forEach { id ->
        if (id in defaults && id !in result) result += id
    }

    defaults.forEach { if (it !in result) result += it }

    return result
}

/** Сдвигает элемент [id] на [delta] позиций (−1 вверх, +1 вниз); на границе ничего не меняется. */
fun moveInList(list: List<String>, id: String, delta: Int): List<String> {
    val from = list.indexOf(id)

    if (from < 0) return list

    val to = (from + delta).coerceIn(0, list.lastIndex)

    if (to == from) return list

    val mutable = list.toMutableList()

    mutable.removeAt(from)
    mutable.add(to, id)

    return mutable
}

/** Конструктор главной: порядок и видимость разделов на вкладках «Обзор» и «Микс». */
object HomeLayout {
    private const val K_GREETING = "home_greeting"
    private const val K_ORDER_OVERVIEW = "home_order_overview"
    private const val K_ORDER_MIX = "home_order_mix"
    private const val K_HIDDEN = "home_hidden"

    var showGreeting by mutableStateOf(true)
        private set

    private var overviewOrder by mutableStateOf(defaultIds(true))
    private var mixOrder by mutableStateOf(defaultIds(false))
    private var hidden by mutableStateOf<Set<String>>(emptySet())

    private fun defaultIds(overview: Boolean): List<String> =
        HomeSection.entries.filter { it.inOverview == overview }.map { it.id }

    /** Все разделы вкладки в выбранном порядке, скрытые тоже (для экрана настройки). */
    fun ordered(overview: Boolean): List<HomeSection> {
        val ids = if (overview) overviewOrder else mixOrder

        return ids.mapNotNull { id -> HomeSection.entries.firstOrNull { it.id == id } }
    }

    /** Показываемые разделы вкладки. */
    fun visible(overview: Boolean): List<HomeSection> = ordered(overview).filter { it.id !in hidden }

    fun isHidden(section: HomeSection): Boolean = section.id in hidden

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(UiExtras.PREFS, Context.MODE_PRIVATE)

        showGreeting = prefs.getBoolean(K_GREETING, true)
        overviewOrder = normalizeOrder(prefs.getString(K_ORDER_OVERVIEW, null), defaultIds(true))
        mixOrder = normalizeOrder(prefs.getString(K_ORDER_MIX, null), defaultIds(false))
        hidden = prefs.getString(K_HIDDEN, "").orEmpty().split(',').filter { it.isNotBlank() }.toSet()
    }

    private fun save(context: Context, block: android.content.SharedPreferences.Editor.() -> Unit) {
        context.getSharedPreferences(UiExtras.PREFS, Context.MODE_PRIVATE).edit().apply(block).apply()
    }

    fun setShowGreeting(context: Context, value: Boolean) { showGreeting = value; save(context) { putBoolean(K_GREETING, value) } }

    fun move(context: Context, section: HomeSection, delta: Int) {
        if (section.inOverview) {
            overviewOrder = moveInList(overviewOrder, section.id, delta)
            save(context) { putString(K_ORDER_OVERVIEW, overviewOrder.joinToString(",")) }
        } else {
            mixOrder = moveInList(mixOrder, section.id, delta)
            save(context) { putString(K_ORDER_MIX, mixOrder.joinToString(",")) }
        }
    }

    fun setHidden(context: Context, section: HomeSection, value: Boolean) {
        hidden = if (value) hidden + section.id else hidden - section.id
        save(context) { putString(K_HIDDEN, hidden.joinToString(",")) }
    }
}

/** Откуда виджет берёт цвета. */
enum class WidgetSource(val id: String, val title: String) {
    Theme("theme", "Как в приложении"),
    Cover("cover", "Цвета обложки"),
    Classic("classic", "Классический")
}

/** Стиль виджета рабочего стола. Хранится в профилях оформления: переключили профиль — виджет сменил цвета. */
object WidgetLook {
    private const val K_SOURCE = "widget_source"

    var source by mutableStateOf(WidgetSource.Theme)
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(UiExtras.PREFS, Context.MODE_PRIVATE)

        source = pickById(WidgetSource.entries, prefs.getString(K_SOURCE, null), { it.id }, WidgetSource.Theme)
    }

    fun setSource(context: Context, value: WidgetSource) {
        source = value
        context.getSharedPreferences(UiExtras.PREFS, Context.MODE_PRIVATE).edit().putString(K_SOURCE, value.id).apply()
    }
}
