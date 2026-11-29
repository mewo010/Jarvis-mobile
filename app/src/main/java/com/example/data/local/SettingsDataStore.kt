package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_settings")

data class JarvisPreferences(
    val selectedModelId: String = "gemini-3.8-flash",
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 0.95f,
    val preferredVoiceName: String = "",
    val autoSpeakInVoiceMode: Boolean = true
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val SELECTED_MODEL = stringPreferencesKey("selected_model_id")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val PREFERRED_VOICE = stringPreferencesKey("preferred_voice_name")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak_voice_mode")
    }

    val preferencesFlow: Flow<JarvisPreferences> = context.jarvisDataStore.data.map { prefs ->
        JarvisPreferences(
            selectedModelId = prefs[Keys.SELECTED_MODEL] ?: "gemini-3.8-flash",
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
            speechPitch = prefs[Keys.SPEECH_PITCH] ?: 0.95f,
            preferredVoiceName = prefs[Keys.PREFERRED_VOICE] ?: "",
            autoSpeakInVoiceMode = prefs[Keys.AUTO_SPEAK] ?: true
        )
    }

    suspend fun setSelectedModel(modelId: String) {
        context.jarvisDataStore.edit { it[Keys.SELECTED_MODEL] = modelId }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.jarvisDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.5f, 1.8f) }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.jarvisDataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.6f, 1.4f) }
    }

    suspend fun setPreferredVoice(voiceName: String) {
        context.jarvisDataStore.edit { it[Keys.PREFERRED_VOICE] = voiceName }
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }
}
