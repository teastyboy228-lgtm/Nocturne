package com.shadow.nocturne.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/** Акцентный цвет, который можно наложить на любую тему (на светлых темах затемняется). */
class AccentOption(val id: String, val title: String, val color: Color, val color2: Color)

val AccentOptions = listOf(
    AccentOption("violet", "Фиалка", Color(0xFFB69AFF), Color(0xFF7E9BFF)),
    AccentOption("sky", "Небо", Color(0xFF6FB6FF), Color(0xFF7EE0D4)),
    AccentOption("mint", "Мята", Color(0xFF4FE3B0), Color(0xFF3DB8FF)),
    AccentOption("lime", "Лайм", Color(0xFFB6F05A), Color(0xFF4FE3B0)),
    AccentOption("gold", "Золото", Color(0xFFFFD27A), Color(0xFFFF9F5A)),
    AccentOption("coral", "Коралл", Color(0xFFFF7A6B), Color(0xFFFFB04D)),
    AccentOption("rose", "Роза", Color(0xFFFF6FAE), Color(0xFFB69AFF)),
    AccentOption("white", "Белый", Color(0xFFFFFFFF), Color(0xFFB0B6C0)),
    AccentOption("teal", "Бирюза", Color(0xFF2DD4BF), Color(0xFF4F8CFF)),
    AccentOption("blue", "Синий", Color(0xFF4F8CFF), Color(0xFF7C83FF)),
    AccentOption("indigo", "Индиго", Color(0xFF7C83FF), Color(0xFFC77DFF)),
    AccentOption("orange", "Апельсин", Color(0xFFFF9F43), Color(0xFFFFD27A)),
    AccentOption("red", "Алый", Color(0xFFFF5C5C), Color(0xFFFF9F43)),
    AccentOption("magenta", "Маджента", Color(0xFFE04FD6), Color(0xFF7C83FF)),
    AccentOption("peach", "Персик", Color(0xFFFFB199), Color(0xFFFF7A9A)),
    AccentOption("steel", "Сталь", Color(0xFF8FA3B8), Color(0xFF6FB6FF))
)

/**
 * Элементы интерфейса, у которых прозрачность можно задать отдельно. Без своего значения элемент
 * берёт общую прозрачность (`NocturneThemeState.panelOpacity`). Id хранится в настройках — не менять.
 */
enum class OpacityElement(val id: String, val title: String, val hint: String) {
    Cards("cards", "Карточки и плитки", "Главная, плейлисты, настройки, списки"),
    MiniPlayer("mini", "Мини-плеер", "Нижняя панель с текущим треком"),
    Navigation("nav", "Панель навигации", "Нижняя или верхняя панель разделов"),
    Queue("queue", "Очередь", "Ручки, подсветка текущего трека, кнопка порядка"),
    Player("player", "Экран плеера", "Вкладки и кнопка сворачивания"),
    Controls("controls", "Кнопки и поля", "Кнопки действий, поиск, чипы")
}

/** Идентификатор «своего» акцента: цвет задаётся ползунками и хранится отдельно. */
const val CUSTOM_ACCENT_ID = "custom"

/** Свой акцент: второй цвет градиента — тот же оттенок, сдвинутый на 35° по кругу. */
fun customAccentOption(argb: Int): AccentOption {
    val hsv = FloatArray(3)

    android.graphics.Color.colorToHSV(argb, hsv)

    val shifted = floatArrayOf((hsv[0] + 35f) % 360f, hsv[1], hsv[2])

    return AccentOption(CUSTOM_ACCENT_ID, "Свой", Color(argb), Color(android.graphics.Color.HSVToColor(shifted)))
}

/** Шрифт из числа встроенных в Android: без добавления файлов в приложение. */
class FontOption(val id: String, val title: String, val family: FontFamily)

val FontOptions = listOf(
    FontOption("system", "Системный", FontFamily.Default),
    FontOption("sans", "Без засечек", FontFamily.SansSerif),
    FontOption("serif", "С засечками", FontFamily.Serif),
    FontOption("mono", "Моноширинный", FontFamily.Monospace),
    FontOption("cursive", "Рукописный", FontFamily.Cursive),
    // Ещё гарнитуры из состава Android. Это готовые начертания: жирность у них не меняется, поэтому
    // заголовки в этих шрифтах остаются обычными по плотности. Если на устройстве такой гарнитуры нет,
    // система подставит обычный шрифт.
    FontOption("condensed", "Узкий", systemFace("sans-serif-condensed")),
    FontOption("casual", "Неформальный", systemFace("casual")),
    FontOption("smallcaps", "Капитель", systemFace("sans-serif-smallcaps"))
)

private fun systemFace(name: String): FontFamily =
    FontFamily(android.graphics.Typeface.create(name, android.graphics.Typeface.NORMAL))

fun fontFamilyOf(id: String): FontFamily {
    return (FontOptions.firstOrNull { it.id == id } ?: FontOptions.first()).family
}

// Выравнивание текста песни: по центру, по левому краю или «по ширине» (подгон размера под ширину экрана).
const val LYRICS_ALIGN_CENTER = "center"
const val LYRICS_ALIGN_START = "start"
const val LYRICS_ALIGN_FIT = "fit"

fun lyricsFontWeightOf(id: String): FontWeight = when (id) {
    "bold" -> FontWeight.Bold
    "medium" -> FontWeight.Medium
    else -> FontWeight.Normal
}
