package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.voice.PiperVoiceAvailability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_settings")

data class JarvisPreferences(
    val selectedModelId: String = "gemini-3.8-flash",
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 0.95f,
    val preferredVoiceName: String = "",
    val autoSpeakInVoiceMode: Boolean = true,
    val followSpeechLanguage: Boolean = true,
    val handsFreeVoiceLoop: Boolean = false,
    val speechLocaleTag: String = "",
    val liveVoiceName: String = "Charon",
    val liveModelId: String = "gemini-2.5-flash-native-audio-preview-12-2025",
    val useLiveVoiceMode: Boolean = true,
    val updateRepoSlug: String = "",
    val autoCheckUpdates: Boolean = true,
    // "AUTO" picks Piper once its model is downloaded and Android TTS until then.
    val ttsEngine: String = PiperVoiceAvailability.ENGINE_AUTO,
    val piperModelDownloaded: Boolean = false,
    val piperModelBytes: Long = 0L
) {
    /** The engine that should actually be used given what is present on disk. */
    fun resolvedTtsEngine(): String =
        PiperVoiceAvailability.resolveEngine(ttsEngine, piperModelDownloaded)

    val usePiperVoice: Boolean
        get() = resolvedTtsEngine() == PiperVoiceAvailability.ENGINE_PIPER
}

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val SELECTED_MODEL = stringPreferencesKey("selected_model_id")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val PREFERRED_VOICE = stringPreferencesKey("preferred_voice_name")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak_voice_mode")
        val FOLLOW_SPEECH_LANGUAGE = booleanPreferencesKey("follow_speech_language")
        val HANDS_FREE_VOICE_LOOP = booleanPreferencesKey("hands_free_voice_loop")
        val SPEECH_LOCALE_TAG = stringPreferencesKey("speech_locale_tag")
        val LIVE_VOICE_NAME = stringPreferencesKey("live_voice_name")
        val LIVE_MODEL_ID = stringPreferencesKey("live_model_id")
        val USE_LIVE_VOICE_MODE = booleanPreferencesKey("use_live_voice_mode")
        val UPDATE_REPO_SLUG = stringPreferencesKey("update_repo_slug")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val TTS_ENGINE = stringPreferencesKey("tts_engine")
        val PIPER_MODEL_DOWNLOADED = booleanPreferencesKey("piper_model_downloaded")
        val PIPER_MODEL_BYTES = longPreferencesKey("piper_model_bytes")
    }

    val preferencesFlow: Flow<JarvisPreferences> = context.jarvisDataStore.data.map { prefs ->
        JarvisPreferences(
            selectedModelId = prefs[Keys.SELECTED_MODEL] ?: "gemini-3.8-flash",
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
            speechPitch = prefs[Keys.SPEECH_PITCH] ?: 0.95f,
            preferredVoiceName = prefs[Keys.PREFERRED_VOICE] ?: "",
            autoSpeakInVoiceMode = prefs[Keys.AUTO_SPEAK] ?: true,
            followSpeechLanguage = prefs[Keys.FOLLOW_SPEECH_LANGUAGE] ?: true,
            handsFreeVoiceLoop = prefs[Keys.HANDS_FREE_VOICE_LOOP] ?: false,
            speechLocaleTag = prefs[Keys.SPEECH_LOCALE_TAG] ?: "",
            liveVoiceName = prefs[Keys.LIVE_VOICE_NAME] ?: "Charon",
            liveModelId = prefs[Keys.LIVE_MODEL_ID] ?: "gemini-2.5-flash-native-audio-preview-12-2025",
            useLiveVoiceMode = prefs[Keys.USE_LIVE_VOICE_MODE] ?: true,
            updateRepoSlug = prefs[Keys.UPDATE_REPO_SLUG] ?: "",
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            ttsEngine = prefs[Keys.TTS_ENGINE] ?: PiperVoiceAvailability.ENGINE_AUTO,
            piperModelDownloaded = prefs[Keys.PIPER_MODEL_DOWNLOADED] ?: false,
            piperModelBytes = prefs[Keys.PIPER_MODEL_BYTES] ?: 0L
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

    suspend fun setFollowSpeechLanguage(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.FOLLOW_SPEECH_LANGUAGE] = enabled }
    }

    suspend fun setHandsFreeVoiceLoop(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.HANDS_FREE_VOICE_LOOP] = enabled }
    }

    suspend fun setSpeechLocaleTag(localeTag: String) {
        context.jarvisDataStore.edit { it[Keys.SPEECH_LOCALE_TAG] = localeTag.trim() }
    }

    suspend fun setLiveVoiceName(voiceName: String) {
        context.jarvisDataStore.edit { it[Keys.LIVE_VOICE_NAME] = voiceName.trim().ifBlank { "Charon" } }
    }

    suspend fun setLiveModelId(modelId: String) {
        context.jarvisDataStore.edit { it[Keys.LIVE_MODEL_ID] = modelId.trim() }
    }

    suspend fun setUseLiveVoiceMode(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.USE_LIVE_VOICE_MODE] = enabled }
    }

    suspend fun setUpdateRepoSlug(repoSlug: String) {
        context.jarvisDataStore.edit { it[Keys.UPDATE_REPO_SLUG] = repoSlug.trim() }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setTtsEngine(engine: String) {
        val normalized = when (engine) {
            PiperVoiceAvailability.ENGINE_ANDROID,
            PiperVoiceAvailability.ENGINE_PIPER -> engine
            else -> PiperVoiceAvailability.ENGINE_AUTO
        }
        context.jarvisDataStore.edit { it[Keys.TTS_ENGINE] = normalized }
    }

    suspend fun setPiperModelStatus(downloaded: Boolean, bytesOnDisk: Long) {
        context.jarvisDataStore.edit {
            it[Keys.PIPER_MODEL_DOWNLOADED] = downloaded
            it[Keys.PIPER_MODEL_BYTES] = bytesOnDisk.coerceAtLeast(0L)
        }
    }
}
