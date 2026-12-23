package com.example.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build

/**
 * Hardware sensor, torch lamp, and microphone capture controller for DarkDesk v1.7.
 */
class DarkDeskSensorHub(private val context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private val gyroSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val lightSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)

    private var onGyroDelta: ((dx: Float, dy: Float) -> Unit)? = null
    private var onLuxChanged: ((lux: Float) -> Unit)? = null
    private var lastGyroNs: Long = 0L
    private var gyroActive = false
    private var lightActive = false
    private var audioRecord: AudioRecord? = null
    @Volatile private var micRunning = false

    fun startAirMouse(onDelta: (Float, Float) -> Unit): Boolean {
        val sensor = gyroSensor ?: return false
        onGyroDelta = onDelta
        lastGyroNs = 0L
        if (!gyroActive) {
            gyroActive = sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME) == true
        }
        return gyroActive
    }

    fun stopAirMouse() {
        if (gyroActive) {
            gyroActive = false
            onGyroDelta = null
            if (!lightActive) {
                sensorManager?.unregisterListener(this)
            } else if (gyroSensor != null) {
                sensorManager?.unregisterListener(this, gyroSensor)
            }
        }
    }

    fun startAmbientLight(onLux: (Float) -> Unit): Boolean {
        val sensor = lightSensor ?: return false
        onLuxChanged = onLux
        if (!lightActive) {
            lightActive = sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL) == true
        }
        return lightActive
    }

    fun stopAmbientLight() {
        if (lightActive) {
            lightActive = false
            onLuxChanged = null
            if (!gyroActive) {
                sensorManager?.unregisterListener(this)
            } else if (lightSensor != null) {
                sensorManager?.unregisterListener(this, lightSensor)
            }
        }
    }

    fun setTorchEnabled(enabled: Boolean): Boolean {
        val cm = cameraManager ?: return false
        return runCatching {
            val camId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                cm.setTorchMode(camId, enabled)
                true
            } else false
        }.getOrDefault(false)
    }

    @Suppress("MissingPermission")
    fun startMicUplink(sampleRate: Int = 16000, onPcmChunk: (ByteArray) -> Unit): Boolean {
        if (micRunning) return true
        return runCatching {
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)
            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                return false
            }
            audioRecord = rec
            micRunning = true
            rec.startRecording()
            Thread {
                val buf = ByteArray(1024)
                while (micRunning) {
                    val read = rec.read(buf, 0, buf.size)
                    if (read > 0) onPcmChunk(buf.copyOf(read))
                }
            }.apply { name = "DarkDeskMicUplink"; isDaemon = true; start() }
            true
        }.getOrDefault(false)
    }

    fun stopMicUplink() {
        micRunning = false
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
    }

    fun releaseAll() {
        stopAirMouse()
        stopAmbientLight()
        stopMicUplink()
        setTorchEnabled(false)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return
        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                if (lastGyroNs != 0L) {
                    val dt = ((event.timestamp - lastGyroNs) / 1_000_000_000f).coerceIn(0f, 0.08f)
                    val dx = -event.values[2] * dt * 0.9f
                    val dy = -event.values[0] * dt * 0.9f
                    if (kotlin.math.abs(dx) > 0.0008f || kotlin.math.abs(dy) > 0.0008f) {
                        onGyroDelta?.invoke(dx, dy)
                    }
                }
                lastGyroNs = event.timestamp
            }
            Sensor.TYPE_LIGHT -> {
                onLuxChanged?.invoke(event.values[0])
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
