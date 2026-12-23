package com.shadow.nocturne

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Значки приложения. Каждый — `activity-alias` в манифесте; включён ровно один. Смена значка переключает
 * алиасы без перезапуска приложения (`DONT_KILL_APP`), лаунчер обновляет значок через несколько секунд.
 * Id и имя алиаса записаны в манифесте — не менять.
 */
internal enum class AppIcon(
    val alias: String,
    val title: String,
    val background: Int,
    val foreground: Int,
    val defaultEnabled: Boolean
) {
    Night("IconNight", "Ночь", R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground, true),
    Dawn("IconDawn", "Рассвет", R.drawable.ic_launcher_background_dawn, R.drawable.ic_launcher_foreground_dawn, false),
    Neon("IconNeon", "Неон", R.drawable.ic_launcher_background_neon, R.drawable.ic_launcher_foreground_neon, false),
    Light("IconLight", "День", R.drawable.ic_launcher_background_light, R.drawable.ic_launcher_foreground_light, false),
    Minimal("IconMinimal", "Минимал", R.drawable.ic_launcher_background_minimal, R.drawable.ic_launcher_foreground_minimal, false)
}

internal object AppIcons {
    private fun component(context: Context, icon: AppIcon) = ComponentName(context.packageName, "com.shadow.nocturne.${icon.alias}")

    private fun isEnabled(context: Context, icon: AppIcon): Boolean {
        return when (context.packageManager.getComponentEnabledSetting(component(context, icon))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> icon.defaultEnabled
        }
    }

    /** Значок, который сейчас включён (если по ошибке включено несколько — первый по списку). */
    fun current(context: Context): AppIcon = try {
        AppIcon.entries.firstOrNull { isEnabled(context, it) } ?: AppIcon.Night
    } catch (_: Throwable) {
        AppIcon.Night
    }

    /** Включает значок [target] и выключает остальные. Возвращает false, если система отказала. */
    /** Заставка следующих запусков берёт цвета и знак выбранного значка (Android 12+). */
    fun applySplash(activity: android.app.Activity, icon: AppIcon = current(activity)) {
        if (android.os.Build.VERSION.SDK_INT < 31) return
        activity.splashScreen.setSplashScreenTheme(
            when (icon) {
                AppIcon.Night -> R.style.Theme_Nocturne_Starting_Night
                AppIcon.Dawn -> R.style.Theme_Nocturne_Starting_Dawn
                AppIcon.Neon -> R.style.Theme_Nocturne_Starting_Neon
                AppIcon.Light -> R.style.Theme_Nocturne_Starting_Light
                AppIcon.Minimal -> R.style.Theme_Nocturne_Starting_Minimal
            }
        )
    }

    fun set(context: Context, target: AppIcon): Boolean {
        val pm = context.packageManager

        return try {
            // Сначала включаем новый, потом выключаем прежние: на экране не остаётся момента без значка.
            pm.setComponentEnabledSetting(component(context, target), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)

            AppIcon.entries.filter { it != target }.forEach {
                pm.setComponentEnabledSetting(component(context, it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }

            (context as? android.app.Activity)?.let { applySplash(it, target) }
            true
        } catch (_: Throwable) {
            false
        }
    }
}
