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
 * Reliable phone-call proximity manager:
 * - Uses SENSOR_DELAY_UI for fast detection on both real and virtual OEM sensors.
 * - Acquires PROXIMITY_SCREEN_OFF_WAKE_LOCK when enabled during an active call.
 * - Exposes [isNearEar] directly so LiveVoiceScreen always displays a full-black shield
 *   even on ROMs or headsets that restrict hardware screen-off wake locks.
 */
class CallProximityManager(
    context: Context,
    private val onNearEarChanged: (Boolean) -> Unit
) : SensorEventListener {

    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val proximitySensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

    private var wakeLock: PowerManager.WakeLock? = null
    private var isMonitoring = false
    private var screenOffAllowed = true

    private val _isNearEar = MutableStateFlow(false)
    val isNearEar: StateFlow<Boolean> = _isNearEar.asStateFlow()

    val hasProximitySensor: Boolean
        get() = proximitySensor != null

    @SuppressLint("WakelockTimeout")
    fun start(enableScreenOff: Boolean = true) {
        screenOffAllowed = enableScreenOff
        if (!isMonitoring) {
            isMonitoring = true
            proximitySensor?.let { sensor ->
                runCatching {
                    sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
                }.onFailure { Log.w(TAG, "Could not register proximity sensor", it) }
            }
        }
        if (screenOffAllowed) acquireWakeLock() else releaseWakeLock()
    }

    fun setScreenOffEnabled(enabled: Boolean) {
        screenOffAllowed = enabled
        if (!enabled && _isNearEar.value) {
            _isNearEar.value = false
            onNearEarChanged(false)
        }
        if (!isMonitoring) return
        if (enabled) acquireWakeLock() else releaseWakeLock()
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
                    wl.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
                }
            }
        }.onFailure { Log.w(TAG, "Could not release proximity wake lock", it) }
        wakeLock = null
    }

    fun stop() {
        if (!isMonitoring) return
        isMonitoring = false
        runCatching { sensorManager.unregisterListener(this) }
        releaseWakeLock()
        if (_isNearEar.value) {
            _isNearEar.value = false
            onNearEarChanged(false)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        // Strictly ignore proximity when Speaker mode or headphones are active
        if (!screenOffAllowed) {
            if (_isNearEar.value) {
                _isNearEar.value = false
                onNearEarChanged(false)
            }
            return
        }
        val sensor = proximitySensor ?: return
        val distance = event?.values?.firstOrNull() ?: return
        // Handle binary sensors (0 vs 1/5), virtual sensors, and analog distance sensors reliably
        val threshold = minOf(sensor.maximumRange, 5f).coerceAtLeast(0.5f)
        val near = distance <= 0.01f || distance < threshold
        if (near != _isNearEar.value) {
            _isNearEar.value = near
            onNearEarChanged(near)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
