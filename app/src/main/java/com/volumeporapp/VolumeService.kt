package com.volumeporapp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import rikka.shizuku.Shizuku

/** Fica rodando em segundo plano e reaplica os volumes sempre que algo muda. */
class VolumeService : Service() {

    companion object {
        private const val CHANNEL = "servico"
        private const val NOTIF_ID = 1
        private const val POLL_MS = 3000L

        fun start(ctx: Context) {
            val i = Intent(ctx, VolumeService::class.java)
            try {
                ctx.startForegroundService(i)
            } catch (_: Exception) {
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var am: AudioManager

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = onDevicesChanged()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = onDevicesChanged()
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            // Um app começou/parou de tocar: aplica logo e de novo um pouco depois.
            Engine.requestApply(150)
            handler.postDelayed({ Engine.requestApply() }, 1200)
        }
    }

    private val binderReceived = Shizuku.OnBinderReceivedListener {
        Engine.resetBinder(); Engine.requestApply()
    }
    private val binderDead = Shizuku.OnBinderDeadListener {
        Engine.resetBinder(); Engine.requestApply()
    }

    private val engineListener: () -> Unit = { updateNotification() }

    private val poll = object : Runnable {
        override fun run() {
            Engine.requestApply()
            handler.postDelayed(this, POLL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        createChannel()
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }

        am.registerAudioDeviceCallback(deviceCallback, handler)
        am.registerAudioPlaybackCallback(playbackCallback, handler)
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Engine.addListener(engineListener)

        Engine.refreshProfile()
        handler.postDelayed(poll, POLL_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Engine.refreshProfile()
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        am.unregisterAudioDeviceCallback(deviceCallback)
        am.unregisterAudioPlaybackCallback(playbackCallback)
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Engine.removeListener(engineListener)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun onDevicesChanged() {
        // O Bluetooth às vezes demora um instante para ficar pronto.
        Engine.refreshProfile()
        handler.postDelayed({ Engine.refreshProfile() }, 1500)
    }

    // ---------- notificação ----------
    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL, "Serviço de volume", NotificationManager.IMPORTANCE_LOW)
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle("Perfil: ${Engine.currentProfile}")
            .setContentText(Engine.status)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification() {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
    }
}
