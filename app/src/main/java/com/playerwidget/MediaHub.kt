package com.playerwidget

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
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

    /** true enquanto o MediaListenerService está ligado pelo sistema. */
    @Volatile var listenerConnected: Boolean = false

    /** Texto de diagnóstico exibido nas configurações. */
    @Volatile var debugInfo: String = ""

    fun hasNotificationAccess(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver, "enabled_notification_listeners"
        ) ?: return false
        val me = ComponentName(context, MediaListenerService::class.java)
        return enabled.split(":").any { ComponentName.unflattenFromString(it) == me }
    }

    /** Há algum áudio de música tocando no aparelho (de qualquer app)? */
    fun isMusicActive(context: Context): Boolean = try {
        (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isMusicActive
    } catch (_: Exception) {
        false
    }

    /**
     * O que o widget deve mostrar. Se nenhum player informar o estado pela sessão
     * de mídia, usa "tem música tocando no aparelho?" para o ícone de play/pausa.
     */
    /**
     * Na central multimídia, os botões vão para o celular (Bluetooth), a não ser que
     * um player da própria central esteja tocando.
     */
    fun useCarBluetooth(context: Context): Boolean {
        if (!CarBluetooth.isCarDevice(context)) return false
        val np = nowPlaying
        val localPlaying = np.isPlaying && np.packageName != null &&
            !CarBluetooth.isBluetoothPackage(np.packageName)
        return !localPlaying
    }

    /** O widget deve mostrar a música do celular via Bluetooth da central? */
    fun showingCarBluetooth(context: Context): Boolean =
        useCarBluetooth(context) && (CarBluetooth.nowPlaying.hasMedia || !nowPlaying.hasMedia)

    fun displayState(context: Context): NowPlaying {
        val np = nowPlaying
        // Central multimídia: música do celular chegando pelo Bluetooth
        if (showingCarBluetooth(context)) return CarBluetooth.nowPlaying
        return if (controller == null) np.copy(isPlaying = np.isPlaying || isMusicActive(context)) else np
    }
}
