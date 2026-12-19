package com.volumeporapp

import android.content.Context
import android.content.SharedPreferences

/**
 * Guarda tudo no aparelho:
 *  - os perfis (um por dispositivo: "Honda Fit", "JBL Flip 5", "Alto-falante do celular"...)
 *  - o volume (0 a 100%) de cada app dentro de cada perfil
 *  - a lista de apps que aparecem na tela
 */
object Store {
    const val DEFAULT_PROFILE = "Alto-falante do celular"
    const val WIRED_PROFILE = "Fone com fio"

    private lateinit var prefs: SharedPreferences

    // Apps populares já colocados na lista se estiverem instalados.
    val SEED_APPS = listOf(
        "com.spotify.music",
        "deezer.android.app",
        "com.google.android.youtube",
        "com.google.android.apps.youtube.music",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.instagram.android",
        "com.zhiliaoapp.musically",
        "com.amazon.mp3",
        "com.google.android.apps.maps",
        "com.waze"
    )

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("volumes", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("seeded", false)) {
            val pm = ctx.packageManager
            val installed = SEED_APPS.filter {
                try {
                    pm.getApplicationInfo(it, 0); true
                } catch (_: Exception) {
                    false
                }
            }
            prefs.edit()
                .putStringSet("apps", installed.toSet())
                .putStringSet("profiles", setOf(DEFAULT_PROFILE))
                .putBoolean("seeded", true)
                .apply()
        }
    }

    // ---- perfis ----
    fun profiles(): List<String> {
        val set = prefs.getStringSet("profiles", emptySet())!!.toMutableSet()
        set.add(DEFAULT_PROFILE)
        return listOf(DEFAULT_PROFILE) + set.filter { it != DEFAULT_PROFILE }.sorted()
    }

    fun addProfile(name: String) {
        val set = prefs.getStringSet("profiles", emptySet())!!.toMutableSet()
        if (set.add(name)) prefs.edit().putStringSet("profiles", set).apply()
    }

    fun removeProfile(name: String) {
        if (name == DEFAULT_PROFILE) return
        val set = prefs.getStringSet("profiles", emptySet())!!.toMutableSet()
        set.remove(name)
        val ed = prefs.edit().putStringSet("profiles", set)
        prefs.all.keys.filter { it.startsWith("vol|$name|") }.forEach { ed.remove(it) }
        ed.apply()
    }

    // ---- apps ----
    fun apps(): Set<String> = prefs.getStringSet("apps", emptySet())!!.toSet()

    /** Retorna true se o app era novo na lista. */
    fun addApp(pkg: String): Boolean {
        val set = apps().toMutableSet()
        if (!set.add(pkg)) return false
        prefs.edit().putStringSet("apps", set).apply()
        return true
    }

    fun removeApp(pkg: String) {
        val set = apps().toMutableSet()
        set.remove(pkg)
        val ed = prefs.edit().putStringSet("apps", set)
        prefs.all.keys.filter { it.startsWith("vol|") && it.endsWith("|$pkg") }.forEach { ed.remove(it) }
        ed.apply()
    }

    // ---- volumes ----
    fun volume(profile: String, pkg: String): Int? =
        if (prefs.contains(key(profile, pkg))) prefs.getInt(key(profile, pkg), 100) else null

    fun setVolume(profile: String, pkg: String, value: Int) {
        prefs.edit().putInt(key(profile, pkg), value.coerceIn(0, 100)).apply()
    }

    /** Apps que têm volume ajustado em algum perfil (só esses o app mexe). */
    fun managedApps(): Set<String> =
        prefs.all.keys.filter { it.startsWith("vol|") }.map { it.substringAfterLast('|') }.toSet()

    private fun key(profile: String, pkg: String) = "vol|$profile|$pkg"
}
