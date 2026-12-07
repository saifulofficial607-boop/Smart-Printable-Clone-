package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.CleanMode
import com.example.model.ColorMode
import com.example.model.ExportDpi
import com.example.model.LayoutPreset
import com.example.model.PaperSize
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "smart_printable_prefs")

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val defaultPaperSize: PaperSize = PaperSize.A4,
    val defaultExportDpi: ExportDpi = ExportDpi.STANDARD_200,
    val defaultCleanMode: CleanMode = CleanMode.DEEP_CLEAN,
    val defaultColorMode: ColorMode = ColorMode.BLACK_AND_WHITE,
    val defaultPreset: LayoutPreset = LayoutPreset.SLIDES_6,
    val defaultShowBorders: Boolean = true,
    val defaultShowPageNumbers: Boolean = true
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PAPER_SIZE = stringPreferencesKey("paper_size")
        val EXPORT_DPI = stringPreferencesKey("export_dpi")
        val CLEAN_MODE = stringPreferencesKey("clean_mode")
        val COLOR_MODE = stringPreferencesKey("color_mode")
        val DEFAULT_PRESET = stringPreferencesKey("default_preset")
        val SHOW_BORDERS = booleanPreferencesKey("show_borders")
        val SHOW_PAGE_NUMBERS = booleanPreferencesKey("show_page_numbers")
    }

    val settingsFlow: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            defaultPaperSize = prefs[Keys.PAPER_SIZE]?.let { runCatching { PaperSize.valueOf(it) }.getOrNull() }
                ?: PaperSize.A4,
            defaultExportDpi = prefs[Keys.EXPORT_DPI]?.let { runCatching { ExportDpi.valueOf(it) }.getOrNull() }
                ?: ExportDpi.STANDARD_200,
            defaultCleanMode = prefs[Keys.CLEAN_MODE]?.let { runCatching { CleanMode.valueOf(it) }.getOrNull() }
                ?: CleanMode.DEEP_CLEAN,
            defaultColorMode = prefs[Keys.COLOR_MODE]?.let { runCatching { ColorMode.valueOf(it) }.getOrNull() }
                ?: ColorMode.BLACK_AND_WHITE,
            defaultPreset = prefs[Keys.DEFAULT_PRESET]?.let { runCatching { LayoutPreset.valueOf(it) }.getOrNull() }
                ?: LayoutPreset.SLIDES_6,
            defaultShowBorders = prefs[Keys.SHOW_BORDERS] ?: true,
            defaultShowPageNumbers = prefs[Keys.SHOW_PAGE_NUMBERS] ?: true
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultPaperSize(size: PaperSize) {
        context.settingsDataStore.edit { it[Keys.PAPER_SIZE] = size.name }
    }

    suspend fun setDefaultExportDpi(dpi: ExportDpi) {
        context.settingsDataStore.edit { it[Keys.EXPORT_DPI] = dpi.name }
    }

    suspend fun setDefaultCleanMode(mode: CleanMode) {
        context.settingsDataStore.edit { it[Keys.CLEAN_MODE] = mode.name }
    }

    suspend fun setDefaultColorMode(mode: ColorMode) {
        context.settingsDataStore.edit { it[Keys.COLOR_MODE] = mode.name }
    }

    suspend fun setDefaultPreset(preset: LayoutPreset) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_PRESET] = preset.name }
    }

    suspend fun setDefaultShowBorders(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SHOW_BORDERS] = enabled }
    }

    suspend fun setDefaultShowPageNumbers(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SHOW_PAGE_NUMBERS] = enabled }
    }
}
