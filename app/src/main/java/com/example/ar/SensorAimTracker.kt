package com.example.ar

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import kotlin.math.asin
import kotlin.math.atan2

/**
 * Listens to Android rotation vector sensors with DisplayManager axis remapping
 * to provide smooth IMU orientation when ARCore is unavailable or initializing.
 */
@Composable
fun RememberGyroAimTracker(
    enabled: Boolean,
    onOrientationUpdated: (yawDeg: Float, pitchDeg: Float) -> Unit
) {
    val context = LocalContext.current

    DisposableEffect(enabled, context) {
        if (!enabled) return@DisposableEffect onDispose {}

        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return@DisposableEffect onDispose {}
        val displayManager = context.getSystemService(DisplayManager::class.java)
        val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: return@DisposableEffect onDispose {}

        val rotMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        var lastEmitMs = 0L

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val now = System.currentTimeMillis()
                if (now - lastEmitMs < 24L) return
                lastEmitMs = now

                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
                    ?: Surface.ROTATION_0
                val (axisX, axisY) = when (rotation) {
                    Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                    Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                    Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                    else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                }
                SensorManager.remapCoordinateSystem(rotMatrix, axisX, axisY, remappedMatrix)

                // Camera looks out the back of the device (-Z in device frame)
                val fwdX = -remappedMatrix[2]
                val fwdY = -remappedMatrix[5]
                val fwdZ = -remappedMatrix[8]
                val yawDeg = Math.toDegrees(atan2(fwdX.toDouble(), fwdY.toDouble())).toFloat()
                val pitchDeg = Math.toDegrees(asin(fwdZ.coerceIn(-1f, 1f).toDouble())).toFloat()
                onOrientationUpdated(yawDeg, pitchDeg.coerceIn(-60f, 60f))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }
}
