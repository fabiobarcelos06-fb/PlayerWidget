package com.playerwidget

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.session.MediaController
import android.provider.Settings

/** O que está tocando agora. */
data class NowPlaying(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val art: Bitmap? = null,
    val isPlaying: Boolean = false,
    val packageName: String? = null
) {
    val hasMedia: Boolean get() = !title.isNullOrBlank() || !artist.isNullOrBlank()
}

/** Estado compartilhado entre o serviço de mídia, o widget e as configurações. */
object MediaHub {
    @Volatile var nowPlaying: NowPlaying = NowPlaying()
    @Volatile var controller: MediaController? = null

    fun hasNotificationAccess(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver, "enabled_notification_listeners"
        ) ?: return false
        val me = ComponentName(context, MediaListenerService::class.java)
        return enabled.split(":").any { ComponentName.unflattenFromString(it) == me }
    }
}
