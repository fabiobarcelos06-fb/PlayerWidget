package com.volumeporapp

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Process
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

/**
 * O "motor": descobre quais apps estão tocando áudio e aplica o volume salvo
 * no perfil do dispositivo conectado. Usa o Shizuku para conversar com o
 * serviço de áudio do Android.
 */
object Engine {
    private lateinit var ctx: Context
    private val thread = HandlerThread("engine").apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())

    @Volatile var currentProfile: String = Store.DEFAULT_PROFILE
        private set
    @Volatile var status: String = "Iniciando..."
        private set
    @Volatile var playingNow: List<String> = emptyList()
        private set

    private val listeners = mutableSetOf<() -> Unit>()
    private var audioService: Any? = null

    fun init(c: Context) {
        ctx = c.applicationContext
        currentProfile = Devices.currentProfile(ctx)
        Store.addProfile(currentProfile)
    }

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun notifyListeners() = main.post { listeners.toList().forEach { it() } }

    // ---------- Shizuku ----------
    fun shizukuRunning(): Boolean = try { Shizuku.pingBinder() } catch (_: Throwable) { false }

    fun shizukuGranted(): Boolean = try {
        shizukuRunning() && !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) { false }

    fun resetBinder() { audioService = null }

    private fun service(): Any {
        audioService?.let { return it }
        val raw = SystemServiceHelper.getSystemService("audio")
            ?: throw IllegalStateException("serviço de áudio não encontrado")
        val binder = ShizukuBinderWrapper(raw)
        val stub = Class.forName("android.media.IAudioService\$Stub")
        val s = stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
        audioService = s
        return s
    }

    @Suppress("UNCHECKED_CAST")
    private fun activeConfigs(): List<AudioPlaybackConfiguration> {
        val s = service()
        return s.javaClass.getMethod("getActivePlaybackConfigurations").invoke(s)
            as List<AudioPlaybackConfiguration>
    }

    // ---------- perfil ----------
    /** Verifica qual dispositivo está conectado; se mudou, troca o perfil e aplica. */
    fun refreshProfile() {
        val p = Devices.currentProfile(ctx)
        if (p != currentProfile) {
            currentProfile = p
            Store.addProfile(p)
            notifyListeners()
        }
        requestApply()
    }

    // ---------- aplicar volumes ----------
    fun requestApply(delayMs: Long = 0) {
        worker.removeCallbacks(applyTask)
        worker.postDelayed(applyTask, delayMs)
    }

    private val applyTask = Runnable { applyNow() }

    private fun applyNow() {
        if (!shizukuRunning()) { setStatus("O Shizuku não está ativo"); return }
        if (!shizukuGranted()) { setStatus("Falta dar permissão no Shizuku"); return }

        val configs = try {
            activeConfigs()
        } catch (e: Throwable) {
            resetBinder()
            try { activeConfigs() } catch (e2: Throwable) {
                setStatus("Erro ao ler o áudio: ${rootMsg(e2)}"); return
            }
        }

        val pm = ctx.packageManager
        val managed = Store.managedApps()
        val profile = currentProfile
        val playing = linkedSetOf<String>()
        var anonymous = 0
        var newApp = false

        for (c in configs) {
            val uid = try {
                c.javaClass.getMethod("getClientUid").invoke(c) as Int
            } catch (_: Throwable) { -1 }
            if (uid < 0) { anonymous++; continue }
            if (uid < Process.FIRST_APPLICATION_UID) continue
            val pkg = pm.getPackagesForUid(uid)?.firstOrNull() ?: continue
            if (pkg == ctx.packageName) continue
            playing.add(pkg)
            if (Store.addApp(pkg)) newApp = true

            if (pkg !in managed) continue
            val vol = (Store.volume(profile, pkg) ?: 100) / 100f
            try {
                val proxy = c.javaClass.getMethod("getPlayerProxy").invoke(c) ?: continue
                proxy.javaClass.getMethod("setVolume", Float::class.javaPrimitiveType)
                    .invoke(proxy, vol)
            } catch (_: Throwable) {
                // player já foi encerrado; ignora
            }
        }

        playingNow = playing.toList()
        val st = when {
            configs.isEmpty() -> "Funcionando. Nada tocando agora."
            anonymous == configs.size ->
                "O sistema escondeu os apps (${configs.size} tocando). O Shizuku precisa estar ativo pelo ADB."
            else -> "Funcionando. Tocando agora: ${playing.size} app(s)."
        }
        setStatus(st, force = newApp)
    }

    private fun setStatus(s: String, force: Boolean = false) {
        if (s != status || force) { status = s; notifyListeners() } else status = s
    }

    private fun rootMsg(t: Throwable): String {
        var e: Throwable = t
        while (e.cause != null) e = e.cause!!
        return e.message ?: e.javaClass.simpleName
    }
}
