package com.chiranth7.vaultx.core

import org.json.JSONArray

enum class ThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromStorage(raw: String?): ThemeMode = when (raw) {
            "light" -> LIGHT
            "dark" -> DARK
            else -> SYSTEM
        }
    }
}

enum class FavoriteIconStyle(
    val storageValue: String,
    val label: String,
    val filledIcon: String,
    val outlineIcon: String
) {
    STAR("star", "Star", "star", "star-outline"),
    HEART("heart", "Heart", "heart", "heart-outline"),
    BOOKMARK("bookmark", "Bookmark", "bookmark", "bookmark-outline"),
    SPARKLES("sparkles", "Sparkle", "sparkles", "sparkles-outline");

    companion object {
        fun fromStorage(raw: String?): FavoriteIconStyle =
            entries.find { it.storageValue == raw } ?: STAR
    }
}

enum class FavoriteAccentColor(
    val storageValue: String,
    val label: String,
    val colorHex: Long
) {
    AMBER("amber", "Yellow", 0xFFF59E0B),
    RED("red", "Red", 0xFFEF4444),
    ROSE("rose", "Pink", 0xFFEC4899),
    BLUE("blue", "Blue", 0xFF3B7DED),
    GREEN("green", "Green", 0xFF10B981),
    PURPLE("purple", "Purple", 0xFF8B5CF6);

    companion object {
        fun fromStorage(raw: String?): FavoriteAccentColor =
            entries.find { it.storageValue == raw } ?: AMBER
    }
}

class VaultPreferences(private val store: KeyValueStore) {
    fun getThemeMode(): ThemeMode = ThemeMode.fromStorage(store.getItem(KEY_THEME_MODE))
    fun setThemeMode(mode: ThemeMode) = store.setItem(KEY_THEME_MODE, mode.storageValue)

    fun getShowSolidBorders(): Boolean = store.getItem(KEY_SHOW_BORDERS) == "true"
    fun setShowSolidBorders(show: Boolean) = store.setItem(KEY_SHOW_BORDERS, if (show) "true" else "false")

    fun getAutoLockMinutes(): Int = store.getItem(KEY_AUTO_LOCK_TIMER)?.toIntOrNull() ?: 5
    fun setAutoLockMinutes(minutes: Int) = store.setItem(KEY_AUTO_LOCK_TIMER, minutes.toString())

    fun getActiveWorkspace(): String = VaultData.normalizeWorkspaceName(store.getItem(KEY_ACTIVE_WORKSPACE))
    fun setActiveWorkspace(workspace: String) = store.setItem(KEY_ACTIVE_WORKSPACE, VaultData.normalizeWorkspaceName(workspace))

    fun getClipboardClearSeconds(): Int {
        val v = store.getItem(KEY_CLIPBOARD_CLEAR_SECONDS)?.toIntOrNull()
        return if (v != null && v >= 0) v else DEFAULT_CLIPBOARD_CLEAR_SECONDS
    }

    fun setClipboardClearSeconds(seconds: Int) = store.setItem(KEY_CLIPBOARD_CLEAR_SECONDS, seconds.toString())

    fun isBlockScreenshotsEnabled(): Boolean = store.getItem(KEY_BLOCK_SCREENSHOTS) != "false"
    fun setBlockScreenshotsEnabled(enabled: Boolean) = store.setItem(KEY_BLOCK_SCREENSHOTS, enabled.toString())

    fun getDefaultDeleteCategory(): String =
        store.getItem(Categories.DEFAULT_DELETE_CATEGORY_KEY)?.takeIf { it.isNotBlank() } ?: "google"

    fun setDefaultDeleteCategory(catId: String) = store.setItem(Categories.DEFAULT_DELETE_CATEGORY_KEY, catId)

    fun getRecentSearches(): List<String> {
        val raw = store.getItem(KEY_RECENT_SEARCHES) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "")
                    if (s.isNotBlank()) add(s)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun setRecentSearches(list: List<String>) {
        store.setItem(KEY_RECENT_SEARCHES, JSONArray(list.take(5)).toString())
    }

    fun getLastSeenVersionCode(): Int = store.getItem(KEY_LAST_SEEN_VERSION_CODE)?.toIntOrNull() ?: 0
    fun setLastSeenVersionCode(code: Int) = store.setItem(KEY_LAST_SEEN_VERSION_CODE, code.toString())
    fun shouldShowWhatsNew(currentVersionCode: Int): Boolean = getLastSeenVersionCode() < currentVersionCode

    fun getFavoriteIconStyle(): FavoriteIconStyle =
        FavoriteIconStyle.fromStorage(store.getItem(KEY_FAVORITE_ICON))

    fun setFavoriteIconStyle(style: FavoriteIconStyle) =
        store.setItem(KEY_FAVORITE_ICON, style.storageValue)

    fun getFavoriteAccentColor(): FavoriteAccentColor =
        FavoriteAccentColor.fromStorage(store.getItem(KEY_FAVORITE_COLOR))

    fun setFavoriteAccentColor(color: FavoriteAccentColor) =
        store.setItem(KEY_FAVORITE_COLOR, color.storageValue)

    fun clearAllPreferencesAndSearch() {
        listOf(
            KEY_THEME_MODE,
            KEY_SHOW_BORDERS,
            KEY_DOUBLE_TAP_LOCK,
            KEY_AUTO_LOCK_TIMER,
            KEY_ACTIVE_WORKSPACE,
            KEY_CLIPBOARD_CLEAR_SECONDS,
            KEY_BLOCK_SCREENSHOTS,
            KEY_RECENT_SEARCHES,
            KEY_LAST_SEEN_VERSION_CODE,
            KEY_FAVORITE_ICON,
            KEY_FAVORITE_COLOR,
            Categories.DEFAULT_DELETE_CATEGORY_KEY,
            AutoBackupManager.KEY_LAST_BACKUP_DATE
        ).forEach { runCatching { store.deleteItemCommitted(it) } }
    }

    companion object {
        const val KEY_THEME_MODE = "theme_mode_v1"
        const val KEY_SHOW_BORDERS = "show_solid_borders_v1"
        const val KEY_AUTO_LOCK_TIMER = "auto_lock_timer"
        const val KEY_ACTIVE_WORKSPACE = "vaultx_active_workspace"
        const val KEY_CLIPBOARD_CLEAR_SECONDS = "vaultx_clipboard_clear_seconds"
        const val KEY_BLOCK_SCREENSHOTS = "block_screenshots"
        const val KEY_DOUBLE_TAP_LOCK = "double_tap_lock"
        const val KEY_RECENT_SEARCHES = "recent_searches"
        const val KEY_LAST_SEEN_VERSION_CODE = "vaultx_last_seen_version_code"
        const val KEY_FAVORITE_ICON = "vaultx_favorite_icon_v1"
        const val KEY_FAVORITE_COLOR = "vaultx_favorite_color_v1"
        const val DEFAULT_CLIPBOARD_CLEAR_SECONDS = 45
    }
}
