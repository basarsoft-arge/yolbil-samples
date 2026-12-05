package com.basarsoft.connectedyolbil.viewmodel

// Map disindaki genel ekranlar icin kullanilan ViewModel siniflarini icerir.

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.basarsoft.connectedyolbil.screens.map.navigation.getDirectionText
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel


class AROverlayViewModel(
    internal val mapViewModel: MapViewModel,
    private val context: Context

) : ViewModel(), SensorEventListener {

    var isVisible = mutableStateOf(false)
    internal var currentAzimuth = 0f

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    fun startSensors() {
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
    }


    fun stopSensors() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event != null) {
            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
            SensorManager.getOrientation(rotationMatrix, orientationAngles)
            val azimuth = Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
            currentAzimuth = (azimuth + 360) % 360

            updateVisibility()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun updateVisibility() {
        val command = mapViewModel.dynamicManifestCommand.value
        isVisible.value = command.isNotBlank()
    }



    fun getDirectionText(): String {
        return getDirectionText(mapViewModel.dynamicManifestCommand.value)
    }
}
