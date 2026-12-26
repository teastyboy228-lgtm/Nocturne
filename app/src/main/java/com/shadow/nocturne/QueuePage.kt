package com.shadow.nocturne

import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.runtime.Immutable
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.shadow.nocturne.ui.theme.NocturneColors
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.OpacityElement
import com.shadow.nocturne.ui.theme.accentBackground
import kotlinx.coroutines.launch
import com.shadow.nocturne.ui.theme.cardShape

@Composable
internal fun QueuePage(
    tracks: List<AudioTrack>,
    currentIndex: Int,
    onTrackClick: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMore: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onSetShuffle: (Boolean) -> Unit,
    onRepeatModeChange: (Int) -> Unit,
    onDraggingChange: (Boolean) -> Unit
) {

    var showPlaybackOptions by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val queueScope = rememberCoroutineScope()
    val baseFling = androidx.compose.foundation.gestures.ScrollableDefaults.flingBehavior()
    val queueFling = remember(baseFling) {
        object : androidx.compose.foundation.gestures.FlingBehavior {
            override suspend fun androidx.compose.foundation.gestures.ScrollScope.performFling(initialVelocity: Float): Float =
                with(baseFling) { performFling(initialVelocity * QUEUE_SCROLL_BOOST) }
        }
    }
    val totalDurationText = remember(tracks) { formatTotalDuration(tracks.sumOf { it.duration }) }

// Координаты всего экрана очереди.
    var rootCoordinates by remember {
        mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null)
    }

// Координаты именно прокручиваемого списка.
    var listCoordinates by remember {
        mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null)
    }

    val currentTracks by rememberUpdatedState(tracks)

    // Ключ строки привязан к самому треку (id + номер повтора), а не к позиции: после переноса строка
    // сохраняет ключ, и LazyColumn не «переезжает» к другой записи, не дёргает и не прокручивает список.
    val rowKeys = remember(tracks) {
        val seen = HashMap<Long, Int>()

        tracks.map { track ->
            val occurrence = (seen[track.id] ?: 0) + 1

            seen[track.id] = occurrence
            "${track.id}_$occurrence"
        }
    }

    // Порядок строк во время переноса: позиция → исходный индекс в очереди (null вне переноса).
    // Строка переставляется локально по положению пальца и прокрутки, а плееру уходит один перенос
    // при отпускании. Раньше каждый шаг сразу шёл в плеер, а положение вычислялось по ещё не
    // обновлённой раскладке, из-за чего трек промахивался на 1–4 позиции.
    var dragTarget by remember { mutableIntStateOf(-1) }
    // Список треков, к которому относится dragTarget. Когда плеер присылает новый список (после переноса),
    // локальное смещение строк к нему уже не подходит и сразу перестаёт применяться.
    var dragBase by remember { mutableStateOf<List<AudioTrack>?>(null) }
    var draggedOrig by remember { mutableIntStateOf(-1) }
    // Меняется при каждом отпускании: по нему сбрасывается локальный порядок, если плеер не ответил.
    var settleToken by remember { mutableIntStateOf(0) }
    var draggedCenterY by remember { mutableStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    val currentOnMove by rememberUpdatedState(onMove)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val queueDensity = NocturneThemeState.queueDensity
    val showCover = NocturneThemeState.queueShowCover
    val showNumber = NocturneThemeState.queueShowNumber
    val showRemove = NocturneThemeState.queueShowRemove
    val showSubtitle = NocturneThemeState.queueShowSubtitle
    val dimPlayed = NocturneThemeState.queueDimPlayed
    val queueAlpha = NocturneThemeState.opacityOf(OpacityElement.Queue)
    val metrics = queueMetrics(queueDensity, showSubtitle)
    val edgeSizePx = with(density) { 104.dp.toPx() }
    val rowHeightPx = with(density) { metrics.rowHeight.toPx() }

    // Границы строки в координатах корня считаются по раскладке списка. Раньше каждая видимая строка
    // вызывала onGloballyPositioned на каждом кадре прокрутки и создавала новые объекты.
    fun queueRowBounds(item: androidx.compose.foundation.lazy.LazyListItemInfo): androidx.compose.ui.geometry.Rect? {
        // Строка могла уйти из композиции во время касания: обращение к откреплённым координатам падает.
        val coordinates = listCoordinates?.takeIf { it.isAttached } ?: return null
        val origin = coordinates.localToRoot(androidx.compose.ui.geometry.Offset.Zero)
        val top = origin.y + (item.offset - listState.layoutInfo.viewportStartOffset)

        return androidx.compose.ui.geometry.Rect(
            origin.x,
            top,
            origin.x + coordinates.size.width,
            top + item.size
        )
    }

    // Зона ручки перетаскивания: слева в строке (отступ 8 dp), по центру по высоте; размеры — из метрик плотности.
    fun queueHandleBounds(item: androidx.compose.foundation.lazy.LazyListItemInfo): androidx.compose.ui.geometry.Rect? {
        val row = queueRowBounds(item) ?: return null
        val handleTop = with(density) { ((metrics.rowHeight - metrics.handleHeight) / 2).toPx() }

        return androidx.compose.ui.geometry.Rect(
            row.left + with(density) { 8.dp.toPx() },
            row.top + handleTop,
            row.left + with(density) { (8.dp + metrics.handleWidth).toPx() },
            row.top + handleTop + with(density) { metrics.handleHeight.toPx() }
        )
    }

    // Колбэки строк стабильны: строки не пересоздаются, когда родитель получает новые лямбды.
    val currentOnTrackClick by rememberUpdatedState(onTrackClick)
    val currentOnRemove by rememberUpdatedState(onRemove)
    val currentOnMore by rememberUpdatedState(onMore)
    val onRowClick = remember<(Int) -> Unit> { { index -> if (!isDragging) currentOnTrackClick(index) } }
    val onRowRemove = remember<(Int) -> Unit> { { index -> currentOnRemove(index) } }
    val onRowMore = remember<(Int) -> Unit> { { index -> currentOnMore(index) } }

    // Цвета берутся из темы один раз на страницу, а не отдельным чтением состояния в каждой строке.
    val rowColors = remember(Purple, SecondaryText, MainText, NocturneColors.PurpleSurface, queueAlpha) {
        QueueRowColors(
            accent = Purple,
            secondary = SecondaryText,
            main = MainText,
            currentBackground = NocturneColors.PurpleSurface.let { it.copy(alpha = it.alpha * queueAlpha) },
            handleIdle = NocturneColors.overlay(0.04f * queueAlpha),
            handleCurrent = NocturneColors.PurpleSoft.let { it.copy(alpha = it.alpha * queueAlpha) },
            handleGrabbed = Purple.copy(alpha = 0.2f)
        )
    }

    // Переносимая строка не выходит за границы списка: на стыке с неподвижными панелями
    // целевая позиция и плавающая копия раньше уходили за край и экран дёргался.
    fun clampToList(centerY: Float): Float {
        val coordinates = listCoordinates?.takeIf { it.isAttached } ?: return centerY
        val top = coordinates.localToRoot(androidx.compose.ui.geometry.Offset.Zero).y
        val half = rowHeightPx / 2f
        val bottom = top + coordinates.size.height

        return if (bottom - top <= rowHeightPx) centerY else centerY.coerceIn(top + half, bottom - half - 1f)
    }

    // Позиция под пальцем считается из прокрутки и высоты строки, а не из раскладки,
    // поэтому не зависит от задержек плеера и от того, успела ли перерисоваться строка.
    fun moveItemUnderPointer() {
        if (dragTarget < 0) return
        val coordinates = listCoordinates ?: return
        val layoutInfo = listState.layoutInfo
        val rowSize = layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: return
        val count = currentTracks.size

        if (rowSize <= 0 || count == 0) return

        val viewportTop = coordinates.localToRoot(
            androidx.compose.ui.geometry.Offset(0f, layoutInfo.viewportStartOffset.toFloat())
        ).y
        val contentY = listState.firstVisibleItemIndex * rowSize +
                listState.firstVisibleItemScrollOffset +
                (clampToList(draggedCenterY) - viewportTop)
        val target = (contentY / rowSize).toInt().coerceIn(0, count - 1)

        if (target != dragTarget) {
            dragTarget = target
            Haptics.tick()
        }
    }

    // Непрерывная автопрокрутка при переносе. Скорость зависит от близости к краю,
    // а расчёт по времени кадра не даёт скорости зависеть от FPS устройства.
    LaunchedEffect(isDragging) {
        if (isDragging) {
            var previousFrameNanos = 0L
            while (isDragging) {
                val frameNanos = withFrameNanos { it }
                val coordinates = listCoordinates
                if (coordinates == null) {
                    previousFrameNanos = frameNanos
                    continue
                }

                val layoutInfo = listState.layoutInfo
                val viewportTop = coordinates.localToRoot(
                    androidx.compose.ui.geometry.Offset(0f, layoutInfo.viewportStartOffset.toFloat())
                ).y
                val viewportBottom = coordinates.localToRoot(
                    androidx.compose.ui.geometry.Offset(0f, layoutInfo.viewportEndOffset.toFloat())
                ).y

                val topProximity = ((viewportTop + edgeSizePx - draggedCenterY) / edgeSizePx)
                    .coerceIn(0f, 1f)
                val bottomProximity = ((draggedCenterY - (viewportBottom - edgeSizePx)) / edgeSizePx)
                    .coerceIn(0f, 1f)

                val elapsedSeconds = if (previousFrameNanos == 0L) {
                    1f / 60f
                } else {
                    ((frameNanos - previousFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                }
                previousFrameNanos = frameNanos

                // Более отзывчивая автопрокрутка: широкий край позволяет начать её раньше,
                // а скорость возрастает плавно вплоть до ~1500 px/s у самой границы.
                val scrollSpeed = when {
                    topProximity > 0f -> -(360f + topProximity * 1140f) * topProximity
                    bottomProximity > 0f -> (360f + bottomProximity * 1140f) * bottomProximity
                    else -> 0f
                }

                if (scrollSpeed != 0f) {
                    listState.scrollBy(scrollSpeed * QUEUE_SCROLL_BOOST * elapsedSeconds)
                }
                moveItemUnderPointer()
            }
        }
    }

    LaunchedEffect(isDragging) {
        onDraggingChange(isDragging)
    }

    // Локальный порядок после отпускания живёт, пока плеер не пришлёт новую очередь (или 0,4 с).
    LaunchedEffect(tracks) {
        if (!isDragging) {
            dragTarget = -1
            draggedOrig = -1
        }
    }

    LaunchedEffect(settleToken) {
        if (settleToken > 0) {
            kotlinx.coroutines.delay(400L)

            if (!isDragging) {
                dragTarget = -1
                draggedOrig = -1
            }
        }
    }

    // При смене играющего трека список прокручивается к нему. Реагируем на сам трек, а не на его индекс:
    // перенос другой строки меняет индекс играющего, но прокручивать список при этом не нужно.
    val currentRowKey = rowKeys.getOrNull(currentIndex)

    LaunchedEffect(currentRowKey) {
        if (!isDragging && currentIndex in rowKeys.indices) {
            listState.scrollToItem(currentIndex)
        }
    }

    // Пустая очередь: сбрасываем прокрутку и локальный порядок, чтобы новая очередь начиналась с чистого списка.
    LaunchedEffect(tracks.isEmpty()) {
        if (tracks.isEmpty()) {
            dragTarget = -1
            draggedOrig = -1
            dragBase = null
            listState.scrollToItem(0)
        }
    }

    // Во время переноса список НЕ переставляется: строки сохраняют свои ключи, а соседние строки лишь сдвигаются
    // на высоту строки (graphicsLayer). Раньше переставлялись ключи, и LazyColumn сдвигал прокрутку вслед за
    // «переехавшей» первой видимой строкой: при быстром переносе вверх весь список ниже дёргался.
    // Смещение действует, пока идёт перенос или пока список тот же, что был при захвате: когда плеер прислал
    // новый список (с уже выполненным переносом), оно отбрасывается в той же композиции.
    val activeTarget = if (dragTarget >= 0 && (isDragging || dragBase === tracks)) dragTarget else -1
    val activeFrom = if (activeTarget >= 0) draggedOrig else -1
    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                rootCoordinates = coordinates
            }
            // Жест обрабатывается стабильным контейнером, а не строкой LazyColumn.
            // Поэтому он не отменяется, когда исходная строка уходит за край экрана
            // и LazyColumn удаляет её из композиции.
            .pointerInput(metrics) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial
                    )
                    val rootDown = rootCoordinates?.localToRoot(down.position)
                    // Перебираем только видимые строки, а не все накопленные границы очереди.
                    val grabbedTrackId = rootDown?.let { point ->
                        listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { item -> queueHandleBounds(item)?.contains(point) == true }
                            ?.index
                    }
                    if (grabbedTrackId == null) {
                        // Не перехватываем жесты списка, кнопок и обычной прокрутки.
                        return@awaitEachGesture
                    }

                    val downIndex = grabbedTrackId
                    if (downIndex !in currentTracks.indices) return@awaitEachGesture

                    // Пока предыдущий перенос не подтверждён плеером, индексы очереди ещё старые.
                    if (dragTarget >= 0 && !isDragging) return@awaitEachGesture

                    // Проверяем touch slop на Initial pass. Иначе вертикальный скролл
                    // LazyColumn успевает потребить движение раньше обработчика захвата.
                    var latestPosition = down.position
                    var pointerStillDown = true
                    var dragStarted = false
                    while (pointerStillDown && !dragStarted) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            pointerStillDown = false
                        } else {
                            latestPosition = change.position
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            val slop = viewConfiguration.touchSlop
                            if (dx * dx + dy * dy > slop * slop) {
                                change.consume()
                                dragStarted = true
                            }
                        }
                    }

                    if (dragStarted) {
                        draggedOrig = grabbedTrackId
                        draggedCenterY = rootCoordinates?.localToRoot(latestPosition)?.y
                            ?: (rootDown?.y ?: 0f)
                        dragTarget = grabbedTrackId
                        dragBase = currentTracks
                        isDragging = draggedOrig >= 0

                        if (isDragging) {
                            Haptics.heavy()

                            while (pointerStillDown) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    pointerStillDown = false
                                } else {
                                    change.consume()
                                    rootCoordinates?.localToRoot(change.position)?.let { position ->
                                        draggedCenterY = position.y
                                    }
                                    moveItemUnderPointer()
                                }
                            }
                        }
                    }

                    if (isDragging) {
                        val from = draggedOrig
                        val to = dragTarget

                        isDragging = false

                        if (from >= 0 && to >= 0 && from != to) {
                            // Один перенос на всё перетаскивание; смещение строк остаётся до ответа плеера.
                            currentOnMove(from, to)
                            Haptics.click()
                            settleToken++
                        } else {
                            dragTarget = -1
                            draggedOrig = -1
                        }
                    }
                    // Не очищаем координаты: onGloballyPositioned не обязан вызываться
                    // повторно, если следующий layout визуально не изменился.
                }
            }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (queueDensity == NocturneThemeState.QUEUE_ROOMY) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Очередь",
                        color = MainText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${formatRussianTrackCount(tracks.size)} · $totalDurationText",
                        color = SecondaryText,
                        fontSize = 12.sp
                    )
                }
            } else {
                // Одна строка вместо двух: заголовок и сводка рядом.
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Очередь",
                        color = MainText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${tracks.size} · $totalDurationText",
                        color = SecondaryText,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }

            Box {
                Row(
                    modifier = Modifier
                        .clip(cardShape(14))
                        .background(if (shuffleEnabled) Purple.copy(alpha = 0.16f) else NocturneColors.panel(OpacityElement.Queue))
                        .border(1.dp, if (shuffleEnabled) Purple.copy(alpha = 0.45f) else NocturneColors.overlay(0.06f), cardShape(14))
                        .clickable { showPlaybackOptions = true }
                        .padding(horizontal = 10.dp, vertical = if (queueDensity == NocturneThemeState.QUEUE_ROOMY) 8.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "Настройки порядка воспроизведения",
                        tint = if (shuffleEnabled) Purple else SecondaryText,
                        modifier = Modifier.size(19.dp)
                    )
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = "Открыть настройки воспроизведения",
                        tint = SecondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AppDropdownMenu(
                    expanded = showPlaybackOptions,
                    onDismissRequest = { showPlaybackOptions = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("ПОРЯДОК ИГРЫ", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp) },
                        onClick = {},
                        enabled = false
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.FormatListNumbered, contentDescription = null, tint = if (!shuffleEnabled) Purple else MainText) },
                        text = { Text("Воспроизведение в исходном порядке", color = if (!shuffleEnabled) Purple else MainText, fontSize = 14.sp) },
                        onClick = { onSetShuffle(false); showPlaybackOptions = false }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Default.Shuffle, contentDescription = null, tint = if (shuffleEnabled) Purple else MainText) },
                        text = { Text("Shuffle — новый порядок", color = if (shuffleEnabled) Purple else MainText, fontSize = 14.sp) },
                        onClick = { onSetShuffle(true); showPlaybackOptions = false },
                        enabled = tracks.isNotEmpty()
                    )
                    HorizontalDivider(color = NocturneColors.overlay(0.08f), thickness = 0.5.dp)
                    DropdownMenuItem(
                        text = { Text("ПОВТОР И ОСТАНОВКА", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp) },
                        onClick = {},
                        enabled = false
                    )
                    DropdownMenuItem(
                        text = { Text("${if (repeatMode == 0) "●" else "○"}  Остановить после текущей песни", color = if (repeatMode == 0) Purple else MainText, fontSize = 14.sp) },
                        onClick = { onRepeatModeChange(0); showPlaybackOptions = false }
                    )
                    DropdownMenuItem(
                        text = { Text("${if (repeatMode == 1) "●" else "○"}  Повторять текущую песню", color = if (repeatMode == 1) Purple else MainText, fontSize = 14.sp) },
                        onClick = { onRepeatModeChange(1); showPlaybackOptions = false }
                    )
                    DropdownMenuItem(
                        text = { Text("${if (repeatMode == 2) "●" else "○"}  Играть очередь до конца", color = if (repeatMode == 2) Purple else MainText, fontSize = 14.sp) },
                        onClick = { onRepeatModeChange(2); showPlaybackOptions = false }
                    )
                    DropdownMenuItem(
                        text = { Text("${if (repeatMode == 3) "●" else "○"}  Повторять всю очередь", color = if (repeatMode == 3) Purple else MainText, fontSize = 14.sp) },
                        onClick = { onRepeatModeChange(3); showPlaybackOptions = false }
                    )
                }
            }
        }

        Spacer(Modifier.height(if (queueDensity == NocturneThemeState.QUEUE_ROOMY) 10.dp else 4.dp))

        if (tracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                EmptyState(
                    icon = Icons.Default.QueueMusic,
                    title = "Очередь пока пуста",
                    message = "Запусти песню из библиотеки — она появится здесь."
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    flingBehavior = queueFling,
                    modifier = Modifier
                        .fillMaxSize()
                        .uiTag(UiTags.QueueList)
                        .onGloballyPositioned { coordinates ->
                            listCoordinates = coordinates
                        },
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    items(
                        count = tracks.size,
                        key = { position -> rowKeys.getOrElse(position) { "row_$position" } },
                        contentType = { "queue-row" }
                    ) { position ->
                        val track = tracks.getOrNull(position) ?: return@items

                        // Сколько строк занимает сдвиг: перетаскиваемая строка уходит на целевую позицию,
                        // строки между исходной и целевой уступают ей место на одну строку.
                        val shift = when {
                            activeTarget < 0 || activeFrom < 0 -> 0
                            position == activeFrom -> activeTarget - activeFrom
                            activeFrom < activeTarget && position in (activeFrom + 1)..activeTarget -> -1
                            activeFrom > activeTarget && position in activeTarget until activeFrom -> 1
                            else -> 0
                        }

                        QueueRow(
                            index = position,
                            number = position + shift,
                            track = track,
                            isCurrent = position == currentIndex,
                            isGrabbed = isDragging && draggedOrig == position,
                            shiftRows = shift,
                            marquee = position == currentIndex && !isDragging,
                            dimmed = dimPlayed && currentIndex >= 0 && position < currentIndex,
                            metrics = metrics,
                            showCover = showCover,
                            showNumber = showNumber,
                            showRemove = showRemove,
                            showSubtitle = showSubtitle,
                            colors = rowColors,
                            onClick = onRowClick,
                            onRemove = onRowRemove,
                            onMore = onRowMore
                        )
                    }
                }

                // Кнопка возврата к играющему треку, когда он за пределами экрана.
                val currentVisible by remember {
                    androidx.compose.runtime.derivedStateOf {
                        currentIndex < 0 ||
                                listState.layoutInfo.visibleItemsInfo.any { it.key == currentRowKey }
                    }
                }

                if (!currentVisible && !isDragging) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp)
                            .clip(cardShape(18))
                            .accentBackground(cardShape(18))
                            .clickable { queueScope.launch { listState.animateScrollToItem(currentIndex) } }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = Background,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "К текущему",
                            color = Background,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
// Плавающая копия трека во время перетаскивания.
    val overlayTrack = tracks.getOrNull(draggedOrig)
    val overlayListCoordinates = listCoordinates

    if (
        isDragging &&
        overlayTrack != null &&
        overlayListCoordinates != null
    ) {
        val overlayHeight = rowHeightPx

        // Overlay размещён поверх всей Column, поэтому координату пальца переводим
        // относительно Column, а не LazyColumn. Иначе панель смещается вверх на высоту
        // верхней навигации и визуально оказывается примерно на одну строку выше пальца.
        val overlayParentTop = rootCoordinates?.boundsInRoot()?.top ?: 0f
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Положение читается в фазе раскладки: страница не перекомпонуется на каждое движение пальца.
                .offset {
                    androidx.compose.ui.unit.IntOffset(
                        0,
                        (clampToList(draggedCenterY) - overlayParentTop - overlayHeight / 2f).toInt()
                    )
                }
                .zIndex(2f)
                .background(NocturneColors.PurpleSurface, cardShape(14))
                .border(1.dp, Purple.copy(alpha = 0.5f), cardShape(14))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumCover(
                track = overlayTrack,
                modifier = Modifier.size(44.dp).clip(cardShape(10))
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text(
                    text = overlayTrack.title.ifBlank { "Без названия" },
                    color = Purple,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = listOf(formatDuration(overlayTrack.duration), overlayTrack.artist.ifBlank { "Неизвестный исполнитель" }).joinToString(" · "),
                    color = SecondaryText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
    }
}

/** Прокрутка очереди на 20% быстрее стандартной. */
private const val QUEUE_SCROLL_BOOST = 1.2f

@Immutable
private class QueueRowColors(
    val accent: Color,
    val secondary: Color,
    val main: Color,
    val currentBackground: Color,
    val handleIdle: Color,
    val handleCurrent: Color,
    val handleGrabbed: Color
)

private val QueueHandleShape = RoundedCornerShape(10.dp)

/**
 * Строка очереди. Вынесена в отдельный composable с простыми параметрами, чтобы Compose мог
 * пропускать её перекомпоновку: раньше вся строка была частью огромной лямбды списка и
 * перекомпоновывалась целиком при любом изменении состояния страницы.
 */
@Composable
private fun QueueRow(
    index: Int,
    number: Int,
    track: AudioTrack,
    isCurrent: Boolean,
    isGrabbed: Boolean,
    shiftRows: Int,
    marquee: Boolean,
    dimmed: Boolean,
    metrics: QueueMetrics,
    showCover: Boolean,
    showNumber: Boolean,
    showRemove: Boolean,
    showSubtitle: Boolean,
    colors: QueueRowColors,
    onClick: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMore: (Int) -> Unit
) {
    val rowHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { metrics.rowHeight.toPx() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.rowHeight)
            .graphicsLayer {
                alpha = if (isGrabbed) 0f else if (dimmed) 0.5f else 1f
                translationY = shiftRows * rowHeightPx
            }
            .then(if (isCurrent) Modifier.background(colors.currentBackground) else Modifier)
            .clickable { onClick(index) }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Номер и ручка перетаскивания.
        Box(
            modifier = Modifier
                .size(width = metrics.handleWidth, height = metrics.handleHeight)
                .background(
                    when {
                        isGrabbed -> colors.handleGrabbed
                        isCurrent -> colors.handleCurrent
                        else -> colors.handleIdle
                    },
                    QueueHandleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (showNumber) {
                    Text(
                        text = "${number + 1}",
                        color = if (isCurrent) colors.accent else colors.secondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
                Icon(
                    imageVector = Icons.Default.DragHandle,
                    contentDescription = "Перетащить",
                    tint = if (isCurrent) colors.accent else colors.secondary,
                    modifier = Modifier.size(metrics.handleIcon)
                )
            }
        }

        Spacer(Modifier.width(if (showCover) 10.dp else 6.dp))

        if (showCover) {
            AlbumCover(
                track = track,
                modifier = Modifier.size(metrics.cover)
            )

            Spacer(Modifier.width(10.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title.ifBlank { "Без названия" },
                color = if (isCurrent) colors.accent else colors.main,
                fontSize = metrics.titleSp.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = if (marquee) TextOverflow.Clip else TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (marquee) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier)
            )

            if (showSubtitle) {
                Text(
                    text = "${formatDuration(track.duration)} · ${track.artist.ifBlank { "Неизвестный исполнитель" }}",
                    color = colors.secondary,
                    fontSize = metrics.subtitleSp.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            modifier = Modifier
                .size(metrics.actionSize)
                .clickable { onMore(index) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = "Действия с треком",
                tint = colors.secondary,
                modifier = Modifier.size(metrics.actionIcon)
            )
        }

        if (showRemove) {
            Box(
                modifier = Modifier
                    .size(metrics.actionSize)
                    .clickable { onRemove(index) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Убрать трек из очереди",
                    tint = colors.secondary,
                    modifier = Modifier.size(metrics.actionIcon)
                )
            }
        }
    }
}

/**
 * Размеры строки очереди для выбранной плотности. Высота строки и зона ручки задают и раскладку,
 * и расчёт перетаскивания, поэтому живут в одном месте: жёстких «78 dp» в логике больше нет.
 */
@Immutable
internal class QueueMetrics(
    val rowHeight: androidx.compose.ui.unit.Dp,
    val cover: androidx.compose.ui.unit.Dp,
    val handleWidth: androidx.compose.ui.unit.Dp,
    val handleHeight: androidx.compose.ui.unit.Dp,
    val handleIcon: androidx.compose.ui.unit.Dp,
    val actionSize: androidx.compose.ui.unit.Dp,
    val actionIcon: androidx.compose.ui.unit.Dp,
    val titleSp: Float,
    val subtitleSp: Float
)

private val QueueMetricsCompact = QueueMetrics(52.dp, 36.dp, 32.dp, 40.dp, 16.dp, 32.dp, 18.dp, 13f, 11f)
private val QueueMetricsCompactOneLine = QueueMetrics(44.dp, 32.dp, 32.dp, 34.dp, 16.dp, 32.dp, 18.dp, 14f, 11f)
private val QueueMetricsNormal = QueueMetrics(64.dp, 44.dp, 38.dp, 50.dp, 18.dp, 34.dp, 20.dp, 14f, 12f)
private val QueueMetricsNormalOneLine = QueueMetrics(52.dp, 38.dp, 38.dp, 40.dp, 18.dp, 34.dp, 20.dp, 14f, 12f)
private val QueueMetricsRoomy = QueueMetrics(78.dp, 50.dp, 42.dp, 52.dp, 18.dp, 36.dp, 20.dp, 14f, 12f)
private val QueueMetricsRoomyOneLine = QueueMetrics(64.dp, 44.dp, 42.dp, 44.dp, 18.dp, 36.dp, 20.dp, 14f, 12f)

internal fun queueMetrics(density: String, showSubtitle: Boolean): QueueMetrics = when (density) {
    NocturneThemeState.QUEUE_ROOMY -> if (showSubtitle) QueueMetricsRoomy else QueueMetricsRoomyOneLine
    NocturneThemeState.QUEUE_NORMAL -> if (showSubtitle) QueueMetricsNormal else QueueMetricsNormalOneLine
    else -> if (showSubtitle) QueueMetricsCompact else QueueMetricsCompactOneLine
}
