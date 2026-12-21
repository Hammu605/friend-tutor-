package com.example.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "CallAudioRouter"

enum class AudioRouteMode(val label: String) {
    AUTO("Auto"),
    EARPIECE("Earpiece"),
    SPEAKER("Speaker"),
    HEADPHONES("Headphones")
}

data class AudioRouteStatus(
    val selectedMode: AudioRouteMode = AudioRouteMode.AUTO,
    val activeRouteLabel: String = "Earpiece",
    val headphonesConnected: Boolean = false,
    val headphoneName: String? = null,
    val earpieceAvailable: Boolean = true,
    val isSpeakerOn: Boolean = false,
    val isNearEar: Boolean = false
)

/**
 * Manages real phone-call style audio routing (Top Earpiece, Speaker, Wired/USB/Bluetooth Headphones).
 * Works cleanly alongside AudioTrack configured with AudioAttributes.USAGE_VOICE_COMMUNICATION.
 */
class CallAudioRouter(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _status = MutableStateFlow(AudioRouteStatus())
    val status: StateFlow<AudioRouteStatus> = _status.asStateFlow()

    private var isCallActive = false
    private var activeCallbackRegistered = false
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            if (isCallActive) applyRoute(_status.value.selectedMode) else refreshDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            if (isCallActive) applyRoute(_status.value.selectedMode) else refreshDevices()
        }
    }

    init {
        refreshDevices()
    }

    fun startCallRouting(preferredMode: AudioRouteMode = _status.value.selectedMode) {
        isCallActive = true
        if (!activeCallbackRegistered) {
            runCatching {
                audioManager.registerAudioDeviceCallback(deviceCallback, null)
                activeCallbackRegistered = true
            }
        }
        runCatching {
            previousAudioMode = audioManager.mode
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        }.onFailure { Log.w(TAG, "Failed setting MODE_IN_COMMUNICATION", it) }

        applyRoute(preferredMode)
    }

    /** Called by CallProximityManager when user lifts phone to ear or pulls it away. */
    fun onProximityChanged(nearEar: Boolean) {
        val current = _status.value
        if (!isCallActive || current.headphonesConnected || current.selectedMode == AudioRouteMode.SPEAKER) {
            if (current.isNearEar) {
                _status.value = current.copy(isNearEar = false)
            }
            return
        }
        _status.value = current.copy(isNearEar = nearEar)
        // Only auto-switch to earpiece in AUTO or EARPIECE mode
        if (nearEar && current.earpieceAvailable) {
            routeHardware(AudioRouteMode.EARPIECE)
            _status.value = _status.value.copy(
                activeRouteLabel = "Top Earpiece",
                isSpeakerOn = false,
                isNearEar = true
            )
        }
    }

    fun applyRoute(mode: AudioRouteMode) {
        val outputDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val headsetDevice = findHeadphoneDevice(outputDevices)
        val earpieceDevice = outputDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }

        val effectiveMode = when {
            mode == AudioRouteMode.AUTO && headsetDevice != null -> AudioRouteMode.HEADPHONES
            mode == AudioRouteMode.AUTO && earpieceDevice != null -> AudioRouteMode.EARPIECE
            mode == AudioRouteMode.AUTO -> AudioRouteMode.SPEAKER
            mode == AudioRouteMode.HEADPHONES && headsetDevice == null -> {
                if (earpieceDevice != null) AudioRouteMode.EARPIECE else AudioRouteMode.SPEAKER
            }
            mode == AudioRouteMode.EARPIECE && earpieceDevice == null -> AudioRouteMode.SPEAKER
            else -> mode
        }

        if (isCallActive) {
            routeHardware(effectiveMode, headsetDevice, earpieceDevice)
        }

        val activeLabel = when (effectiveMode) {
            AudioRouteMode.HEADPHONES -> headsetDevice?.let { describeDevice(it) } ?: "Headphones"
            AudioRouteMode.EARPIECE -> "Top Earpiece"
            AudioRouteMode.SPEAKER, AudioRouteMode.AUTO -> "Speaker"
        }

        _status.value = _status.value.copy(
            selectedMode = mode,
            activeRouteLabel = activeLabel,
            headphonesConnected = headsetDevice != null,
            headphoneName = headsetDevice?.let { describeDevice(it) },
            earpieceAvailable = earpieceDevice != null,
            isSpeakerOn = effectiveMode == AudioRouteMode.SPEAKER
        )
    }

    private fun routeHardware(
        effectiveMode: AudioRouteMode,
        cachedHeadset: AudioDeviceInfo? = null,
        cachedEarpiece: AudioDeviceInfo? = null
    ) {
        val outputDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val headsetDevice = cachedHeadset ?: findHeadphoneDevice(outputDevices)
        val earpieceDevice = cachedEarpiece ?: outputDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
        val speakerDevice = outputDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetDevice = when (effectiveMode) {
                    AudioRouteMode.HEADPHONES -> headsetDevice
                    AudioRouteMode.EARPIECE -> earpieceDevice
                    AudioRouteMode.SPEAKER, AudioRouteMode.AUTO -> speakerDevice
                }
                if (targetDevice != null) {
                    audioManager.setCommunicationDevice(targetDevice)
                } else {
                    audioManager.clearCommunicationDevice()
                }
            }
            // Keep legacy flag aligned on older devices and OEM audio HALs
            @Suppress("DEPRECATION")
            when (effectiveMode) {
                AudioRouteMode.HEADPHONES -> {
                    audioManager.isSpeakerphoneOn = false
                    if (headsetDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                        audioManager.startBluetoothSco()
                        audioManager.isBluetoothScoOn = true
                    }
                }
                AudioRouteMode.EARPIECE -> {
                    audioManager.isBluetoothScoOn = false
                    audioManager.stopBluetoothSco()
                    audioManager.isSpeakerphoneOn = false
                }
                AudioRouteMode.SPEAKER, AudioRouteMode.AUTO -> {
                    audioManager.isBluetoothScoOn = false
                    audioManager.stopBluetoothSco()
                    audioManager.isSpeakerphoneOn = true
                }
            }
        }.onFailure {
            Log.w(TAG, "Audio routing update failed for $effectiveMode", it)
        }
    }

    fun refreshDevices() {
        val outputDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val headsetDevice = findHeadphoneDevice(outputDevices)
        val earpieceDevice = outputDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
        val current = _status.value
        val activeLabel = when {
            headsetDevice != null && (current.selectedMode == AudioRouteMode.AUTO || current.selectedMode == AudioRouteMode.HEADPHONES) ->
                describeDevice(headsetDevice)
            current.selectedMode == AudioRouteMode.SPEAKER -> "Speaker"
            earpieceDevice != null -> "Top Earpiece"
            else -> "Speaker"
        }
        _status.value = current.copy(
            activeRouteLabel = activeLabel,
            headphonesConnected = headsetDevice != null,
            headphoneName = headsetDevice?.let { describeDevice(it) },
            earpieceAvailable = earpieceDevice != null,
            isSpeakerOn = activeLabel == "Speaker"
        )
    }

    /**
     * Re-asserts MODE_IN_COMMUNICATION and the selected Bluetooth/earpiece/speaker route
     * after returning from system permission dialogs (e.g. MediaProjection screen-share picker).
     */
    fun reapplyCurrentRoute() {
        if (!isCallActive) return
        runCatching {
            if (audioManager.mode != AudioManager.MODE_IN_COMMUNICATION) {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            }
        }.onFailure { Log.w(TAG, "Failed re-applying MODE_IN_COMMUNICATION", it) }
        applyRoute(_status.value.selectedMode)
    }

    fun stopCallRouting() {
        isCallActive = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            }
            @Suppress("DEPRECATION")
            audioManager.isBluetoothScoOn = false
            @Suppress("DEPRECATION")
            audioManager.stopBluetoothSco()
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
            audioManager.mode = previousAudioMode
        }
        if (activeCallbackRegistered) {
            runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
            activeCallbackRegistered = false
        }
        _status.value = _status.value.copy(isNearEar = false)
    }

    private fun findHeadphoneDevice(devices: Array<AudioDeviceInfo>): AudioDeviceInfo? {
        return devices.firstOrNull { info ->
            when (info.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET -> true
                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    info.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
        }
    }

    private fun describeDevice(device: AudioDeviceInfo): String {
        val raw = device.productName?.toString()?.trim()
        return when {
            !raw.isNullOrBlank() && raw.length <= 24 -> raw
            device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones"
            device.type == AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Headphones"
            else -> "Bluetooth Headset"
        }
    }
}
