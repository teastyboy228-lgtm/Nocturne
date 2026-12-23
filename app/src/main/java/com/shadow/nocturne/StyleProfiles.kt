package com.shadow.nocturne

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shadow.nocturne.ui.theme.NocturneThemeState
import com.shadow.nocturne.ui.theme.UiExtras
import org.json.JSONArray
import org.json.JSONObject

/** Сохранённый комплект оформления. [values] — записи настроек по файлам: «файл» → «ключ» → значение. */
internal class StyleProfile(val id: String, val name: String, val values: JSONObject)

/**
 * Профили оформления: комплект настроек (тема, акцент, прозрачность, очередь, плеер, скругления, шрифты…)
 * под именем, который переключается одним касанием. Профиль хранит копию файлов настроек `nocturne_ui`
 * и `nocturne_ui2`, поэтому новые настройки попадают в профили без доработки. В профиль не входят
 * расписание автотемы и фоновая картинка (это файл, а не настройка).
 */
internal object StyleProfiles {
    private const val PREFS = "nocturne_profiles"
    private const val KEY_LIST = "list"
    private const val KEY_ACTIVE = "active"
    private const val MAX_PROFILES = 12
    private const val MAX_NAME = 24

    // Какие файлы настроек входят в профиль и какие ключи из них не берутся.
    private val sources = mapOf(
        "nocturne_ui" to emptySet<String>(),
        UiExtras.PREFS to setOf(UiExtras.KEY_DAY_START, UiExtras.KEY_NIGHT_START)
    )

    val profiles = mutableStateListOf<StyleProfile>()

    /** Профиль, применённый последним (метка в списке), или null. */
    var activeId by mutableStateOf<String?>(null)
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        profiles.clear()
        activeId = prefs.getString(KEY_ACTIVE, null)

        try {
            val array = JSONArray(prefs.getString(KEY_LIST, "[]"))

            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)

                profiles.add(StyleProfile(item.getString("id"), item.getString("name"), item.getJSONObject("values")))
            }
        } catch (_: Exception) {
            profiles.clear()
        }

        if (profiles.none { it.id == activeId }) activeId = null
    }

    /** Снимок текущих настроек. */
    private fun snapshot(context: Context): JSONObject {
        val root = JSONObject()

        sources.forEach { (file, skip) ->
            val entries = JSONObject()

            context.getSharedPreferences(file, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                if (key in skip) return@forEach

                // Тип сохраняется рядом со значением: Float и Int в JSON иначе неразличимы.
                val typed = JSONObject()

                when (value) {
                    is Boolean -> typed.put("t", "b").put("v", value)
                    is Int -> typed.put("t", "i").put("v", value)
                    is Float -> typed.put("t", "f").put("v", value.toDouble())
                    is Long -> typed.put("t", "l").put("v", value)
                    is String -> typed.put("t", "s").put("v", value)
                    else -> return@forEach
                }

                entries.put(key, typed)
            }

            root.put(file, entries)
        }

        return root
    }

    /** Сохраняет текущее оформление под именем; профиль с тем же именем перезаписывается. Возвращает его id. */
    fun saveCurrent(context: Context, rawName: String): String? {
        val name = rawName.trim().take(MAX_NAME)

        if (name.isEmpty()) return null

        val existing = profiles.indexOfFirst { it.name.equals(name, ignoreCase = true) }

        if (existing < 0 && profiles.size >= MAX_PROFILES) return null

        val profile = StyleProfile(
            id = if (existing >= 0) profiles[existing].id else "p" + System.currentTimeMillis().toString(36),
            name = name,
            values = snapshot(context)
        )

        if (existing >= 0) profiles[existing] = profile else profiles.add(profile)

        activeId = profile.id
        persist(context)
        return profile.id
    }

    /** Применяет профиль: настройки перезаписываются целиком, интерфейс меняется сразу. */
    fun apply(context: Context, id: String) {
        val profile = profiles.firstOrNull { it.id == id } ?: return

        sources.forEach { (file, skip) ->
            val editor = context.getSharedPreferences(file, Context.MODE_PRIVATE).edit()
            val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)

            // Свои ключи расписания остаются, всё остальное заменяется значениями профиля.
            prefs.all.keys.filter { it !in skip }.forEach { editor.remove(it) }

            val entries = profile.values.optJSONObject(file)

            entries?.keys()?.forEach { key ->
                val typed = entries.optJSONObject(key) ?: return@forEach

                when (typed.optString("t")) {
                    "b" -> editor.putBoolean(key, typed.optBoolean("v"))
                    "i" -> editor.putInt(key, typed.optInt("v"))
                    "f" -> editor.putFloat(key, typed.optDouble("v").toFloat())
                    "l" -> editor.putLong(key, typed.optLong("v"))
                    "s" -> editor.putString(key, typed.optString("v"))
                }
            }

            editor.apply()
        }

        NocturneThemeState.load(context)
        UiExtras.load(context)

        activeId = id
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ACTIVE, id).apply()
    }

    fun delete(context: Context, id: String) {
        profiles.removeAll { it.id == id }

        if (activeId == id) activeId = null

        persist(context)
    }

    fun rename(context: Context, id: String, rawName: String) {
        val name = rawName.trim().take(MAX_NAME)
        val index = profiles.indexOfFirst { it.id == id }

        if (name.isEmpty() || index < 0) return

        profiles[index] = StyleProfile(id, name, profiles[index].values)
        persist(context)
    }

    private fun persist(context: Context) {
        val array = JSONArray()

        profiles.forEach { profile ->
            array.put(JSONObject().put("id", profile.id).put("name", profile.name).put("values", profile.values))
        }

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LIST, array.toString())
            .putString(KEY_ACTIVE, activeId)
            .apply()
    }
}
