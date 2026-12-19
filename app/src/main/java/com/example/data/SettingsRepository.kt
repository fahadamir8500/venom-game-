package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiDifficulty
import com.example.model.AppSettings
import com.example.model.GraphicsQuality
import com.example.model.SkillCatalog
import com.example.model.SkillType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "snake_arena_settings")

interface SettingsStore {
    val settingsFlow: Flow<AppSettings>
    suspend fun updateMusicVolume(volume: Float)
    suspend fun updateSfxVolume(volume: Float)
    suspend fun updateGraphicsQuality(quality: GraphicsQuality)
    suspend fun updateAiDifficulty(difficulty: AiDifficulty)
    suspend fun updateFloatingJoystick(floating: Boolean)
    suspend fun updateHapticsEnabled(enabled: Boolean)
    suspend fun getLastDailyRewardAtMs(): Long
    suspend fun updateLastDailyRewardAtMs(timestampMs: Long)
    suspend fun updateSkillLevels(levels: Map<SkillType, Int>) {}
}

class SettingsRepository(private val context: Context) : SettingsStore {
    private object Keys {
        val MUSIC_VOLUME = floatPreferencesKey("music_volume")
        val SFX_VOLUME = floatPreferencesKey("sfx_volume")
        val GRAPHICS_QUALITY = stringPreferencesKey("graphics_quality")
        val AI_DIFFICULTY = stringPreferencesKey("ai_difficulty")
        val FLOATING_JOYSTICK = booleanPreferencesKey("floating_joystick")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        // Stores when the player last claimed the 24-hour Daily Reward
        val LAST_DAILY_REWARD_AT_MS = longPreferencesKey("last_daily_reward_at_ms")
        val SKILL_LEVELS = stringPreferencesKey("skill_levels_csv")
    }

    override val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
            AppSettings(
                musicVolume = (prefs[Keys.MUSIC_VOLUME] ?: 0.65f).coerceIn(0f, 1f),
                sfxVolume = (prefs[Keys.SFX_VOLUME] ?: 0.85f).coerceIn(0f, 1f),
                graphicsQuality = GraphicsQuality.fromId(prefs[Keys.GRAPHICS_QUALITY] ?: GraphicsQuality.HIGH.id),
                aiDifficulty = AiDifficulty.fromId(prefs[Keys.AI_DIFFICULTY] ?: AiDifficulty.NORMAL.id),
                floatingJoystick = prefs[Keys.FLOATING_JOYSTICK] ?: true,
                hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
                lastDailyRewardAtMs = (prefs[Keys.LAST_DAILY_REWARD_AT_MS] ?: 0L).coerceAtLeast(0L),
                skillLevels = SkillCatalog.parseLevels(prefs[Keys.SKILL_LEVELS].orEmpty()),
            )
        }

    override suspend fun updateMusicVolume(volume: Float) {
        val safe = if (volume.isNaN()) 0f else volume.coerceIn(0f, 1f)
        context.settingsDataStore.edit { it[Keys.MUSIC_VOLUME] = safe }
    }

    override suspend fun updateSfxVolume(volume: Float) {
        val safe = if (volume.isNaN()) 0f else volume.coerceIn(0f, 1f)
        context.settingsDataStore.edit { it[Keys.SFX_VOLUME] = safe }
    }

    override suspend fun updateGraphicsQuality(quality: GraphicsQuality) {
        context.settingsDataStore.edit { it[Keys.GRAPHICS_QUALITY] = quality.id }
    }

    override suspend fun updateAiDifficulty(difficulty: AiDifficulty) {
        context.settingsDataStore.edit { it[Keys.AI_DIFFICULTY] = difficulty.id }
    }

    override suspend fun updateFloatingJoystick(floating: Boolean) {
        context.settingsDataStore.edit { it[Keys.FLOATING_JOYSTICK] = floating }
    }

    override suspend fun updateHapticsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    // Read the saved Daily Reward claim time directly from DataStore
    override suspend fun getLastDailyRewardAtMs(): Long {
        return settingsFlow.first().lastDailyRewardAtMs
    }

    // Save the new Daily Reward claim time after giving coins
    override suspend fun updateLastDailyRewardAtMs(timestampMs: Long) {
        context.settingsDataStore.edit { it[Keys.LAST_DAILY_REWARD_AT_MS] = timestampMs.coerceAtLeast(0L) }
    }

    override suspend fun updateSkillLevels(levels: Map<SkillType, Int>) {
        context.settingsDataStore.edit { it[Keys.SKILL_LEVELS] = SkillCatalog.serializeLevels(levels) }
    }
}
