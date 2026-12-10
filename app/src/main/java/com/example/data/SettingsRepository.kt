package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiDifficulty
import com.example.model.AppSettings
import com.example.model.GraphicsQuality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "snake_arena_settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val MUSIC_VOLUME = floatPreferencesKey("music_volume")
        val SFX_VOLUME = floatPreferencesKey("sfx_volume")
        val GRAPHICS_QUALITY = stringPreferencesKey("graphics_quality")
        val AI_DIFFICULTY = stringPreferencesKey("ai_difficulty")
        val FLOATING_JOYSTICK = booleanPreferencesKey("floating_joystick")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            musicVolume = (prefs[Keys.MUSIC_VOLUME] ?: 0.65f).coerceIn(0f, 1f),
            sfxVolume = (prefs[Keys.SFX_VOLUME] ?: 0.85f).coerceIn(0f, 1f),
            graphicsQuality = GraphicsQuality.fromId(prefs[Keys.GRAPHICS_QUALITY] ?: GraphicsQuality.HIGH.id),
            aiDifficulty = AiDifficulty.fromId(prefs[Keys.AI_DIFFICULTY] ?: AiDifficulty.NORMAL.id),
            floatingJoystick = prefs[Keys.FLOATING_JOYSTICK] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
        )
    }

    suspend fun updateMusicVolume(volume: Float) {
        context.settingsDataStore.edit { it[Keys.MUSIC_VOLUME] = volume.coerceIn(0f, 1f) }
    }

    suspend fun updateSfxVolume(volume: Float) {
        context.settingsDataStore.edit { it[Keys.SFX_VOLUME] = volume.coerceIn(0f, 1f) }
    }

    suspend fun updateGraphicsQuality(quality: GraphicsQuality) {
        context.settingsDataStore.edit { it[Keys.GRAPHICS_QUALITY] = quality.id }
    }

    suspend fun updateAiDifficulty(difficulty: AiDifficulty) {
        context.settingsDataStore.edit { it[Keys.AI_DIFFICULTY] = difficulty.id }
    }

    suspend fun updateFloatingJoystick(floating: Boolean) {
        context.settingsDataStore.edit { it[Keys.FLOATING_JOYSTICK] = floating }
    }

    suspend fun updateHapticsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }
}
