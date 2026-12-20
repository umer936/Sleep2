package com.sleepbot

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.log10

class SleepTrackerService : Service(), SensorEventListener {
    private lateinit var store: SleepStore
    private var sensorManager: SensorManager? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var sessionId: Long? = null
    private val motionSampler = MotionSampler()
    private var lastSavedAt = 0L
    private var audioRecorder: MediaRecorder? = null
    private val soundHandler = Handler(Looper.getMainLooper())
    private val soundSampler = object : Runnable {
        override fun run() {
            val id = sessionId ?: return
            val recorder = audioRecorder ?: return
            val level = soundLevel(recorder.maxAmplitude)
            store.addSoundSample(id, System.currentTimeMillis(), level)
            soundHandler.postDelayed(this, SOUND_SAMPLE_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = SleepStore.get(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTracking()
                return START_NOT_STICKY
            }
            ACTION_START -> if (sessionId == null) {
                startTracking(intent.getBooleanExtra(EXTRA_RECORD_SOUND, false))
            }
        }
        return START_NOT_STICKY
    }

    private fun startTracking(recordSound: Boolean) {
        if (recordSound && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            showErrorNotification(
                "Microphone permission is missing",
                "No recording started. Allow microphone access and try again.",
            )
            stopSelf()
            return
        }

        startForegroundCompat(recordSound)
        val sensorService = getSystemService(SENSOR_SERVICE) as SensorManager
        val accelerometer = sensorService.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accelerometer == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            showErrorNotification("Motion tracking unavailable", "This device has no accelerometer.")
            stopSelf()
            return
        }

        sensorManager = sensorService
        val id = store.startSession()
        sessionId = id
        lastSavedAt = System.currentTimeMillis()

        if (recordSound) {
            try {
                startSoundCapture(id)
            } catch (error: IOException) {
                failSoundStart(id, "Audio storage could not be opened.")
                return
            } catch (error: IllegalStateException) {
                failSoundStart(id, "Audio recording could not be started.")
                return
            } catch (error: SecurityException) {
                failSoundStart(id, "Microphone access was denied.")
                return
            }
        }

        val lock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Sleepbot:MotionTracking")
        lock.acquire(TimeUnit.HOURS.toMillis(12))
        wakeLock = lock
        if (!sensorService.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL)) {
            stopTracking()
            showErrorNotification("Motion tracking unavailable", "The accelerometer could not be started.")
        }
    }

    private fun startSoundCapture(id: Long) {
        val directory = File(filesDir, "recordings")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the private recordings directory")
        }
        val file = File(directory, "sleep-$id.m4a")
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioSamplingRate(AUDIO_SAMPLE_RATE)
            recorder.setAudioChannels(1)
            recorder.setAudioEncodingBitRate(AUDIO_BIT_RATE)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            recorder.start()
        } catch (error: IOException) {
            recorder.release()
            file.delete()
            throw error
        } catch (error: IllegalStateException) {
            recorder.release()
            file.delete()
            throw error
        } catch (error: SecurityException) {
            recorder.release()
            file.delete()
            throw error
        }
        audioRecorder = recorder
        store.setSoundFile(id, file.absolutePath)
        soundHandler.post(soundSampler)
    }

    private fun failSoundStart(id: Long, reason: String) {
        sessionId?.let(store::endSession)
        sessionId = null
        sensorManager?.unregisterListener(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        showErrorNotification("Sound recording could not start", "$reason Movement tracking was not started.")
        stopSelf()
    }

    private fun startForegroundCompat(recordSound: Boolean) {
        val notification = buildNotification(recordSound)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var serviceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            if (recordSound) serviceType = serviceType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            startForeground(NOTIFICATION_ID, notification, serviceType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopTracking() {
        sensorManager?.unregisterListener(this)
        stopSoundCapture()
        flushMovement()
        sessionId?.let(store::endSession)
        sessionId = null
        if (wakeLock?.isHeld == true) wakeLock?.release()
        wakeLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onSensorChanged(event: SensorEvent) {
        motionSampler.add(event.values[0], event.values[1], event.values[2])

        if (System.currentTimeMillis() - lastSavedAt >= SAMPLE_INTERVAL_MS) {
            flushMovement()
        }
    }

    private fun flushMovement() {
        val id = sessionId ?: return
        motionSampler.takeLevel()?.let { level ->
            store.addMovementSample(id, System.currentTimeMillis(), level)
        }
        lastSavedAt = System.currentTimeMillis()
    }

    private fun stopSoundCapture() {
        soundHandler.removeCallbacks(soundSampler)
        val recorder = audioRecorder ?: return
        audioRecorder = null
        try {
            recorder.stop()
        } catch (error: RuntimeException) {
            val id = sessionId
            val soundFile = id?.let { store.sessions().firstOrNull { it.id == id }?.soundFile }
            soundFile?.let(::File)?.delete()
            id?.let { store.setSoundFile(it, null) }
            showErrorNotification(
                "Sound recording could not be saved",
                "The session's audio file was removed because it was incomplete.",
            )
        } finally {
            recorder.release()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        sensorManager?.unregisterListener(this)
        stopSoundCapture()
        flushMovement()
        sessionId?.let(store::endSession)
        if (wakeLock?.isHeld == true) wakeLock?.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun soundLevel(amplitude: Int): Float {
        val decibels = 20f * log10(amplitude.coerceAtLeast(1) / 32_767f)
        return ((decibels + 60f) * (100f / 60f)).coerceIn(0f, 100f)
    }

    private fun buildNotification(recordSound: Boolean): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val description = if (recordSound) {
            "Movement and optional sound are being recorded on this device."
        } else {
            "Your movement graph is being recorded on this device."
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Sleepbot is tracking")
                .setContentText(description)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentIntent(openApp)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Sleepbot is tracking")
                .setContentText(description)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentIntent(openApp)
                .setOngoing(true)
                .build()
        }
    }

    private fun showErrorNotification(title: String, message: String) {
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }.setContentTitle(title)
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setAutoCancel(true)
            .build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ERROR_NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Sleep tracking",
                NotificationManager.IMPORTANCE_LOW,
            )
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    companion object {
        const val ACTION_START = "com.sleepbot.action.START"
        const val ACTION_STOP = "com.sleepbot.action.STOP"
        const val EXTRA_RECORD_SOUND = "com.sleepbot.extra.RECORD_SOUND"
        private const val CHANNEL_ID = "sleep_tracking"
        private const val NOTIFICATION_ID = 42
        private const val ERROR_NOTIFICATION_ID = 43
        private const val SAMPLE_INTERVAL_MS = 5_000L
        private const val SOUND_SAMPLE_INTERVAL_MS = 1_000L
        private const val AUDIO_SAMPLE_RATE = 16_000
        private const val AUDIO_BIT_RATE = 24_000
    }
}
