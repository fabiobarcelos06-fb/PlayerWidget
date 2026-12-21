package com.playerwidget

import android.content.Context
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.view.KeyEvent

/**
 * Ações dos botões. Usa a sessão de mídia ativa quando existe; se não houver
 * (acesso às notificações não liberado), envia teclas de mídia ao sistema,
 * que funcionam com a maioria dos players.
 */
object MediaActions {

    /** Sem player local, mas com o celular conectado por Bluetooth (central multimídia). */
    private fun useCarBluetooth(ctx: Context): Boolean = MediaHub.useCarBluetooth(ctx)

    fun previous(ctx: Context) {
        if (useCarBluetooth(ctx)) { CarBluetooth.send(ctx, CarBluetooth.Cmd.PREV); return }
        transport(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS) { it.skipToPrevious() }
    }

    fun next(ctx: Context) {
        if (useCarBluetooth(ctx)) { CarBluetooth.send(ctx, CarBluetooth.Cmd.NEXT); return }
        transport(ctx, KeyEvent.KEYCODE_MEDIA_NEXT) { it.skipToNext() }
    }

    fun playPause(ctx: Context) {
        if (useCarBluetooth(ctx)) { CarBluetooth.send(ctx, CarBluetooth.Cmd.PLAY_PAUSE); return }
        val c = MediaHub.controller
        if (c != null) {
            try {
                if (c.playbackState?.state == PlaybackState.STATE_PLAYING) {
                    c.transportControls.pause()
                } else {
                    c.transportControls.play()
                }
                return
            } catch (_: Exception) {
            }
        }
        sendKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    }

    fun volume(ctx: Context, up: Boolean) {
        // Na central: pede ao celular para mudar o volume (se ele aceitar)
        if (useCarBluetooth(ctx)) CarBluetooth.volume(up)
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI
        )
    }

    private fun transport(
        ctx: Context,
        keyCode: Int,
        action: (MediaController.TransportControls) -> Unit
    ) {
        val c = MediaHub.controller
        if (c != null) {
            try {
                action(c.transportControls)
                return
            } catch (_: Exception) {
            }
        }
        sendKey(ctx, keyCode)
    }

    private fun sendKey(ctx: Context, keyCode: Int) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }
}
