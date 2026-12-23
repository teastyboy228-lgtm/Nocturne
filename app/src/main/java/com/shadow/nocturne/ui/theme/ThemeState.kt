package com.shadow.nocturne.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Полный набор цветов одной темы. */
class NocturnePalette(
    val isLight: Boolean,
    val background: Color,
    val backgroundGlow: Color,
    val panel: Color,
    val panelRaised: Color,
    val panelHigh: Color,
    val accent: Color,
    val accent2: Color,
    val accentSurface: Color,
    val mainText: Color,
    val secondaryText: Color,
    val outline: Color,
    val danger: Color
)

enum class AppTheme(
    val title: String,
    val description: String,
    val palette: NocturnePalette
) {
    Nocturne(
        title = "Nocturne",
        description = "Ночная, фиолетовый акцент",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF08080B),
            backgroundGlow = Color(0xFF15121D),
            panel = Color(0xFF15151C),
            panelRaised = Color(0xFF1B1A24),
            panelHigh = Color(0xFF23212E),
            accent = Color(0xFFB69AFF),
            accent2 = Color(0xFF7E9BFF),
            accentSurface = Color(0xFF211A30),
            mainText = Color(0xFFF5F2FA),
            secondaryText = Color(0xFF92909F),
            outline = Color(0xFF292832),
            danger = Color(0xFFFF8585)
        )
    ),
    Light(
        title = "White",
        description = "Светлая, мягкие тона",
        palette = NocturnePalette(
            isLight = true,
            background = Color(0xFFF5F3FA),
            backgroundGlow = Color(0xFFE9E3FA),
            panel = Color(0xFFFFFFFF),
            panelRaised = Color(0xFFFFFFFF),
            panelHigh = Color(0xFFEFEBF7),
            accent = Color(0xFF6C4DE0),
            accent2 = Color(0xFF4D8BFF),
            accentSurface = Color(0xFFEDE7FF),
            mainText = Color(0xFF1B1823),
            secondaryText = Color(0xFF6C687A),
            outline = Color(0xFFE2DEEC),
            danger = Color(0xFFD64550)
        )
    ),
    Tecno(
        title = "Tecno",
        description = "Графит и аква-синий",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF06090C),
            backgroundGlow = Color(0xFF0B1A22),
            panel = Color(0xFF0F151B),
            panelRaised = Color(0xFF141C24),
            panelHigh = Color(0xFF1B2530),
            accent = Color(0xFF35E0C8),
            accent2 = Color(0xFF3D8BFF),
            accentSurface = Color(0xFF0F2A2E),
            mainText = Color(0xFFEAF6F6),
            secondaryText = Color(0xFF7F959B),
            outline = Color(0xFF1F2B33),
            danger = Color(0xFFFF7A7A)
        )
    ),
    Cyber(
        title = "Cyber",
        description = "Неон: розовый и циан",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF0A0612),
            backgroundGlow = Color(0xFF1C0B30),
            panel = Color(0xFF140C20),
            panelRaised = Color(0xFF1B1030),
            panelHigh = Color(0xFF24153D),
            accent = Color(0xFFFF3DB8),
            accent2 = Color(0xFF00E5FF),
            accentSurface = Color(0xFF2A0F36),
            mainText = Color(0xFFF7ECFF),
            secondaryText = Color(0xFF9C86B3),
            outline = Color(0xFF2D1B45),
            danger = Color(0xFFFF6B6B)
        )
    ),
    Acrylic(
        title = "Acrylic",
        description = "Матовое стекло, холодный голубой",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF0D1117),
            backgroundGlow = Color(0xFF18222F),
            panel = Color(0xFF161D27),
            panelRaised = Color(0xFF1E2733),
            panelHigh = Color(0xFF28333F),
            accent = Color(0xFF7FB8FF),
            accent2 = Color(0xFF7EE0D4),
            accentSurface = Color(0xFF18283A),
            mainText = Color(0xFFEAF2FB),
            secondaryText = Color(0xFF93A4B8),
            outline = Color(0xFF2A3541),
            danger = Color(0xFFFF8A8A)
        )
    ),
    DeepNight(
        title = "Deep Night",
        description = "Глубокий индиго, почти чёрный",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF03050E),
            backgroundGlow = Color(0xFF0A1030),
            panel = Color(0xFF0A0F22),
            panelRaised = Color(0xFF0F1530),
            panelHigh = Color(0xFF182046),
            accent = Color(0xFF6F8FFF),
            accent2 = Color(0xFF9B72FF),
            accentSurface = Color(0xFF0E1838),
            mainText = Color(0xFFE9EDFF),
            secondaryText = Color(0xFF7D88AD),
            outline = Color(0xFF19224A),
            danger = Color(0xFFFF7D8F)
        )
    ),
    Space(
        title = "Space",
        description = "Космос: золото звёзд и фиолетовая туманность",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF05040D),
            backgroundGlow = Color(0xFF1A0F36),
            panel = Color(0xFF0F0B22),
            panelRaised = Color(0xFF17112F),
            panelHigh = Color(0xFF21183F),
            accent = Color(0xFFFFD27A),
            accent2 = Color(0xFF8E7BFF),
            accentSurface = Color(0xFF241A3F),
            mainText = Color(0xFFF6F1FF),
            secondaryText = Color(0xFF9A90B8),
            outline = Color(0xFF2A2145),
            danger = Color(0xFFFF7A8A)
        )
    ),
    Mars(
        title = "Mars",
        description = "Тёмная охра и марсианский оранжевый",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF0E0705),
            backgroundGlow = Color(0xFF2B110A),
            panel = Color(0xFF1A0F0B),
            panelRaised = Color(0xFF231510),
            panelHigh = Color(0xFF301C16),
            accent = Color(0xFFFF6B3D),
            accent2 = Color(0xFFFFB04D),
            accentSurface = Color(0xFF35170E),
            mainText = Color(0xFFFCEEE7),
            secondaryText = Color(0xFFB59385),
            outline = Color(0xFF3A221A),
            danger = Color(0xFFFF4D6D)
        )
    ),
    Void(
        title = "Void",
        description = "Чистый чёрный, белый акцент",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF000000),
            backgroundGlow = Color(0xFF0B0B0B),
            panel = Color(0xFF0D0D0D),
            panelRaised = Color(0xFF141414),
            panelHigh = Color(0xFF1D1D1D),
            accent = Color(0xFFFFFFFF),
            accent2 = Color(0xFF9AA0A6),
            accentSurface = Color(0xFF1A1A1A),
            mainText = Color(0xFFF2F2F2),
            secondaryText = Color(0xFF8C8C8C),
            outline = Color(0xFF222222),
            danger = Color(0xFFFF6B6B)
        )
    ),
// Новые темы добавляются только в конец: имя темы сохраняется в настройках.
    Forest(
        title = "Forest",
        description = "Тёмная, хвойный зелёный",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF060B08),
            backgroundGlow = Color(0xFF0F2118),
            panel = Color(0xFF0E1611),
            panelRaised = Color(0xFF141F18),
            panelHigh = Color(0xFF1C2B21),
            accent = Color(0xFF5FE08A),
            accent2 = Color(0xFFB6F05A),
            accentSurface = Color(0xFF10281A),
            mainText = Color(0xFFEAF6EE),
            secondaryText = Color(0xFF86A092),
            outline = Color(0xFF1F3026),
            danger = Color(0xFFFF7A7A)
        )
    ),
    Ocean(
        title = "Ocean",
        description = "Тёмная, глубокий синий и бирюза",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF040B12),
            backgroundGlow = Color(0xFF0A2236),
            panel = Color(0xFF0B1722),
            panelRaised = Color(0xFF10202E),
            panelHigh = Color(0xFF182C3F),
            accent = Color(0xFF4FC3FF),
            accent2 = Color(0xFF35E0C8),
            accentSurface = Color(0xFF0E2A40),
            mainText = Color(0xFFE8F4FC),
            secondaryText = Color(0xFF7F9BB0),
            outline = Color(0xFF1B3042),
            danger = Color(0xFFFF7A8A)
        )
    ),
    Sunset(
        title = "Sunset",
        description = "Тёмная, закат: коралл и малина",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF0F0710),
            backgroundGlow = Color(0xFF2E0F2A),
            panel = Color(0xFF1A0E1B),
            panelRaised = Color(0xFF241324),
            panelHigh = Color(0xFF321A31),
            accent = Color(0xFFFF7A59),
            accent2 = Color(0xFFFF4D9A),
            accentSurface = Color(0xFF3A1428),
            mainText = Color(0xFFFDEEF3),
            secondaryText = Color(0xFFB8909F),
            outline = Color(0xFF3A2037),
            danger = Color(0xFFFF5C7A)
        )
    ),
    Amethyst(
        title = "Amethyst",
        description = "Тёмная, аметист и розовый",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF0B0714),
            backgroundGlow = Color(0xFF22103F),
            panel = Color(0xFF150F24),
            panelRaised = Color(0xFF1D1530),
            panelHigh = Color(0xFF281D42),
            accent = Color(0xFFC77DFF),
            accent2 = Color(0xFFFF7ADB),
            accentSurface = Color(0xFF2B1648),
            mainText = Color(0xFFF6EDFF),
            secondaryText = Color(0xFFA08ABB),
            outline = Color(0xFF2E2147),
            danger = Color(0xFFFF7A9A)
        )
    ),
    Graphite(
        title = "Graphite",
        description = "Тёмная, нейтральный графит и янтарь",
        palette = NocturnePalette(
            isLight = false,
            background = Color(0xFF0C0C0D),
            backgroundGlow = Color(0xFF1A1A1C),
            panel = Color(0xFF151517),
            panelRaised = Color(0xFF1C1C1F),
            panelHigh = Color(0xFF262629),
            accent = Color(0xFFFFA24D),
            accent2 = Color(0xFFFFD27A),
            accentSurface = Color(0xFF2A2016),
            mainText = Color(0xFFF1F1F2),
            secondaryText = Color(0xFF8E8E93),
            outline = Color(0xFF2A2A2E),
            danger = Color(0xFFFF6B6B)
        )
    ),
    Cloud(
        title = "Cloud",
        description = "Светлая, прохладный голубой",
        palette = lightPalette(
            background = Color(0xFFF1F5FA), glow = Color(0xFFDDE9F7), high = Color(0xFFE6EEF7),
            accent = Color(0xFF2F6FE0), accent2 = Color(0xFF22B3C9), surface = Color(0xFFE3EDFF),
            text = Color(0xFF14202E), secondary = Color(0xFF5E6E80), outline = Color(0xFFDCE4EE)
        )
    ),
    Sand(
        title = "Sand",
        description = "Светлая, тёплый песок",
        palette = lightPalette(
            background = Color(0xFFF7F1E6), glow = Color(0xFFEFE3CC), high = Color(0xFFF0E7D6),
            accent = Color(0xFFB5651D), accent2 = Color(0xFFD99A3D), surface = Color(0xFFF6E6CC),
            text = Color(0xFF2A2118), secondary = Color(0xFF7A6B58), outline = Color(0xFFE6DBC6)
        )
    ),
    Mint(
        title = "Mint",
        description = "Светлая, свежая мята",
        palette = lightPalette(
            background = Color(0xFFF0F8F4), glow = Color(0xFFD9F0E4), high = Color(0xFFE4F2EA),
            accent = Color(0xFF1F9D6B), accent2 = Color(0xFF2BB5A0), surface = Color(0xFFDDF5E9),
            text = Color(0xFF14231C), secondary = Color(0xFF5C7367), outline = Color(0xFFD8E8DF)
        )
    ),
    Rose(
        title = "Rose",
        description = "Светлая, нежная роза",
        palette = lightPalette(
            background = Color(0xFFFAF1F4), glow = Color(0xFFF6DDE6), high = Color(0xFFF3E4EA),
            accent = Color(0xFFD6336C), accent2 = Color(0xFFE8590C), surface = Color(0xFFFBE0EA),
            text = Color(0xFF2A1520), secondary = Color(0xFF7A5E6A), outline = Color(0xFFEBD9E0)
        )
    ),
    Paper(
        title = "Paper",
        description = "Светлая, чистая бумага и чёрный",
        palette = lightPalette(
            background = Color(0xFFFAFAFA), glow = Color(0xFFEDEDED), high = Color(0xFFF0F0F0),
            accent = Color(0xFF111111), accent2 = Color(0xFF555555), surface = Color(0xFFEBEBEB),
            text = Color(0xFF111111), secondary = Color(0xFF6B6B6B), outline = Color(0xFFE4E4E4)
        )
    )
}

// Светлая палитра из десяти цветов: панели белые, красный для ошибок общий.
private fun lightPalette(
    background: Color, glow: Color, high: Color, accent: Color, accent2: Color, surface: Color,
    text: Color, secondary: Color, outline: Color
) = NocturnePalette(
    isLight = true,
    background = background,
    backgroundGlow = glow,
    panel = Color.White,
    panelRaised = Color.White,
    panelHigh = high,
    accent = accent,
    accent2 = accent2,
    accentSurface = surface,
    mainText = text,
    secondaryText = secondary,
    outline = outline,
    danger = Color(0xFFD64550)
)

/** Настройки внешнего вида. Хранятся в SharedPreferences и наблюдаются Compose. */
object NocturneThemeState {
    private const val PREFS = "nocturne_ui"
    private const val KEY_THEME = "theme"
    private const val KEY_NAV_TOP = "navigation_on_top"
    private const val KEY_GRADIENTS = "gradients"
    private const val KEY_TEXT_SCALE = "text_scale"
    private const val KEY_ACCENT = "accent"
    private const val KEY_FONT = "font"
    private const val KEY_CIRCLE_COVERS = "circle_covers"
    private const val KEY_LYRICS_SIZE = "lyrics_size"
    private const val KEY_LYRICS_ALIGN = "lyrics_align"
    private const val KEY_LYRICS_SPACING = "lyrics_spacing"
    private const val KEY_LYRICS_WEIGHT = "lyrics_weight"
    private const val KEY_LYRICS_MARGIN = "lyrics_margin"
    private const val KEY_LYRICS_FONT = "lyrics_font"
    private const val KEY_FOLLOW_SYSTEM = "follow_system"
    private const val KEY_FOLLOW_TIME = "follow_time"
    private const val KEY_SYSTEM_DARK = "system_dark_theme"
    private const val KEY_SYSTEM_LIGHT = "system_light_theme"
    private const val KEY_AMOLED = "amoled"
    private const val KEY_GRADIENT_STRENGTH = "gradient_strength"
    private const val KEY_CUSTOM_ACCENT = "accent_custom"
    private const val KEY_PANEL_OPACITY = "panel_opacity"
    private const val KEY_TEXT_COLOR = "text_color"
    private const val KEY_OPACITY_PREFIX = "opacity_"
    private const val KEY_QUEUE_DENSITY = "queue_density"
    private const val KEY_QUEUE_COVER = "queue_cover"
    private const val KEY_QUEUE_NUMBER = "queue_number"
    private const val KEY_QUEUE_REMOVE = "queue_remove"
    private const val KEY_QUEUE_DIM_PLAYED = "queue_dim_played"
    private const val KEY_QUEUE_SUBTITLE = "queue_subtitle"

    const val QUEUE_COMPACT = "compact"
    const val QUEUE_NORMAL = "normal"
    const val QUEUE_ROOMY = "roomy"

    const val MIN_PANEL_OPACITY = 0.25f

    // Тема, выбранная вручную, и пара тем для режима «как в системе».
    private var manualTheme by mutableStateOf(AppTheme.Nocturne)

    var followSystem by mutableStateOf(false)
        private set

    var systemDarkTheme by mutableStateOf(AppTheme.Nocturne)
        private set

    var systemLightTheme by mutableStateOf(AppTheme.Light)
        private set

    // Тёмная ли сейчас системная тема телефона (обновляется из NocturneTheme).
    var systemIsDark by mutableStateOf(true)

    // Автопереключение по времени суток: та же пара тем, но выбирается по часам и расписанию
    // (UiExtras.dayStart / nightStart), а не по системной теме телефона. Включено только вместе с followSystem.
    var followTime by mutableStateOf(false)
        private set

    // Текущая минута суток; обновляется раз в полминуты из NocturneTheme, пока включено расписание.
    var clockMinutes by mutableIntStateOf(0)

    // Тёмная ли тема сейчас: по расписанию или по системе.
    val darkNow: Boolean
        get() = if (followTime) DayPhase.isNight(clockMinutes, UiExtras.dayStart, UiExtras.nightStart) else systemIsDark

    // Действующая тема: при «как в системе» и «по времени» выбирается из пары.
    val theme: AppTheme
        get() = if (followSystem) (if (darkNow) systemDarkTheme else systemLightTheme) else manualTheme

    // Чистый чёрный фон на тёмных темах (экономит батарею на OLED).
    var amoled by mutableStateOf(false)
        private set

    // Сила свечения фона при включённых градиентах: 0..1.
    var gradientStrength by mutableStateOf(1f)
        private set

    var customAccent by mutableStateOf(0xFFB69AFF.toInt())
        private set

    // Непрозрачность панелей, карточек и плиток (1 — сплошные). Диалоги, меню и шторки всегда сплошные.
    var panelOpacity by mutableStateOf(1f)
        private set

    // Свои значения прозрачности по элементам. Нет записи — элемент следует за общей [panelOpacity].
    private val elementOpacity = mutableStateMapOf<String, Float>()

    /** Действующая непрозрачность элемента (1 — сплошной). */
    fun opacityOf(element: OpacityElement): Float = elementOpacity[element.id] ?: panelOpacity

    /** Задана ли элементу своя прозрачность, а не общая. */
    fun hasOwnOpacity(element: OpacityElement): Boolean = elementOpacity.containsKey(element.id)

    /** Своя прозрачность элемента; null возвращает его к общей. */
    fun setElementOpacity(context: Context, element: OpacityElement, value: Float?) {
        if (value == null) {
            elementOpacity.remove(element.id)
            save(context) { remove(KEY_OPACITY_PREFIX + element.id) }
        } else {
            val clamped = value.coerceIn(MIN_PANEL_OPACITY, 1f)

            elementOpacity[element.id] = clamped
            save(context) { putFloat(KEY_OPACITY_PREFIX + element.id, clamped) }
        }
    }

    /** Убирает все свои значения: все элементы снова следуют за общей прозрачностью. */
    fun clearElementOpacity(context: Context) {
        elementOpacity.clear()
        save(context) { OpacityElement.entries.forEach { remove(KEY_OPACITY_PREFIX + it.id) } }
    }

    // Очередь: плотность строк и состав строки.
    var queueDensity by mutableStateOf(QUEUE_COMPACT)
        private set

    var queueShowCover by mutableStateOf(true)
        private set

    var queueShowNumber by mutableStateOf(true)
        private set

    var queueShowRemove by mutableStateOf(true)
        private set

    // Уже сыгранные треки очереди рисуются бледнее: сразу видно, что осталось играть.
    var queueDimPlayed by mutableStateOf(true)
        private set

    // Вторая строка (исполнитель и длительность) под названием.
    var queueShowSubtitle by mutableStateOf(true)
        private set

    fun setQueueDensity(context: Context, value: String) { queueDensity = value; save(context) { putString(KEY_QUEUE_DENSITY, value) } }

    fun setQueueShowCover(context: Context, value: Boolean) { queueShowCover = value; save(context) { putBoolean(KEY_QUEUE_COVER, value) } }

    fun setQueueShowNumber(context: Context, value: Boolean) { queueShowNumber = value; save(context) { putBoolean(KEY_QUEUE_NUMBER, value) } }

    fun setQueueShowRemove(context: Context, value: Boolean) { queueShowRemove = value; save(context) { putBoolean(KEY_QUEUE_REMOVE, value) } }

    fun setQueueDimPlayed(context: Context, value: Boolean) { queueDimPlayed = value; save(context) { putBoolean(KEY_QUEUE_DIM_PLAYED, value) } }

    fun setQueueShowSubtitle(context: Context, value: Boolean) { queueShowSubtitle = value; save(context) { putBoolean(KEY_QUEUE_SUBTITLE, value) } }

    // Свой цвет основного текста (ARGB); 0 — цвет темы. Второстепенный текст берётся из него же, приглушённым.
    var textColorArgb by mutableStateOf(0)
        private set

    val customTextColor: Color?
        get() = if (textColorArgb == 0) null else Color(textColorArgb)

    var navigationOnTop by mutableStateOf(false)
        private set

    var gradients by mutableStateOf(false)
        private set

    // Множитель размера шрифта поверх системного: 1,0 / 1,1 / 1,2.
    var textScale by mutableStateOf(1.1f)
        private set

    // Акцент поверх темы: пустой id — цвета самой темы.
    var accentId by mutableStateOf("")
        private set

    /** Выбран ли свой цвет акцента (экран «Маркет» не обращается к константе напрямую). */
    val isCustomAccent: Boolean
        get() = accentId == CUSTOM_ACCENT_ID

    val accent: AccentOption?
        get() = if (accentId == CUSTOM_ACCENT_ID) customAccentOption(customAccent) else AccentOptions.firstOrNull { it.id == accentId }

    var fontId by mutableStateOf("system")
        private set

    var circleCovers by mutableStateOf(false)
        private set

    // Страница «Текст» в плеере.
    var lyricsSizeSp by mutableStateOf(18)
        private set

    var lyricsAlign by mutableStateOf(LYRICS_ALIGN_CENTER)
        private set

    var lyricsSpacing by mutableStateOf(1.6f)
        private set

    var lyricsWeight by mutableStateOf("normal")
        private set

    var lyricsMarginDp by mutableStateOf(24)
        private set

    // «app» — как во всём приложении.
    var lyricsFontId by mutableStateOf("app")
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        manualTheme = AppTheme.entries.firstOrNull { it.name == prefs.getString(KEY_THEME, null) }
            ?: AppTheme.Nocturne
        followSystem = prefs.getBoolean(KEY_FOLLOW_SYSTEM, false)
        followTime = followSystem && prefs.getBoolean(KEY_FOLLOW_TIME, false)
        clockMinutes = currentMinutes()
        systemDarkTheme = AppTheme.entries.firstOrNull { it.name == prefs.getString(KEY_SYSTEM_DARK, null) && !it.palette.isLight }
            ?: AppTheme.Nocturne
        systemLightTheme = AppTheme.entries.firstOrNull { it.name == prefs.getString(KEY_SYSTEM_LIGHT, null) && it.palette.isLight }
            ?: AppTheme.Light
        amoled = prefs.getBoolean(KEY_AMOLED, false)
        gradientStrength = prefs.getFloat(KEY_GRADIENT_STRENGTH, 1f).coerceIn(0f, 1f)
        customAccent = prefs.getInt(KEY_CUSTOM_ACCENT, 0xFFB69AFF.toInt())
        panelOpacity = prefs.getFloat(KEY_PANEL_OPACITY, 1f).coerceIn(MIN_PANEL_OPACITY, 1f)
        textColorArgb = prefs.getInt(KEY_TEXT_COLOR, 0)
        elementOpacity.clear()
        OpacityElement.entries.forEach { element ->
            val key = KEY_OPACITY_PREFIX + element.id

            if (prefs.contains(key)) elementOpacity[element.id] = prefs.getFloat(key, 1f).coerceIn(MIN_PANEL_OPACITY, 1f)
        }
        queueDensity = prefs.getString(KEY_QUEUE_DENSITY, QUEUE_COMPACT).orEmpty().let {
            if (it == QUEUE_NORMAL || it == QUEUE_ROOMY) it else QUEUE_COMPACT
        }
        queueShowCover = prefs.getBoolean(KEY_QUEUE_COVER, true)
        queueShowNumber = prefs.getBoolean(KEY_QUEUE_NUMBER, true)
        queueShowRemove = prefs.getBoolean(KEY_QUEUE_REMOVE, true)
        queueDimPlayed = prefs.getBoolean(KEY_QUEUE_DIM_PLAYED, true)
        queueShowSubtitle = prefs.getBoolean(KEY_QUEUE_SUBTITLE, true)
        systemIsDark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) !=
            android.content.res.Configuration.UI_MODE_NIGHT_NO
        navigationOnTop = prefs.getBoolean(KEY_NAV_TOP, false)
        gradients = prefs.getBoolean(KEY_GRADIENTS, false)
        textScale = prefs.getFloat(KEY_TEXT_SCALE, 1.1f).coerceIn(1.0f, 1.3f)
        accentId = prefs.getString(KEY_ACCENT, "").orEmpty()
        fontId = "system" // выбор шрифта убран (v66)
        circleCovers = prefs.getBoolean(KEY_CIRCLE_COVERS, false)
        lyricsSizeSp = prefs.getInt(KEY_LYRICS_SIZE, 18).coerceIn(12, 34)
        lyricsAlign = prefs.getString(KEY_LYRICS_ALIGN, LYRICS_ALIGN_CENTER).orEmpty()
        lyricsSpacing = prefs.getFloat(KEY_LYRICS_SPACING, 1.6f).coerceIn(1.2f, 2.2f)
        lyricsWeight = prefs.getString(KEY_LYRICS_WEIGHT, "normal").orEmpty()
        lyricsMarginDp = prefs.getInt(KEY_LYRICS_MARGIN, 24).coerceIn(0, 48)
        lyricsFontId = "app"
    }

    /** Выбор темы. В режиме «как в системе» тема занимает место в паре (тёмная или светлая). */
    fun selectTheme(context: Context, value: AppTheme) {
        if (followSystem) {
            if (value.palette.isLight) {
                systemLightTheme = value
                save(context) { putString(KEY_SYSTEM_LIGHT, value.name) }
            } else {
                systemDarkTheme = value
                save(context) { putString(KEY_SYSTEM_DARK, value.name) }
            }
        } else {
            manualTheme = value
            save(context) { putString(KEY_THEME, value.name) }
        }
    }

    /** Режим выбора темы: вручную, как в системе или по времени суток (две темы из пары). */
    fun setAutoMode(context: Context, system: Boolean, time: Boolean) {
        // Пара тем засевается только при первом включении: переключение между «система» и «время» её не трогает.
        if (followSystem != (system || time)) setFollowSystem(context, system || time)

        followTime = time && followSystem
        clockMinutes = currentMinutes()
        save(context) { putBoolean(KEY_FOLLOW_TIME, followTime) }
    }

    private fun currentMinutes(): Int {
        val now = java.util.Calendar.getInstance()

        return now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE)
    }

    /** Обновляет часы для расписания; вызывается из NocturneTheme. */
    fun tickClock() {
        clockMinutes = currentMinutes()
    }

    fun setFollowSystem(context: Context, value: Boolean) {
        if (value) {
            // Пара начинается с текущей темы: выбранная тема занимает своё место, вторая — по умолчанию.
            val current = manualTheme

            if (current.palette.isLight) systemLightTheme = current else systemDarkTheme = current
            save(context) {
                putString(KEY_SYSTEM_DARK, systemDarkTheme.name)
                putString(KEY_SYSTEM_LIGHT, systemLightTheme.name)
            }
        }

        followSystem = value
        if (!value) followTime = false
        save(context) { putBoolean(KEY_FOLLOW_SYSTEM, value) }
    }

    fun setAmoled(context: Context, value: Boolean) { amoled = value; save(context) { putBoolean(KEY_AMOLED, value) } }

    fun setGradientStrength(context: Context, value: Float) {
        gradientStrength = value.coerceIn(0f, 1f)
        save(context) { putFloat(KEY_GRADIENT_STRENGTH, gradientStrength) }
    }

    fun setPanelOpacity(context: Context, value: Float) {
        panelOpacity = value.coerceIn(MIN_PANEL_OPACITY, 1f)
        save(context) { putFloat(KEY_PANEL_OPACITY, panelOpacity) }
    }

    /** Свой цвет текста; null возвращает цвет темы. */
    fun setTextColor(context: Context, argb: Int?) {
        // Альфа всегда полная: прозрачность текста задаётся самим приглушением второстепенного.
        textColorArgb = if (argb == null) 0 else (argb or 0xFF000000.toInt())
        save(context) { putInt(KEY_TEXT_COLOR, textColorArgb) }
    }

    /** Свой цвет акцента: сразу становится действующим акцентом. */
    fun setCustomAccent(context: Context, argb: Int) {
        customAccent = argb
        accentId = CUSTOM_ACCENT_ID
        save(context) {
            putInt(KEY_CUSTOM_ACCENT, argb)
            putString(KEY_ACCENT, CUSTOM_ACCENT_ID)
        }
    }

    fun setNavigationOnTop(context: Context, value: Boolean) {
        navigationOnTop = value
        save(context) { putBoolean(KEY_NAV_TOP, value) }
    }

    fun setGradients(context: Context, value: Boolean) {
        gradients = value
        save(context) { putBoolean(KEY_GRADIENTS, value) }
    }

    fun setTextScale(context: Context, value: Float) {
        textScale = value
        save(context) { putFloat(KEY_TEXT_SCALE, value) }
    }

    fun setAccent(context: Context, id: String) { accentId = id; save(context) { putString(KEY_ACCENT, id) } }

    fun setFont(context: Context, id: String) { fontId = id; save(context) { putString(KEY_FONT, id) } }

    fun setCircleCovers(context: Context, value: Boolean) { circleCovers = value; save(context) { putBoolean(KEY_CIRCLE_COVERS, value) } }

    fun setLyricsSize(context: Context, sp: Int) { lyricsSizeSp = sp; save(context) { putInt(KEY_LYRICS_SIZE, sp) } }

    fun setLyricsAlign(context: Context, value: String) { lyricsAlign = value; save(context) { putString(KEY_LYRICS_ALIGN, value) } }

    fun setLyricsSpacing(context: Context, value: Float) { lyricsSpacing = value; save(context) { putFloat(KEY_LYRICS_SPACING, value) } }

    fun setLyricsWeight(context: Context, value: String) { lyricsWeight = value; save(context) { putString(KEY_LYRICS_WEIGHT, value) } }

    fun setLyricsMargin(context: Context, dp: Int) { lyricsMarginDp = dp; save(context) { putInt(KEY_LYRICS_MARGIN, dp) } }

    fun setLyricsFont(context: Context, id: String) { lyricsFontId = id; save(context) { putString(KEY_LYRICS_FONT, id) } }

    /** Возвращает весь внешний вид к значениям по умолчанию. */
    fun resetAll(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        load(context)
    }

    private fun save(context: Context, block: android.content.SharedPreferences.Editor.() -> Unit) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply(block).apply()
    }
}
