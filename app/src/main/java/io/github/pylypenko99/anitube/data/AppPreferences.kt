package io.github.pylypenko99.anitube.data

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

enum class ThemeMode(val label: String) {
    SYSTEM("Авто"),
    LIGHT("Світла"),
    DARK("Темна"),
    AMOLED("AMOLED"),
}

enum class CatalogLayout(val label: String) {
    LIST("Список"),
    GRID("Сітка"),
}

class AppPreferences(private val prefs: SharedPreferences) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _autoplay = MutableStateFlow(prefs.getBoolean(KEY_AUTOPLAY, true))
    val autoplay: StateFlow<Boolean> = _autoplay.asStateFlow()

    private val _useExternalPlayer = MutableStateFlow(prefs.getBoolean(KEY_EXTERNAL_PLAYER, false))
    val useExternalPlayer: StateFlow<Boolean> = _useExternalPlayer.asStateFlow()

    private val _themeMode = MutableStateFlow(loadThemeMode())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _catalogLayout = MutableStateFlow(loadCatalogLayout())
    val catalogLayout: StateFlow<CatalogLayout> = _catalogLayout.asStateFlow()

    private val _notificationsEnabled = MutableStateFlow(prefs.getBoolean(KEY_NOTIFICATIONS, false))
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

    private val _searchHistory = MutableStateFlow(loadSearchHistory())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    fun setAutoplay(enabled: Boolean) {
        _autoplay.value = enabled
        prefs.edit { putBoolean(KEY_AUTOPLAY, enabled) }
    }

    fun setUseExternalPlayer(enabled: Boolean) {
        _useExternalPlayer.value = enabled
        prefs.edit { putBoolean(KEY_EXTERNAL_PLAYER, enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit { putString(KEY_THEME_MODE, mode.name) }
    }

    fun setCatalogLayout(layout: CatalogLayout) {
        _catalogLayout.value = layout
        prefs.edit { putString(KEY_CATALOG_LAYOUT, layout.name) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        _notificationsEnabled.value = enabled
        prefs.edit { putBoolean(KEY_NOTIFICATIONS, enabled) }
    }

    fun addSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val next = (listOf(trimmed) + _searchHistory.value.filterNot { it.equals(trimmed, ignoreCase = true) })
            .take(MAX_SEARCH_HISTORY)
        _searchHistory.value = next
        saveSearchHistory(next)
    }

    fun removeSearchQuery(query: String) {
        val next = _searchHistory.value.filterNot { it == query }
        _searchHistory.value = next
        saveSearchHistory(next)
    }

    fun clearSearchHistory() {
        _searchHistory.value = emptyList()
        prefs.edit { remove(KEY_SEARCH_HISTORY) }
    }

    private fun loadThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, null) ?: return ThemeMode.SYSTEM
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    private fun loadCatalogLayout(): CatalogLayout {
        val raw = prefs.getString(KEY_CATALOG_LAYOUT, null) ?: return CatalogLayout.LIST
        return CatalogLayout.entries.firstOrNull { it.name == raw } ?: CatalogLayout.LIST
    }

    private fun loadSearchHistory(): List<String> {
        val raw = prefs.getString(KEY_SEARCH_HISTORY, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    private fun saveSearchHistory(items: List<String>) {
        val encoded = json.encodeToString(ListSerializer(String.serializer()), items)
        prefs.edit { putString(KEY_SEARCH_HISTORY, encoded) }
    }

    companion object {
        private const val KEY_AUTOPLAY = "autoplay"
        private const val KEY_EXTERNAL_PLAYER = "use_external_player"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_CATALOG_LAYOUT = "catalog_layout"
        private const val KEY_NOTIFICATIONS = "notifications_enabled"
        private const val KEY_SEARCH_HISTORY = "search_history"
        private const val MAX_SEARCH_HISTORY = 15
    }
}
