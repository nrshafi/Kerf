package io.github.nrshafi.kerf.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.nrshafi.kerf.core.designsystem.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.kerfDataStore: DataStore<Preferences> by preferencesDataStore(name = "kerf_prefs")

data class LightPreferences(
    val defaultLedStrength: Int = 0,
    val screenColorArgb: Int = 0xFFFFFFFF.toInt(),
    val screenKelvin: Int = 4500,
    val screenBrightness: Float = 0.85f,
    val strobeBpm: Int = 120,
    val morseWpm: Int = 12,
    val autoOffMinutes: Int = 0,
    val batteryGuardPercent: Int = 0,
    val favoriteSwatches: Set<String> = emptySet(),
)

data class KerfPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = true,
    val oledBlackEnabled: Boolean = false,
    val toolOrderIds: List<String> = emptyList(),
    val hiddenToolIds: Set<String> = emptySet(),
    val pinnedStartToolId: String? = null,
    val defaultImageQuality: Int = 85,
    val excludedFolderPaths: Set<String> = emptySet(),
    val light: LightPreferences = LightPreferences(),
)

class AppPreferencesRepository(
    context: Context,
) {
    private val dataStore: DataStore<Preferences> = context.applicationContext.kerfDataStore

    val preferencesFlow: Flow<KerfPreferences> = dataStore.data.map { prefs ->
        KerfPreferences(
            themeMode = prefs[KEY_THEME_MODE]
                ?.let { raw -> ThemeMode.entries.firstOrNull { it.name == raw } }
                ?: ThemeMode.SYSTEM,
            dynamicColorEnabled = prefs[KEY_DYNAMIC_COLOR] ?: true,
            oledBlackEnabled = prefs[KEY_OLED_BLACK] ?: false,
            toolOrderIds = prefs[KEY_TOOL_ORDER]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList(),
            hiddenToolIds = prefs[KEY_HIDDEN_TOOLS] ?: emptySet(),
            pinnedStartToolId = prefs[KEY_PINNED_START_TOOL]?.takeIf { it.isNotBlank() },
            defaultImageQuality = (prefs[KEY_IMAGE_QUALITY] ?: 85).coerceIn(10, 100),
            excludedFolderPaths = prefs[KEY_EXCLUDED_FOLDERS] ?: emptySet(),
            light = LightPreferences(
                defaultLedStrength = (prefs[KEY_LIGHT_LED_STRENGTH] ?: 0).coerceAtLeast(0),
                screenColorArgb = prefs[KEY_LIGHT_SCREEN_COLOR] ?: 0xFFFFFFFF.toInt(),
                screenKelvin = (prefs[KEY_LIGHT_KELVIN] ?: 4500).coerceIn(1800, 9000),
                screenBrightness = (prefs[KEY_LIGHT_BRIGHTNESS] ?: 0.85f).coerceIn(0.05f, 1.0f),
                strobeBpm = (prefs[KEY_LIGHT_STROBE_BPM] ?: 120).coerceIn(10, 600),
                morseWpm = (prefs[KEY_LIGHT_MORSE_WPM] ?: 12).coerceIn(5, 25),
                autoOffMinutes = (prefs[KEY_LIGHT_AUTO_OFF_MIN] ?: 0).coerceIn(0, 240),
                batteryGuardPercent = prefs[KEY_LIGHT_BATTERY_GUARD] ?: 0,
                favoriteSwatches = prefs[KEY_LIGHT_FAVORITES] ?: emptySet(),
            ),
        )
    }

    suspend fun readCurrentPreferences(): KerfPreferences = preferencesFlow.first()

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs -> prefs[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setOledBlackEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_OLED_BLACK] = enabled }
    }

    suspend fun setToolOrderIds(orderIds: List<String>) {
        dataStore.edit { prefs -> prefs[KEY_TOOL_ORDER] = orderIds.joinToString(",") }
    }

    suspend fun setHiddenToolIds(hiddenIds: Set<String>) {
        dataStore.edit { prefs -> prefs[KEY_HIDDEN_TOOLS] = hiddenIds }
    }

    suspend fun setPinnedStartToolId(toolId: String?) {
        dataStore.edit { prefs ->
            if (toolId.isNullOrBlank()) {
                prefs.remove(KEY_PINNED_START_TOOL)
            } else {
                prefs[KEY_PINNED_START_TOOL] = toolId
            }
        }
    }

    suspend fun setDefaultImageQuality(quality: Int) {
        dataStore.edit { prefs -> prefs[KEY_IMAGE_QUALITY] = quality.coerceIn(10, 100) }
    }

    suspend fun addExcludedFolder(normalizedPath: String) {
        val clean = normalizedPath.trim()
        if (clean.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_EXCLUDED_FOLDERS] ?: emptySet()
            prefs[KEY_EXCLUDED_FOLDERS] = current + clean
        }
    }

    suspend fun removeExcludedFolder(normalizedPath: String) {
        val clean = normalizedPath.trim()
        dataStore.edit { prefs ->
            val current = prefs[KEY_EXCLUDED_FOLDERS] ?: emptySet()
            prefs[KEY_EXCLUDED_FOLDERS] = current - clean
        }
    }

    suspend fun setLightLedStrength(level: Int) {
        dataStore.edit { prefs -> prefs[KEY_LIGHT_LED_STRENGTH] = level.coerceAtLeast(0) }
    }

    suspend fun setLightScreenColor(argb: Int, kelvin: Int? = null) {
        dataStore.edit { prefs ->
            prefs[KEY_LIGHT_SCREEN_COLOR] = argb
            if (kelvin != null) {
                prefs[KEY_LIGHT_KELVIN] = kelvin.coerceIn(1800, 9000)
            }
        }
    }

    suspend fun setLightScreenBrightness(brightness: Float) {
        dataStore.edit { prefs -> prefs[KEY_LIGHT_BRIGHTNESS] = brightness.coerceIn(0.05f, 1.0f) }
    }

    suspend fun setLightStrobeBpm(bpm: Int) {
        dataStore.edit { prefs -> prefs[KEY_LIGHT_STROBE_BPM] = bpm.coerceIn(10, 600) }
    }

    suspend fun setLightMorseWpm(wpm: Int) {
        dataStore.edit { prefs -> prefs[KEY_LIGHT_MORSE_WPM] = wpm.coerceIn(5, 25) }
    }

    suspend fun setLightAutoOffMinutes(minutes: Int) {
        dataStore.edit { prefs -> prefs[KEY_LIGHT_AUTO_OFF_MIN] = minutes.coerceIn(0, 240) }
    }

    suspend fun setLightBatteryGuardPercent(percent: Int) {
        dataStore.edit { prefs -> prefs[KEY_LIGHT_BATTERY_GUARD] = percent.coerceIn(0, 50) }
    }

    suspend fun setLightFavoriteSwatches(hexSwatches: Set<String>) {
        dataStore.edit { prefs -> prefs[KEY_LIGHT_FAVORITES] = hexSwatches }
    }

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color_enabled")
        val KEY_OLED_BLACK = booleanPreferencesKey("oled_black_enabled")
        val KEY_TOOL_ORDER = stringPreferencesKey("tool_order_ids")
        val KEY_HIDDEN_TOOLS = stringSetPreferencesKey("hidden_tool_ids")
        val KEY_PINNED_START_TOOL = stringPreferencesKey("pinned_start_tool_id")
        val KEY_IMAGE_QUALITY = intPreferencesKey("default_image_quality")
        val KEY_EXCLUDED_FOLDERS = stringSetPreferencesKey("excluded_folder_paths")
        val KEY_LIGHT_LED_STRENGTH = intPreferencesKey("light_default_led_strength")
        val KEY_LIGHT_SCREEN_COLOR = intPreferencesKey("light_screen_color_argb")
        val KEY_LIGHT_KELVIN = intPreferencesKey("light_screen_kelvin")
        val KEY_LIGHT_BRIGHTNESS = floatPreferencesKey("light_screen_brightness")
        val KEY_LIGHT_STROBE_BPM = intPreferencesKey("light_strobe_bpm")
        val KEY_LIGHT_MORSE_WPM = intPreferencesKey("light_morse_wpm")
        val KEY_LIGHT_AUTO_OFF_MIN = intPreferencesKey("light_auto_off_minutes")
        val KEY_LIGHT_BATTERY_GUARD = intPreferencesKey("light_battery_guard_percent")
        val KEY_LIGHT_FAVORITES = stringSetPreferencesKey("light_favorite_swatches")
    }
}
