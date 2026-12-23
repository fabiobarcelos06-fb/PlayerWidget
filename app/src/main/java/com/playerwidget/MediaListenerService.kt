package com.playerwidget

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Descobre o que está tocando, em ordem de preferência:
 *  1. sessões de mídia ativas do sistema (Spotify, YouTube Music, etc.);
 *  2. sessões de mídia anexadas às notificações dos players;
 *  3. broadcasts "metachanged" que vários players de fábrica enviam;
 *  4. texto da notificação do player (título / artista).
 * Para o ícone de play/pausa, se nada disso informar o estado, usa o
 * AudioManager (tem música tocando ou não).
 */
class MediaListenerService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private var sessionManager: MediaSessionManager? = null
    private var audioManager: AudioManager? = null
    private var active: MediaController? = null

    /** Controladores obtidos das notificações, por pacote. */
    private val notifControllers = mutableMapOf<String, MediaController>()

    /** Texto das notificações de players sem sessão, por pacote. */
    private val notifText = mutableMapOf<String, Pair<String?, String?>>()

    /** Última informação recebida por broadcast "metachanged". */
    private var broadcastInfo: NowPlaying? = null

    private var lastShown: NowPlaying? = null

    private var artKey: String? = null
    private var artScaled: Bitmap? = null

    private val me by lazy { ComponentName(this, MediaListenerService::class.java) }

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { refresh() }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = schedulePublish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onSessionDestroyed() = refresh()
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) =
            refresh()
    }

    private val metaReceiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(context: Context, intent: Intent) {
            val ex = intent.extras ?: return
            val track = ex.get("track")?.toString()?.takeIf { it.isNotBlank() }
            val artist = ex.get("artist")?.toString()?.takeIf { it.isNotBlank() }
            val album = ex.get("album")?.toString()?.takeIf { it.isNotBlank() }
            val playing = if (ex.containsKey("playing")) ex.getBoolean("playing")
            else if (ex.containsKey("isPlaying")) ex.getBoolean("isPlaying")
            else MediaHub.isMusicActive(context)
            val prev = broadcastInfo
            broadcastInfo = NowPlaying(
                title = track ?: prev?.title,
                artist = artist ?: prev?.artist,
                album = album ?: prev?.album,
                isPlaying = playing,
                packageName = ex.getString("package") ?: prev?.packageName
            )
            schedulePublish()
        }
    }

    private val publishRunnable = Runnable { publish() }

    // ------------------------------------------------------------ ciclo de vida

    override fun onListenerConnected() {
        super.onListenerConnected()
        MediaHub.listenerConnected = true
        CarBluetooth.start(this)
        AudioFx.apply(this)

        val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        sessionManager = msm
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, me, handler)
        } catch (_: SecurityException) {
        }

        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager = am
        try {
            am.registerAudioPlaybackCallback(playbackCallback, handler)
        } catch (_: Exception) {
        }

        val filter = IntentFilter()
        META_ACTIONS.forEach { filter.addAction(it) }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                registerReceiver(metaReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(metaReceiver, filter)
            }
        } catch (_: Exception) {
        }

        // Lê as notificações de mídia que já estão na barra
        try {
            activeNotifications?.forEach { handleNotification(it) }
        } catch (_: Exception) {
        }
        refresh()
    }

    override fun onListenerDisconnected() {
        cleanup()
        MediaHub.listenerConnected = false
        publish()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        cleanup()
        MediaHub.listenerConnected = false
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun cleanup() {
        try { sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener) } catch (_: Exception) {}
        try { audioManager?.unregisterAudioPlaybackCallback(playbackCallback) } catch (_: Exception) {}
        try { unregisterReceiver(metaReceiver) } catch (_: Exception) {}
        sessionManager = null
        audioManager = null
        setActive(null)
        notifControllers.clear()
    }

    // ------------------------------------------------------------ notificações

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null && handleNotification(sbn)) refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        val a = notifControllers.remove(pkg) != null
        val b = notifText.remove(pkg) != null
        if (a || b) refresh()
    }

    /** Guarda sessão/texto de notificações de mídia. Retorna true se for de mídia. */
    @Suppress("DEPRECATION")
    private fun handleNotification(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName == packageName) return false
        val n = sbn.notification ?: return false
        val ex = n.extras ?: return false
        val token = try {
            ex.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        } catch (_: Exception) {
            null
        }
        if (token != null) {
            try {
                notifControllers[sbn.packageName] = MediaController(this, token)
            } catch (_: Exception) {
            }
            return true
        }
        if (n.category == Notification.CATEGORY_TRANSPORT) {
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            notifText[sbn.packageName] = title to text
            return true
        }
        return false
    }

    // ------------------------------------------------------------ escolha da sessão

    private fun refresh() {
        val fromSystem = try {
            sessionManager?.getActiveSessions(me)
        } catch (_: SecurityException) {
            null
        } ?: emptyList()

        val all = fromSystem.toMutableList()
        for (c in notifControllers.values) {
            if (all.none { it.sessionToken == c.sessionToken }) all.add(c)
        }

        val current = active?.sessionToken
        val chosen = all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: all.firstOrNull { it.sessionToken == current }
            ?: all.firstOrNull()
        if (chosen?.sessionToken != current) setActive(chosen)

        MediaHub.debugInfo = buildString {
            append("Sessões encontradas: ")
            append(if (all.isEmpty()) "nenhuma" else all.joinToString { c ->
                val st = when (c.playbackState?.state) {
                    PlaybackState.STATE_PLAYING -> "tocando"
                    PlaybackState.STATE_PAUSED -> "pausado"
                    else -> "parado"
                }
                "${c.packageName} ($st)"
            })
            if (notifText.isNotEmpty()) append("\nNotificações de player: ${notifText.keys.joinToString()}")
            broadcastInfo?.let { append("\nPlayer de fábrica: ${it.title ?: "-"}") }
            append("\nÁudio tocando agora: ${if (MediaHub.isMusicActive(this@MediaListenerService)) "sim" else "não"}")
        }
        schedulePublish()
    }

    private fun setActive(c: MediaController?) {
        try { active?.unregisterCallback(callback) } catch (_: Exception) {}
        active = c
        try { c?.registerCallback(callback, handler) } catch (_: Exception) {}
        MediaHub.controller = c
    }

    // ------------------------------------------------------------ publicação

    private fun schedulePublish() {
        handler.removeCallbacks(publishRunnable)
        handler.postDelayed(publishRunnable, 150)
    }

    private fun publish() {
        val musicActive = MediaHub.isMusicActive(this)
        val c = active
        val fromSession = c?.let { fromController(it) }

        val np = when {
            fromSession != null && fromSession.hasMedia -> fromSession
            broadcastInfo?.hasMedia == true -> broadcastInfo!!.copy(
                isPlaying = broadcastInfo!!.isPlaying || musicActive
            )
            notifText.isNotEmpty() -> {
                val e = notifText.entries.last()
                NowPlaying(
                    title = e.value.first,
                    artist = e.value.second,
                    isPlaying = musicActive,
                    packageName = e.key
                )
            }
            fromSession != null -> fromSession
            else -> NowPlaying(isPlaying = musicActive)
        }

        MediaHub.nowPlaying = np
        // Só redesenha o widget quando algo visível mudou
        val shown = MediaHub.displayState(this)
        if (shown != lastShown) {
            lastShown = shown
            WidgetUpdater.updateAll(this)
        }
    }

    private fun fromController(c: MediaController): NowPlaying {
        val md = try { c.metadata } catch (_: Exception) { null }
        val state = try { c.playbackState?.state } catch (_: Exception) { null }
        val title = md.text(MediaMetadata.METADATA_KEY_TITLE)
            ?: md.text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = md.text(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md.text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md.text(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        val album = md.text(MediaMetadata.METADATA_KEY_ALBUM)
        return NowPlaying(
            title = title,
            artist = artist,
            album = album,
            art = scaledArt(md, "$title|$artist|$album"),
            isPlaying = state == PlaybackState.STATE_PLAYING ||
                state == PlaybackState.STATE_BUFFERING,
            packageName = c.packageName
        )
    }

    private fun MediaMetadata?.text(key: String): String? =
        this?.getString(key)?.takeIf { it.isNotBlank() }

    /** Reduz a capa para no máximo 320 px e reaproveita enquanto a faixa não mudar. */
    private fun scaledArt(md: MediaMetadata?, key: String): Bitmap? {
        val src = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: return null
        val fullKey = "$key|${src.width}x${src.height}"
        if (fullKey == artKey) return artScaled
        val scaled = try {
            val soft = if (src.config == Bitmap.Config.HARDWARE)
                src.copy(Bitmap.Config.ARGB_8888, false) else src
            val k = 320f / max(soft.width, soft.height)
            if (k < 1f) Bitmap.createScaledBitmap(
                soft,
                (soft.width * k).roundToInt().coerceAtLeast(1),
                (soft.height * k).roundToInt().coerceAtLeast(1),
                true
            ) else soft
        } catch (_: Exception) {
            null
        }
        artKey = fullKey
        artScaled = scaled
        return scaled
    }

    companion object {
        /** Broadcasts de "música mudou" usados por vários players, inclusive de fábrica. */
        private val META_ACTIONS = listOf(
            "com.android.music.metachanged",
            "com.android.music.playstatechanged",
            "com.android.music.playbackcomplete",
            "com.android.music.queuechanged",
            "com.miui.player.metachanged",
            "com.htc.music.metachanged",
            "com.sec.android.app.music.metachanged",
            "com.samsung.sec.android.MusicPlayer.metachanged",
            "com.sonyericsson.music.metachanged",
            "com.andrew.apollo.metachanged",
            "com.spotify.music.metadatachanged",
            "com.spotify.music.playbackstatechanged",
            "com.amazon.mp3.metachanged",
            "com.real.IMP.metachanged",
            "fm.last.android.metachanged"
        )
    }
}
