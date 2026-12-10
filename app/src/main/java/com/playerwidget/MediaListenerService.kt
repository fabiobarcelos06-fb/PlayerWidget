package com.playerwidget

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Com o "acesso às notificações" liberado, este serviço enxerga as sessões de mídia
 * de qualquer player (Spotify, YouTube Music, player da central...) e mantém o
 * widget atualizado com título, artista, álbum, capa e estado (tocando/pausado).
 */
class MediaListenerService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private var sessionManager: MediaSessionManager? = null
    private var active: MediaController? = null

    private var artKey: String? = null
    private var artScaled: Bitmap? = null

    private val me by lazy { ComponentName(this, MediaListenerService::class.java) }

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { list -> choose(list) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = schedulePublish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onSessionDestroyed() = refresh()
    }

    private val publishRunnable = Runnable { publish() }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        sessionManager = msm
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, me, handler)
        } catch (_: SecurityException) {
        }
        refresh()
    }

    override fun onListenerDisconnected() {
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (_: Exception) {
        }
        sessionManager = null
        setActive(null)
        publish()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        setActive(null)
        super.onDestroy()
    }

    private fun refresh() {
        val list = try {
            sessionManager?.getActiveSessions(me)
        } catch (_: SecurityException) {
            null
        }
        choose(list)
    }

    /** Prefere a sessão que está tocando; senão mantém a atual; senão a primeira. */
    private fun choose(list: List<MediaController>?) {
        val current = active?.sessionToken
        val chosen = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list?.firstOrNull { it.sessionToken == current }
            ?: list?.firstOrNull()
        if (chosen?.sessionToken != current) setActive(chosen)
        schedulePublish()
    }

    private fun setActive(c: MediaController?) {
        try {
            active?.unregisterCallback(callback)
        } catch (_: Exception) {
        }
        active = c
        try {
            c?.registerCallback(callback, handler)
        } catch (_: Exception) {
        }
        MediaHub.controller = c
    }

    private fun schedulePublish() {
        handler.removeCallbacks(publishRunnable)
        handler.postDelayed(publishRunnable, 120)
    }

    private fun publish() {
        val c = active
        val np = if (c == null) NowPlaying() else {
            val md = try { c.metadata } catch (_: Exception) { null }
            val state = try { c.playbackState?.state } catch (_: Exception) { null }
            val title = md.text(MediaMetadata.METADATA_KEY_TITLE)
                ?: md.text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            val artist = md.text(MediaMetadata.METADATA_KEY_ARTIST)
                ?: md.text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: md.text(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            val album = md.text(MediaMetadata.METADATA_KEY_ALBUM)
            NowPlaying(
                title = title,
                artist = artist,
                album = album,
                art = scaledArt(md, "$title|$artist|$album"),
                isPlaying = state == PlaybackState.STATE_PLAYING ||
                    state == PlaybackState.STATE_BUFFERING,
                packageName = c.packageName
            )
        }
        if (np != MediaHub.nowPlaying) {
            MediaHub.nowPlaying = np
            WidgetUpdater.updateAll(this)
        }
    }

    private fun MediaMetadata?.text(key: String): String? =
        this?.getString(key)?.takeIf { it.isNotBlank() }

    /** Reduz a capa para no máximo 320 px e reaproveita enquanto a faixa não mudar. */
    private fun scaledArt(md: MediaMetadata?, key: String): Bitmap? {
        val src = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (src == null) {
            artKey = null; artScaled = null
            return null
        }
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
}
