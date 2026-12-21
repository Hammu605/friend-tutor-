package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.util.Log

private const val TAG = "CallProximityManager"

/**
 * Provides real phone-call proximity behavior:
 * - Turns the screen black via PROXIMITY_SCREEN_OFF_WAKE_LOCK when held to the ear.
 * - Reports near-ear transitions so CallAudioRouter can switch to the top earpiece automatically.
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
    private var isCurrentlyNear = false

    val hasProximitySensor: Boolean
        get() = proximitySensor != null

    @SuppressLint("WakelockTimeout")
    fun start() {
        if (isMonitoring) return
        isMonitoring = true
        proximitySensor?.let { sensor ->
            runCatching {
                sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            }.onFailure { Log.w(TAG, "Could not register proximity sensor", it) }
        }
        acquireWakeLock()
    }

    fun setScreenOffEnabled(enabled: Boolean) {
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
        if (isCurrentlyNear) {
            isCurrentlyNear = false
            onNearEarChanged(false)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val sensor = proximitySensor ?: return
        val distance = event?.values?.firstOrNull() ?: return
        val near = distance < sensor.maximumRange && distance < 5f
        if (near != isCurrentlyNear) {
            isCurrentlyNear = near
            onNearEarChanged(near)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
