package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppThemeMode
import com.example.data.model.ReaderPaperMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.folioDataStore: DataStore<Preferences> by preferencesDataStore(name = "folio_prefs")

data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val readerPaperMode: ReaderPaperMode = ReaderPaperMode.PAPER,
    val fontScale: Float = 1.0f,
    val onboardingCompleted: Boolean = false,
    val isLoaded: Boolean = false
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val READER_PAPER_MODE = stringPreferencesKey("reader_paper_mode")
        val FONT_SCALE = floatPreferencesKey("font_scale")
        val SAMPLES_PURGED = booleanPreferencesKey("samples_purged_v1")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed_v1")
    }

    val preferencesFlow: Flow<UserPreferences> = context.folioDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
            ?: AppThemeMode.LIGHT
        val paper = prefs[Keys.READER_PAPER_MODE]?.let { runCatching { ReaderPaperMode.valueOf(it) }.getOrNull() }
            ?: ReaderPaperMode.PAPER
        val scale = (prefs[Keys.FONT_SCALE] ?: 1.0f).coerceIn(0.8f, 1.6f)
        val onboardingDone = prefs[Keys.ONBOARDING_COMPLETED] == true
        UserPreferences(
            themeMode = theme,
            readerPaperMode = paper,
            fontScale = scale,
            onboardingCompleted = onboardingDone,
            isLoaded = true
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.folioDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setReaderPaperMode(mode: ReaderPaperMode) {
        context.folioDataStore.edit { it[Keys.READER_PAPER_MODE] = mode.name }
    }

    suspend fun setFontScale(scale: Float) {
        context.folioDataStore.edit { it[Keys.FONT_SCALE] = scale.coerceIn(0.8f, 1.6f) }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.folioDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun isSamplesPurged(): Boolean {
        return context.folioDataStore.data.first()[Keys.SAMPLES_PURGED] == true
    }

    suspend fun markSamplesPurged() {
        context.folioDataStore.edit { it[Keys.SAMPLES_PURGED] = true }
    }
}
