package com.playerwidget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.graphics.ImageDecoder
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.max

/** Avisa as telas abertas (launcher) quando a música ou o visual mudam. */
object UiBus {
    private val listeners = CopyOnWriteArraySet<Runnable>()
    private val main = Handler(Looper.getMainLooper())

    fun add(r: Runnable) = listeners.add(r)
    fun remove(r: Runnable) = listeners.remove(r)

    fun notifyChanged() {
        for (r in listeners) main.post(r)
    }
}

/** Preferências do launcher: atalhos favoritos e imagem de fundo. */
object LauncherPrefs {
    private const val PREFS = "launcher"
    private const val BG_FILE = "launcher_bg.jpg"

    /** Apps colocados como atalho na primeira vez, se estiverem instalados. */
    private val DEFAULT_PACKAGES = listOf(
        "com.waze",
        "com.google.android.apps.maps",
        "com.autochips.bluetooth",
        "com.google.android.youtube",
        "com.spotify.music",
        "com.android.chrome"
    )

    fun favorites(ctx: Context): MutableList<ComponentName> {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.getBoolean("initialized", false)) {
            val defaults = DEFAULT_PACKAGES.mapNotNull {
                ctx.packageManager.getLaunchIntentForPackage(it)?.component
            }
            saveFavorites(ctx, defaults)
            p.edit().putBoolean("initialized", true).apply()
        }
        val raw = p.getString("favorites", "") ?: ""
        return raw.split("\n").filter { it.isNotBlank() }
            .mapNotNull { ComponentName.unflattenFromString(it) }
            .toMutableList()
    }

    fun saveFavorites(ctx: Context, list: List<ComponentName>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("favorites", list.joinToString("\n") { it.flattenToString() })
            .apply()
    }

    fun isFavorite(ctx: Context, cn: ComponentName) = favorites(ctx).contains(cn)

    fun toggleFavorite(ctx: Context, cn: ComponentName): Boolean {
        val list = favorites(ctx)
        val added = if (list.contains(cn)) { list.remove(cn); false } else { list.add(cn); true }
        saveFavorites(ctx, list)
        UiBus.notifyChanged()
        return added
    }

    // -------------------------------------------------------------- 6 atalhos (3 em cada lateral)

    const val SLOT_COUNT = 6

    fun slot(ctx: Context, i: Int): ComponentName? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("slot$i", null)
            ?.let { ComponentName.unflattenFromString(it) }

    fun setSlot(ctx: Context, i: Int, cn: ComponentName?) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("slot$i", cn?.flattenToString())
            .apply()
        UiBus.notifyChanged()
    }

    // -------------------------------------------------------------- fundo

    private fun bgFile(ctx: Context) = File(ctx.filesDir, BG_FILE)

    fun hasBackground(ctx: Context) = bgFile(ctx).exists()

    /** Carrega o fundo reduzido para o tamanho da tela. */
    fun loadBackground(ctx: Context, reqW: Int, reqH: Int): Bitmap? {
        val f = bgFile(ctx)
        if (!f.exists()) return null
        return try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            var s = 1
            while (o.outWidth / (s * 2) >= reqW && o.outHeight / (s * 2) >= reqH) s *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
        } catch (_: Throwable) {
            null
        }
    }

    /** Último erro ao definir o fundo (para mostrar ao usuário). */
    @Volatile var lastError: String = ""

    /**
     * Copia a imagem escolhida para o app, reduzida para no máximo 1920 px.
     * No Android 9+ usa o ImageDecoder (lê JPEG, PNG, WebP e HEIC e já corrige a rotação da foto).
     */
    fun setBackground(ctx: Context, uri: Uri): Boolean {
        lastError = ""
        val bmp: Bitmap? = try {
            if (Build.VERSION.SDK_INT >= 28) {
                val src = ImageDecoder.createSource(ctx.contentResolver, uri)
                ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val k = 1920f / max(w, h)
                    if (k < 1f) decoder.setTargetSize((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1))
                }
            } else {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
                var s = 1
                while (max(o.outWidth, o.outHeight) / s > 1920) s *= 2
                ctx.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s })
                }
            }
        } catch (e: Throwable) {
            lastError = e.javaClass.simpleName + (e.message?.let { ": $it" } ?: "")
            null
        }
        if (bmp == null) {
            if (lastError.isEmpty()) lastError = "formato de imagem não reconhecido"
            return false
        }
        return try {
            val tmp = File(ctx.filesDir, "$BG_FILE.tmp")
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            val dst = bgFile(ctx)
            dst.delete()
            tmp.renameTo(dst)
            bgVersion++
            UiBus.notifyChanged()
            true
        } catch (e: Throwable) {
            lastError = e.javaClass.simpleName
            false
        }
    }

    /** Muda a cada imagem nova, para o launcher saber que precisa recarregar. */
    @Volatile var bgVersion = 0

    fun backgroundKey(ctx: Context): String {
        val f = bgFile(ctx)
        return if (f.exists()) "img:${f.lastModified()}:${f.length()}:$bgVersion" else "none"
    }

    fun clearBackground(ctx: Context) {
        bgFile(ctx).delete()
        bgVersion++
        UiBus.notifyChanged()
    }

    // -------------------------------------------------------------- abrir apps

    fun launch(ctx: Context, cn: ComponentName): Boolean = try {
        ctx.startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        )
        true
    } catch (_: Exception) {
        false
    }
}
