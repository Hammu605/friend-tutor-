package com.example.ui.controllers

import com.example.audio.DeviceTtsFallback
import com.example.audio.FishAudioClient
import com.example.audio.FishAudioConfig
import com.example.audio.FishVoiceModel
import com.example.audio.TtsAudioPlayer
import com.example.data.AiApiKeyEntry
import com.example.data.AiApiPoolStore
import com.example.data.AiPoolSnapshot
import com.example.data.ExternalAiClient
import com.example.data.LocalTutorPreferences
import com.example.data.UserSettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Isolated module for Fish.audio voice configuration, voice loading/testing,
 * and the multi-provider AI API rotation pool & quota tracking.
 */
class SettingsAndApiController(
    private val scope: CoroutineScope,
    private val settingsStore: UserSettingsStore,
    private val apiPoolStore: AiApiPoolStore,
    private val externalAiClient: ExternalAiClient,
    private val fishAudioClient: FishAudioClient,
    private val ttsPlayer: TtsAudioPlayer,
    private val deviceTtsFallback: DeviceTtsFallback,
    private val emitEvent: (String) -> Unit
) {
    val localPrefs: StateFlow<LocalTutorPreferences> = settingsStore.preferences
    val aiPoolSnapshot: StateFlow<AiPoolSnapshot> = apiPoolStore.snapshot

    private val _fishVoices = MutableStateFlow<List<FishVoiceModel>>(emptyList())
    val fishVoices: StateFlow<List<FishVoiceModel>> = _fishVoices.asStateFlow()

    private val _isLoadingFishVoices = MutableStateFlow(false)
    val isLoadingFishVoices: StateFlow<Boolean> = _isLoadingFishVoices.asStateFlow()

    private val _isTestingFishVoice = MutableStateFlow(false)
    val isTestingFishVoice: StateFlow<Boolean> = _isTestingFishVoice.asStateFlow()

    private val _fishStatusMessage = MutableStateFlow<String?>(null)
    val fishStatusMessage: StateFlow<String?> = _fishStatusMessage.asStateFlow()

    private val _testingAiKeyId = MutableStateFlow<String?>(null)
    val testingAiKeyId: StateFlow<String?> = _testingAiKeyId.asStateFlow()

    private val _aiKeyStatusMessage = MutableStateFlow<String?>(null)
    val aiKeyStatusMessage: StateFlow<String?> = _aiKeyStatusMessage.asStateFlow()

    private val _loadedAiModels = MutableStateFlow<List<String>>(emptyList())
    val loadedAiModels: StateFlow<List<String>> = _loadedAiModels.asStateFlow()

    private val _isLoadingAiModels = MutableStateFlow(false)
    val isLoadingAiModels: StateFlow<Boolean> = _isLoadingAiModels.asStateFlow()

    private val _isTestingAiDraft = MutableStateFlow(false)
    val isTestingAiDraft: StateFlow<Boolean> = _isTestingAiDraft.asStateFlow()

    private val _aiModelsStatus = MutableStateFlow<String?>(null)
    val aiModelsStatus: StateFlow<String?> = _aiModelsStatus.asStateFlow()

    fun loadFishVoices(apiKey: String, language: String) {
        scope.launch {
            _isLoadingFishVoices.value = true
            _fishStatusMessage.value = "Loading $language voices..."
            try {
                val voices = fishAudioClient.loadVoices(apiKey, language)
                _fishVoices.value = voices
                _fishStatusMessage.value = if (voices.isEmpty()) "No voices returned for $language." else "Loaded ${voices.size} voices. Tap one to select!"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _fishStatusMessage.value = e.message ?: "Could not load Fish.audio voices."
            } finally {
                _isLoadingFishVoices.value = false
            }
        }
    }

    fun testFishVoice(config: FishAudioConfig, speed: Float) {
        scope.launch {
            _isTestingFishVoice.value = true
            _fishStatusMessage.value = "Connecting to Fish.audio (${config.model})..."
            try {
                val (bytes, mime) = fishAudioClient.synthesizeSpeech(
                    text = "Hello! This is a test of your Fish Audio English tutor voice.",
                    config = config
                )
                deviceTtsFallback.stop()
                ttsPlayer.playAudio("fish_test", bytes, mime, speed = speed)
                _fishStatusMessage.value = "Playing Fish Audio • ${config.model} @ ${config.bitrateKbps}kbps"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _fishStatusMessage.value = e.message ?: "Fish.audio test failed."
            } finally {
                _isTestingFishVoice.value = false
            }
        }
    }

    fun setAiAutoRotate(enabled: Boolean) = apiPoolStore.setAutoRotateEnabled(enabled)
    fun setBuiltInAiEnabled(enabled: Boolean) = apiPoolStore.setBuiltInEnabled(enabled)
    fun resetBuiltInAiQuota() = apiPoolStore.resetBuiltInQuota()
    fun addOrUpdateAiKey(entry: AiApiKeyEntry) {
        apiPoolStore.addOrUpdateKey(entry)
        _aiKeyStatusMessage.value = "Saved \"${entry.label}\" to rotation pool"
    }
    fun deleteAiKey(id: String) = apiPoolStore.deleteKey(id)
    fun toggleAiKeyEnabled(id: String, enabled: Boolean) = apiPoolStore.toggleKeyEnabled(id, enabled)
    fun moveAiKey(id: String, moveUp: Boolean) = apiPoolStore.moveKey(id, moveUp)
    fun resetAiKeyQuota(id: String) = apiPoolStore.resetKeyQuota(id)

    fun clearLoadedAiModels() {
        _loadedAiModels.value = emptyList()
        _aiModelsStatus.value = null
    }

    fun loadAiModels(entry: AiApiKeyEntry) {
        scope.launch {
            _isLoadingAiModels.value = true
            _aiModelsStatus.value = "Loading models from ${entry.provider.displayName}..."
            try {
                val models = externalAiClient.listModels(entry)
                _loadedAiModels.value = models
                _aiModelsStatus.value = if (models.isEmpty()) {
                    "No models returned by ${entry.provider.displayName}."
                } else {
                    "Loaded ${models.size} models. Tap one below!"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiModelsStatus.value = e.localizedMessage ?: "Could not load models."
            } finally {
                _isLoadingAiModels.value = false
            }
        }
    }

    fun testAiKeyDraft(entry: AiApiKeyEntry) {
        scope.launch {
            _isTestingAiDraft.value = true
            _aiModelsStatus.value = "Testing ${entry.model.ifBlank { entry.provider.defaultModel }}..."
            try {
                val msg = externalAiClient.testConnection(entry)
                _aiModelsStatus.value = msg
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiModelsStatus.value = e.localizedMessage ?: "API test failed."
            } finally {
                _isTestingAiDraft.value = false
            }
        }
    }

    fun testAiKey(entry: AiApiKeyEntry) {
        scope.launch {
            _testingAiKeyId.value = entry.id
            _aiKeyStatusMessage.value = "Testing ${entry.label}..."
            try {
                val msg = externalAiClient.testConnection(entry)
                apiPoolStore.recordKeySuccess(entry.id)
                _aiKeyStatusMessage.value = msg
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiKeyStatusMessage.value = e.localizedMessage ?: "Test failed for ${entry.label}"
            } finally {
                _testingAiKeyId.value = null
            }
        }
    }

    fun checkOpenRouterCredits(entry: AiApiKeyEntry) {
        scope.launch {
            _testingAiKeyId.value = entry.id
            try {
                val credits = externalAiClient.fetchOpenRouterCredits(entry.apiKey)
                apiPoolStore.updateKeyCredits(entry.id, credits)
                _aiKeyStatusMessage.value = "${entry.label}: $credits"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiKeyStatusMessage.value = e.localizedMessage ?: "Could not fetch OpenRouter credits"
            } finally {
                _testingAiKeyId.value = null
            }
        }
    }
}
