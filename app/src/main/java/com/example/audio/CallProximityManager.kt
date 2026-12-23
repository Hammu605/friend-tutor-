package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "CallProximityManager"

/**
 * Isolated single-responsibility module for phone-call proximity screen-off.
 *
 * Strictly armed ONLY when:
 *   callActive == true && !isSpeakerSelected && !headphonesConnected
 *
 * Uses plain wakeLock.release() (avoiding OEM RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY stuck locks)
 * and exposes [shouldBlackoutScreen] so the UI renders a touch-blocking pure-black shield
 * reliably even on ROMs that restrict hardware wake locks.
 */
class CallProximityManager(
    context: Context,
    private val onNearEarChanged: (Boolean) -> Unit
) : SensorEventListener {

    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val proximitySensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

    private var wakeLock: PowerManager.WakeLock? = null
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var isMonitoring = false
    private var screenOffAllowed = false

    private val _isSensorArmed = MutableStateFlow(false)
    val isSensorArmed: StateFlow<Boolean> = _isSensorArmed.asStateFlow()

    private val _isNearEar = MutableStateFlow(false)
    val isNearEar: StateFlow<Boolean> = _isNearEar.asStateFlow()

    private val _shouldBlackoutScreen = MutableStateFlow(false)
    val shouldBlackoutScreen: StateFlow<Boolean> = _shouldBlackoutScreen.asStateFlow()

    val hasProximitySensor: Boolean
        get() = proximitySensor != null

    /**
     * Single source of truth called whenever call state or audio output mode changes.
     */
    fun updatePolicy(
        callActive: Boolean,
        isSpeakerSelected: Boolean,
        headphonesConnected: Boolean
    ) {
        if (!callActive) {
            stop()
            return
        }
        acquireCpuWakeLock()
        val shouldArm = !isSpeakerSelected && !headphonesConnected
        start(enableScreenOff = shouldArm)
    }

    @SuppressLint("WakelockTimeout")
    fun start(enableScreenOff: Boolean = true) {
        screenOffAllowed = enableScreenOff
        _isSensorArmed.value = enableScreenOff

        if (!isMonitoring) {
            isMonitoring = true
            proximitySensor?.let { sensor ->
                runCatching {
                    sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
                }.onFailure { Log.w(TAG, "Could not register proximity sensor", it) }
            }
        }

        if (enableScreenOff) {
            acquireWakeLock()
        } else {
            releaseWakeLock()
            clearNearState()
        }
    }

    fun setScreenOffEnabled(enabled: Boolean) {
        screenOffAllowed = enabled
        _isSensorArmed.value = isMonitoring && enabled
        if (!enabled) {
            releaseWakeLock()
            clearNearState()
            return
        }
        if (isMonitoring) {
            acquireWakeLock()
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            if (powerManager.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                val wl = powerManager.newWakeLock(
                    PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                    "LinguaSpark:CallProximity"
                )
                wl.setReferenceCounted(false)
                wl.acquire()
                wakeLock = wl
            }
        }.onFailure { Log.w(TAG, "Could not acquire proximity wake lock", it) }
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.let { wl ->
                if (wl.isHeld) {
                    // Plain release prevents OEM ROMs from leaving the proximity lock stuck on speaker toggle
                    wl.release()
                }
            }
        }.onFailure { Log.w(TAG, "Could not release proximity wake lock", it) }
        wakeLock = null
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireCpuWakeLock() {
        if (cpuWakeLock?.isHeld == true) return
        runCatching {
            val wl = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "LinguaSpark:CallCpuWakeLock"
            )
            wl.setReferenceCounted(false)
            wl.acquire()
            cpuWakeLock = wl
        }.onFailure { Log.w(TAG, "Could not acquire partial CPU wake lock", it) }
    }

    private fun releaseCpuWakeLock() {
        runCatching {
            cpuWakeLock?.let { wl ->
                if (wl.isHeld) wl.release()
            }
        }.onFailure { Log.w(TAG, "Could not release partial CPU wake lock", it) }
        cpuWakeLock = null
    }

    private fun clearNearState() {
        _shouldBlackoutScreen.value = false
        if (_isNearEar.value) {
            _isNearEar.value = false
            onNearEarChanged(false)
        }
    }

    fun stop() {
        screenOffAllowed = false
        _isSensorArmed.value = false
        if (isMonitoring) {
            isMonitoring = false
            runCatching { sensorManager.unregisterListener(this) }
        }
        releaseWakeLock()
        releaseCpuWakeLock()
        clearNearState()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!isMonitoring || !screenOffAllowed) {
            clearNearState()
            return
        }
        val sensor = proximitySensor ?: return
        val distance = event?.values?.firstOrNull() ?: return
        // Handles binary (0 / 1 or 0 / 5), virtual, and analog OEM proximity sensors reliably
        val maxRange = sensor.maximumRange.coerceAtLeast(0.5f)
        val threshold = minOf(maxRange, 5f)
        val near = distance <= 0.01f || distance < threshold

        _shouldBlackoutScreen.value = near
        if (near != _isNearEar.value) {
            _isNearEar.value = near
            onNearEarChanged(near)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
