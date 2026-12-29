package io.github.nrshafi.kerf.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.nrshafi.kerf.core.designsystem.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.kerfDataStore: DataStore<Preferences> by preferencesDataStore(name = "kerf_prefs")

data class KerfPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = true,
    val oledBlackEnabled: Boolean = false,
    val toolOrderIds: List<String> = emptyList(),
    val hiddenToolIds: Set<String> = emptySet(),
    val pinnedStartToolId: String? = null,
    val defaultImageQuality: Int = 85,
    val excludedFolderPaths: Set<String> = emptySet(),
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

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color_enabled")
        val KEY_OLED_BLACK = booleanPreferencesKey("oled_black_enabled")
        val KEY_TOOL_ORDER = stringPreferencesKey("tool_order_ids")
        val KEY_HIDDEN_TOOLS = stringSetPreferencesKey("hidden_tool_ids")
        val KEY_PINNED_START_TOOL = stringPreferencesKey("pinned_start_tool_id")
        val KEY_IMAGE_QUALITY = intPreferencesKey("default_image_quality")
        val KEY_EXCLUDED_FOLDERS = stringSetPreferencesKey("excluded_folder_paths")
    }
}
