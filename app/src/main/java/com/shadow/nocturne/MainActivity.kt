package com.shadow.nocturne

import androidx.lifecycle.ViewModelProvider
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.shadow
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.shadow.nocturne.ui.theme.NocturneTheme
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.UiExtras

class MainActivity : ComponentActivity() {
    // Состояние приложения живёт в ViewModel и переживает пересоздание Activity.
    private val viewModel: NocturneViewModel by lazy {
        ViewModelProvider(this)[NocturneViewModel::class.java]
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExternalIntent(intent)
    }

    private fun handleExternalIntent(intent: android.content.Intent?) {
        val shortcutAction = intent?.action

        if (intent != null && shortcutAction != null && (shortcutAction == ACTION_RANDOM_MIX || shortcutAction == ACTION_LAST_PLAYLIST)) {
            intent.action = null
            viewModel.requestShortcut(shortcutAction)
            return
        }

        val uri = intent?.takeIf { it.action == android.content.Intent.ACTION_VIEW }?.data ?: return

        // Один интент обрабатывается один раз (после поворота экрана или возврата в приложение он не повторяется).
        intent.action = null
        viewModel.openExternalAudio(applicationContext, uri)
    }

    override fun onStart() {
        super.onStart()
        Diagnostics.event("Activity: onStart (интерфейс виден)")
    }

    override fun onStop() {
        super.onStop()
        Diagnostics.event("Activity: onStop (интерфейс скрыт)")
    }

    override fun onDestroy() {
        super.onDestroy()
        Diagnostics.event("Activity: onDestroy (смена конфигурации: $isChangingConfigurations)")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Diagnostics.install(applicationContext)
        LiveRecorder.init(applicationContext)
        ArtistGenres.attach(applicationContext)
        Discogs.attach(applicationContext)
        LastFm.attach(applicationContext)
        Diagnostics.mark("MainActivity.onCreate: начало")

        // Экран запуска Android 12+: анимированный знак (ic_splash_animated). Вызывать нужно до super.onCreate.
        // В конце заставка плавно растворяется, а не обрывается на первом кадре.
        installSplashScreen().setOnExitAnimationListener { provider ->
            // Знак слегка увеличивается, пока заставка растворяется.
            runCatching { provider.iconView.animate().scaleX(1.18f).scaleY(1.18f).setDuration(320L).start() }
            provider.view.animate()
                .alpha(0f)
                .setDuration(320L)
                .withEndAction { provider.remove() }
                .start()
        }

        // В отладочной сборке StrictMode пишет в Logcat (тег StrictMode) обращения к диску
        // и сети из главного потока: так видно, что именно тормозит запуск и интерфейс.
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            android.os.StrictMode.setThreadPolicy(
                android.os.StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build()
            )
        }

        // Трассировка последнего сбоя сохраняется и попадает в отчёт диагностики.
        CrashLog.install(applicationContext)

        // Файлы настроек читаются в фоне: если начать заранее, первое обращение к ним
        // не блокирует главный поток. Имена должны совпадать с теми, что открывает приложение.
        listOf(
            "nocturne_ui",
            "nocturne_daily_playlist",
            "nocturne_playlist_covers",
            "nocturne_history",
            "nocturne_playback"
        ).forEach { name -> getSharedPreferences(name, MODE_PRIVATE) }

        // База статистики открывается в фоне (при первом запуске в ней переносятся старые счётчики).
        Thread { StatsStore.get(applicationContext).readableDatabase }.start()

        // Плейлисты открываются в фоне: при первом запуске в базу переносится старый список.
        Thread { PlaylistRepository(applicationContext).warmUp() }.start()

        super.onCreate(savedInstanceState)
        AppIcons.applySplash(this)

        window.statusBarColor = AndroidColor.rgb(8, 8, 11)

        WindowCompat.getInsetsController(window, window.decorView)
            .isAppearanceLightStatusBars = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        UiExtras.load(applicationContext)
        NocturneThemeState.load(applicationContext)
        StyleProfiles.load(applicationContext)
        AppBackground.load(applicationContext)
        PlaybackOptions.load(applicationContext)
        OutputProfiles.start(applicationContext)

        setContent {
            NocturneTheme {
                NocturneApp(viewModel)
                WhatsNewOnStart()
            }
        }

        Diagnostics.mark("MainActivity.onCreate: интерфейс задан")

        // Запуск через «Открыть с помощью»; при восстановлении после смерти процесса интент повторно не обрабатывается.
        if (savedInstanceState == null) handleExternalIntent(intent)

        // Ярлыки публикуются в фоне: обращение к системному менеджеру не должно задерживать запуск.
        Thread { NocturneShortcuts.publish(applicationContext) }.start()

        // Первый кадр после запуска — точка отсчёта времени старта для диагностики.
        android.view.Choreographer.getInstance().postFrameCallback { Diagnostics.markFirstFrame() }
    }
}
