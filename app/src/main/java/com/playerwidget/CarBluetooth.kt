package com.playerwidget

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent

/**
 * Música do celular tocando na central pelo Bluetooth (central = receptor A2DP).
 *
 * Centrais com Android 8.x e pilha Bluetooth padrão (ex.: chips Autochips) têm:
 *  - o serviço A2dpMediaBrowserService, que expõe uma sessão de mídia com título,
 *    artista, álbum e comandos (play, pausa, próxima, anterior) enviados ao celular;
 *  - o broadcast TRACK_EVENT do controlador AVRCP, com os dados da faixa.
 * Também usamos o comando AVRCP "pass-through" para volume e como reserva.
 *
 * Em celulares (Android 12+) nada disso existe/é usado: start() não faz nada.
 */
object CarBluetooth {

    private const val BT_PKG = "com.android.bluetooth"
    private const val MBS = "com.android.bluetooth.a2dpsink.mbs.A2dpMediaBrowserService"
    private const val ACTION_TRACK_EVENT = "android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT"
    private const val EXTRA_METADATA = "android.bluetooth.avrcp-controller.profile.extra.METADATA"
    private const val EXTRA_PLAYBACK = "android.bluetooth.avrcp-controller.profile.extra.PLAYBACK"
    private const val PROFILE_AVRCP_CONTROLLER = 12
    private const val VENDOR_PKG = "com.autochips.bluetooth"

    // Códigos AVRCP pass-through
    private const val KEY_VOL_UP = 0x41
    private const val KEY_VOL_DOWN = 0x42
    private const val KEY_PLAY = 0x44
    private const val KEY_PAUSE = 0x46
    private const val KEY_FORWARD = 0x4B
    private const val KEY_BACKWARD = 0x4C

    @Volatile var nowPlaying: NowPlaying = NowPlaying()
    @Volatile var status: String = "Bluetooth do carro: não verificado"

    private val handler = Handler(Looper.getMainLooper())
    private var appCtx: Context? = null
    private var browser: MediaBrowser? = null
    private var controller: MediaController? = null
    private var avrcpProxy: BluetoothProfile? = null
    private var receiverRegistered = false
    private var supported: Boolean? = null

    private var carDevice: Boolean? = null

    /** É uma central com receptor Bluetooth de música (app Bluetooth do fabricante ou serviço A2DP)? */
    fun isCarDevice(ctx: Context): Boolean {
        carDevice?.let { return it }
        val pm = ctx.packageManager
        val vendor = try { pm.getPackageInfo(VENDOR_PKG, 0); true } catch (_: Exception) { false }
        val r = Build.VERSION.SDK_INT < 31 && (vendor || isSupported(ctx))
        carDevice = r
        return r
    }

    /** Pacotes que representam a música vinda do celular pelo Bluetooth. */
    fun isBluetoothPackage(pkg: String?) = pkg == BT_PKG || pkg == VENDOR_PKG

    /** Há conexão para controlar a música do celular pelo Bluetooth? */
    val hasControl: Boolean
        get() = controller != null || connectedDevice() != null

    fun start(ctx: Context) {
        val app = ctx.applicationContext
        handler.post { startOnMain(app) }
    }

    private fun isSupported(ctx: Context): Boolean {
        supported?.let { return it }
        val ok = Build.VERSION.SDK_INT < 31 && try {
            ctx.packageManager.getServiceInfo(ComponentName(BT_PKG, MBS), 0)
            true
        } catch (_: Exception) {
            false
        }
        supported = ok
        return ok
    }

    private fun startOnMain(app: Context) {
        appCtx = app
        if (Build.VERSION.SDK_INT >= 31 || BluetoothAdapter.getDefaultAdapter() == null) {
            status = "Bluetooth do carro: não disponível neste aparelho"
            return
        }

        if (!receiverRegistered) {
            try {
                val f = IntentFilter(ACTION_TRACK_EVENT)
                if (Build.VERSION.SDK_INT >= 33) {
                    app.registerReceiver(trackReceiver, f, Context.RECEIVER_EXPORTED)
                } else {
                    app.registerReceiver(trackReceiver, f)
                }
                receiverRegistered = true
            } catch (_: Exception) {
            }
        }

        if (avrcpProxy == null) {
            try {
                BluetoothAdapter.getDefaultAdapter()
                    ?.getProfileProxy(app, proxyListener, PROFILE_AVRCP_CONTROLLER)
            } catch (_: Exception) {
            }
        }

        if (!isSupported(app)) {
            if (avrcpProxy == null) status = "Bluetooth do carro: só comandos (sem serviço de mídia)"
            return
        }

        val b = browser
        if (b != null && (b.isConnected || connecting)) return
        try {
            b?.disconnect()
        } catch (_: Exception) {
        }
        connecting = true
        browser = MediaBrowser(app, ComponentName(BT_PKG, MBS), connectionCallback, null)
        try {
            browser?.connect()
        } catch (e: Exception) {
            connecting = false
            status = "Bluetooth do carro: erro ao conectar (${e.javaClass.simpleName})"
        }
    }

    private var connecting = false

    private val connectionCallback = object : MediaBrowser.ConnectionCallback() {
        override fun onConnected() {
            connecting = false
            val b = browser ?: return
            val ctx = appCtx ?: return
            try {
                val c = MediaController(ctx, b.sessionToken)
                try { controller?.unregisterCallback(controllerCallback) } catch (_: Exception) {}
                controller = c
                c.registerCallback(controllerCallback, handler)
                status = "Bluetooth do carro: conectado"
                update(c.metadata, c.playbackState)
            } catch (e: Exception) {
                status = "Bluetooth do carro: erro (${e.javaClass.simpleName})"
            }
        }

        override fun onConnectionSuspended() {
            connecting = false
            controller = null
            status = "Bluetooth do carro: reconectando"
            retryLater()
        }

        override fun onConnectionFailed() {
            connecting = false
            controller = null
            status = "Bluetooth do carro: falha ao conectar"
            retryLater()
        }
    }

    private fun retryLater() {
        handler.postDelayed({ appCtx?.let { startOnMain(it) } }, 5000)
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) =
            update(metadata, controller?.playbackState)

        override fun onPlaybackStateChanged(state: PlaybackState?) =
            update(controller?.metadata, state)

        override fun onSessionDestroyed() {
            controller = null
            status = "Bluetooth do carro: sessão encerrada"
            retryLater()
        }
    }

    private val trackReceiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(context: Context, intent: Intent) {
            val md = try { intent.getParcelableExtra<MediaMetadata>(EXTRA_METADATA) } catch (_: Exception) { null }
            val st = try { intent.getParcelableExtra<PlaybackState>(EXTRA_PLAYBACK) } catch (_: Exception) { null }
            update(md ?: controller?.metadata, st ?: controller?.playbackState)
        }
    }

    private val proxyListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == PROFILE_AVRCP_CONTROLLER) avrcpProxy = proxy
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == PROFILE_AVRCP_CONTROLLER) avrcpProxy = null
        }
    }

    private fun update(md: MediaMetadata?, st: PlaybackState?) {
        fun text(key: String) = md?.getString(key)?.takeIf { it.isNotBlank() }
        val prev = nowPlaying
        val title = text(MediaMetadata.METADATA_KEY_TITLE)
        val np = NowPlaying(
            title = title ?: prev.title,
            artist = text(MediaMetadata.METADATA_KEY_ARTIST) ?: if (title == null) prev.artist else null,
            album = text(MediaMetadata.METADATA_KEY_ALBUM) ?: if (title == null) prev.album else null,
            isPlaying = if (st != null) {
                st.state == PlaybackState.STATE_PLAYING || st.state == PlaybackState.STATE_BUFFERING
            } else prev.isPlaying,
            packageName = null
        )
        if (np != nowPlaying) {
            nowPlaying = np
            appCtx?.let { WidgetUpdater.updateAll(it) }
        }
    }

    // ---------------------------------------------------------------- comandos

    enum class Cmd { PREV, NEXT, PLAY_PAUSE }

    /** Formas de enviar comandos ao celular. Escolhida nas configurações. */
    const val METHOD_SESSION = 0   // sessão de mídia do Bluetooth (A2dpMediaBrowserService)
    const val METHOD_VENDOR = 1    // botão de mídia do app Bluetooth do fabricante
    const val METHOD_AVRCP = 2     // comando AVRCP direto

    val METHOD_NAMES = arrayOf(
        "A — Sessão de mídia do Bluetooth",
        "B — Botão de mídia do app Bluetooth",
        "C — Comando AVRCP direto"
    )

    private const val PREFS = "car_bluetooth"

    fun method(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("method", METHOD_SESSION)

    fun setMethod(ctx: Context, m: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("method", m).apply()
    }

    /**
     * Envia pelo método escolhido. Se ele não estiver pronto (ex.: app acabou de abrir e a
     * sessão ainda não conectou), tenta os outros, na ordem, sem repetir o comando.
     */
    fun send(ctx: Context, cmd: Cmd): Boolean {
        start(ctx)
        val first = method(ctx)
        val order = listOf(first) + listOf(METHOD_SESSION, METHOD_VENDOR, METHOD_AVRCP).filter { it != first }
        for (m in order) if (send(ctx, cmd, m)) return true
        return false
    }

    /** Envia o comando pelo método indicado. Retorna false se o método não estiver disponível. */
    fun send(ctx: Context, cmd: Cmd, method: Int): Boolean {
        val playing = nowPlaying.isPlaying
        val ok = when (method) {
            METHOD_SESSION -> {
                val c = controller ?: return false
                try {
                    val t = c.transportControls
                    when (cmd) {
                        Cmd.PREV -> t.skipToPrevious()
                        Cmd.NEXT -> t.skipToNext()
                        Cmd.PLAY_PAUSE -> if (playing) t.pause() else t.play()
                    }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            METHOD_VENDOR -> vendorMediaKey(
                ctx,
                when (cmd) {
                    Cmd.PREV -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    Cmd.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
                    Cmd.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                }
            )
            else -> passThrough(
                when (cmd) {
                    Cmd.PREV -> KEY_BACKWARD
                    Cmd.NEXT -> KEY_FORWARD
                    Cmd.PLAY_PAUSE -> if (playing) KEY_PAUSE else KEY_PLAY
                }
            )
        }
        if (ok && cmd == Cmd.PLAY_PAUSE) nowPlaying = nowPlaying.copy(isPlaying = !playing)
        return ok
    }

    /** Entrega a tecla de mídia direto ao receptor do app Bluetooth do fabricante. */
    private fun vendorMediaKey(ctx: Context, keyCode: Int): Boolean = try {
        val target = ComponentName(VENDOR_PKG, "$VENDOR_PKG.receiver.MediaButtonReceiver")
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val i = Intent(Intent.ACTION_MEDIA_BUTTON)
                .setComponent(target)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(action, keyCode))
            ctx.sendBroadcast(i)
        }
        true
    } catch (_: Exception) {
        false
    }

    /** Pede ao celular para mudar o volume (nem todo celular aceita). */
    fun volume(up: Boolean): Boolean = passThrough(if (up) KEY_VOL_UP else KEY_VOL_DOWN)

    private fun connectedDevice(): BluetoothDevice? = try {
        avrcpProxy?.connectedDevices?.firstOrNull()
    } catch (_: Exception) {
        null
    }

    /** Envia uma tecla AVRCP ao celular (API oculta do Android 8, chamada por reflexão). */
    private fun passThrough(code: Int): Boolean {
        val proxy = avrcpProxy ?: return false
        val device = connectedDevice() ?: return false
        return try {
            val m = proxy.javaClass.getMethod(
                "sendPassThroughCmd",
                BluetoothDevice::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )
            m.invoke(proxy, device, code, 0) // pressionar
            m.invoke(proxy, device, code, 1) // soltar
            true
        } catch (_: Exception) {
            false
        }
    }
}
