@file:OptIn(UnstableApi::class)

package com.shadow.nocturne

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.CommandButton
import androidx.media3.common.C
import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import androidx.media3.session.MediaSession
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Callable
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject
import com.shadow.nocturne.PlaybackService.Companion.ACTION_APPLY_OPTIONS
import com.shadow.nocturne.PlaybackService.Companion.ACTION_EXTEND_SLEEP
import com.shadow.nocturne.PlaybackService.Companion.ACTION_NEXT_TRACK
import com.shadow.nocturne.PlaybackService.Companion.ACTION_SET_PAUSE_AT_END
import com.shadow.nocturne.PlaybackService.Companion.ACTION_SET_SHUFFLE_ORDER
import com.shadow.nocturne.PlaybackService.Companion.ACTION_SET_SLEEP_TIMER
import com.shadow.nocturne.PlaybackService.Companion.KEY_PAUSE_AT_END
import com.shadow.nocturne.PlaybackService.Companion.KEY_SHUFFLE_ENABLED
import com.shadow.nocturne.PlaybackService.Companion.KEY_SHUFFLE_ORDER
import com.shadow.nocturne.PlaybackService.Companion.KEY_SLEEP_MINUTES
import com.shadow.nocturne.PlaybackService.Companion.SLEEP_AFTER_TRACK

@OptIn(UnstableApi::class)

/** Обработчик команд медиасессии: каталог для Android Auto и пользовательские команды приложения. */
internal fun PlaybackService.buildSessionCallback(): MediaLibrarySession.Callback = object : MediaLibrarySession.Callback {
        @UnstableApi
        override fun onConnectAsync(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.ConnectionResult> {
            val commands =
                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(shuffleOrderCommand)
                    .add(pauseAtEndCommand)
                    .add(nextTrackCommand)
                    .add(applyOptionsCommand)
                    .add(sleepTimerCommand)
                    .add(SessionCommand(ACTION_EXTEND_SLEEP, Bundle.EMPTY))
                    .build()

            val result =
                MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(commands)
                    .build()

            return Futures.immediateFuture(result)
        }

        // Журнал команд плееру от интерфейса, уведомления и внешних устройств: по нему видно, кто и когда
        // прервал наложение (пропуск, перемотка, правка очереди).
        override fun onPlayerCommandRequest(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            playerCommand: Int
        ): Int {
            ServiceDiagnostics.onCommand(playerCommand, controller.packageName)

            return SessionResult.RESULT_SUCCESS
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(libraryTree.root(), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            browseExecutor.submit(Callable<LibraryResult<ImmutableList<MediaItem>>> {
                guarded<ImmutableList<MediaItem>> {
                    val list = libraryTree.children(parentId)
                        ?: return@guarded LibraryResult.ofError<ImmutableList<MediaItem>>(LibraryResult.RESULT_ERROR_BAD_VALUE)
                    val from = (page.toLong() * pageSize).coerceIn(0L, list.size.toLong()).toInt()
                    val to = if (pageSize <= 0) list.size else (from.toLong() + pageSize).coerceAtMost(list.size.toLong()).toInt()

                    LibraryResult.ofItemList(ImmutableList.copyOf(list.subList(from, to)), params)
                }
            })

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> =
            browseExecutor.submit(Callable<LibraryResult<MediaItem>> {
                guarded<MediaItem> {
                    val item = libraryTree.item(mediaId)
                        ?: return@guarded LibraryResult.ofError<MediaItem>(LibraryResult.RESULT_ERROR_BAD_VALUE)

                    LibraryResult.ofItem(item, null)
                }
            })

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> =
            browseExecutor.submit(Callable<LibraryResult<Void>> {
                guarded<Void> {
                    val count = libraryTree.search(query).size

                    handler.post { session.notifySearchResultChanged(browser, query, count, params) }
                    LibraryResult.ofVoid()
                }
            })

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            browseExecutor.submit(Callable<LibraryResult<ImmutableList<MediaItem>>> {
                guarded<ImmutableList<MediaItem>> {
                    val found = libraryTree.search(query)
                    val from = (page.toLong() * pageSize).coerceIn(0L, found.size.toLong()).toInt()
                    val to = if (pageSize <= 0) found.size else (from.toLong() + pageSize).coerceAtMost(found.size.toLong()).toInt()
                    val items = found.subList(from, to).map { it.toPlayableMediaItem() }

                    LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
                }
            })

        // Элементы каталога и голосовые запросы приходят без адреса файла: здесь они превращаются в очередь.
        // Свои запросы приложения (с адресом) проходят без изменений.
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            if (mediaItems.all { it.localConfiguration != null }) {
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs)
                )
            }

            return browseExecutor.submit(Callable<MediaSession.MediaItemsWithStartPosition> {
                val resolved = libraryTree.resolve(mediaItems, startIndex)
                    ?: throw UnsupportedOperationException("Запрошенное не найдено в библиотеке")

                MediaSession.MediaItemsWithStartPosition(resolved.items, resolved.startIndex, startPositionMs)
            })
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            if (mediaItems.all { it.localConfiguration != null }) return Futures.immediateFuture(mediaItems)

            return browseExecutor.submit(Callable<MutableList<MediaItem>> {
                libraryTree.resolve(mediaItems, 0)?.items?.toMutableList()
                    ?: throw UnsupportedOperationException("Запрошенное не найдено в библиотеке")
            })
        }

        @OptIn(UnstableApi::class)
        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == ACTION_NEXT_TRACK) {
                val activePlayer = session.player
                val count = activePlayer.mediaItemCount

                if (count == 0) {
                    return Futures.immediateFuture(
                        SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE)
                    )
                }

                val nextIndex = activePlayer.nextMediaItemIndex

                if (nextIndex != C.INDEX_UNSET) {
                    activePlayer.seekToNextMediaItem()
                } else {
                    val firstIndex =
                        activePlayer.currentTimeline.getFirstWindowIndex(
                            activePlayer.shuffleModeEnabled
                        )

                    if (firstIndex != C.INDEX_UNSET) {
                        activePlayer.seekTo(firstIndex, 0L)
                        activePlayer.play()
                    }
                }

                return Futures.immediateFuture(
                    SessionResult(SessionResult.RESULT_SUCCESS)
                )
            }

            if (customCommand.customAction == ACTION_SET_PAUSE_AT_END) {
                // Режим «остановить после текущей песни».
                pauseAtEndBase = args.getBoolean(KEY_PAUSE_AT_END, false)
                updatePauseAtEnd()

                return Futures.immediateFuture(
                    SessionResult(SessionResult.RESULT_SUCCESS)
                )
            }

            if (customCommand.customAction == ACTION_APPLY_OPTIONS) {
                // Скорость, пропуск тишины и эквалайзер: значения лежат в PlaybackOptions.
                player?.let { applyPlaybackOptions(it) }

                return Futures.immediateFuture(
                    SessionResult(SessionResult.RESULT_SUCCESS)
                )
            }

            if (customCommand.customAction == ACTION_EXTEND_SLEEP) {
                val leftMs = PlaybackOptions.sleepEndsAt - SystemClock.elapsedRealtime()
                if (leftMs > 0L) startSleepTimer((leftMs / 60_000L).toInt() + 10)

                return Futures.immediateFuture(
                    SessionResult(SessionResult.RESULT_SUCCESS)
                )
            }

            if (customCommand.customAction == ACTION_SET_SLEEP_TIMER) {
                when (val minutes = args.getInt(KEY_SLEEP_MINUTES, 0)) {
                    0 -> cancelSleepTimer()
                    SLEEP_AFTER_TRACK -> startSleepAfterTrack()
                    else -> startSleepTimer(minutes)
                }

                return Futures.immediateFuture(
                    SessionResult(SessionResult.RESULT_SUCCESS)
                )
            }

            if (customCommand.customAction != ACTION_SET_SHUFFLE_ORDER) {
                return Futures.immediateFuture(
                    SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED)
                )
            }

            val activePlayer = session.player as? ExoPlayer
            val indices = args.getIntArray(KEY_SHUFFLE_ORDER)
            val enabled = args.getBoolean(KEY_SHUFFLE_ENABLED, false)

            if (activePlayer == null || indices == null) {
                return Futures.immediateFuture(
                    SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE)
                )
            }

            val count = activePlayer.mediaItemCount

            val validOrder =
                indices.size == count &&
                        indices.toSet().size == count &&
                        indices.all { it in 0 until count }

            if (!enabled) activePlayer.shuffleModeEnabled = false

            if (!validOrder) {
                return Futures.immediateFuture(
                    SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE)
                )
            }

            activePlayer.setShuffleOrder(
                DefaultShuffleOrder(indices, System.nanoTime())
            )
            activePlayer.shuffleModeEnabled = enabled

            // Очередь и позиция сохраняются в порядке воспроизведения: он изменился.
            lastSavedIndex = -1
            scheduleQueueSave()

            return Futures.immediateFuture(
                SessionResult(SessionResult.RESULT_SUCCESS)
            )
        }
    }
