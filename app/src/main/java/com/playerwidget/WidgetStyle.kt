package com.playerwidget

import android.content.Context
import android.graphics.Color

/** Aparência do widget. Transparências vão de 0 (opaco) a 100 (invisível). */
data class WidgetStyle(
    val bgColor: Int = 0xFF101418.toInt(),
    val bgTransparency: Int = 15,
    val buttonColor: Int = 0xFF26313B.toInt(),
    val buttonTransparency: Int = 0,
    val accentColor: Int = 0xFF3D7BFF.toInt(),
    val iconColor: Int = Color.WHITE,
    val iconTransparency: Int = 0,
    val textColor: Int = Color.WHITE,
    val buttonScale: Int = 100,      // 50..130 %
    val cornerRadius: Int = 18,      // 0..50 %
    val showArt: Boolean = true,
    val showAlbum: Boolean = false,
    val offsetX: Int = 0,            // dp: + direita / - esquerda
    val offsetY: Int = 0,            // dp: + baixo / - cima
    // Launcher
    val frameColor: Int = 0xFF000000.toInt(),
    val frameLineColor: Int = 0xFF6B7177.toInt(),
    val launcherButtonColor: Int = 0xFFFFA000.toInt(),
    val showSpeed: Boolean = true,
    val clockColor: Int = 0xFFFFA000.toInt(),
    val speedColor: Int = 0xFFFFA000.toInt(),
    val launcherTextColor: Int = 0xFFFFFFFF.toInt(),
    val visualizerColor: Int = 0xFFFFA000.toInt(),
    val showVisualizer: Boolean = true,
    val fullscreen: Boolean = true,
    val bassBoost: Int = 0           // 0..100 %
)

object StyleStore {
    private const val PREFS = "widget_style"

    fun load(ctx: Context): WidgetStyle {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = WidgetStyle()
        return WidgetStyle(
            bgColor = p.getInt("bgColor", d.bgColor),
            bgTransparency = p.getInt("bgTransparency", d.bgTransparency),
            buttonColor = p.getInt("buttonColor", d.buttonColor),
            buttonTransparency = p.getInt("buttonTransparency", d.buttonTransparency),
            accentColor = p.getInt("accentColor", d.accentColor),
            iconColor = p.getInt("iconColor", d.iconColor),
            iconTransparency = p.getInt("iconTransparency", d.iconTransparency),
            textColor = p.getInt("textColor", d.textColor),
            buttonScale = p.getInt("buttonScale", d.buttonScale),
            cornerRadius = p.getInt("cornerRadius", d.cornerRadius),
            showArt = p.getBoolean("showArt", d.showArt),
            showAlbum = p.getBoolean("showAlbum", d.showAlbum),
            offsetX = p.getInt("offsetX", d.offsetX),
            offsetY = p.getInt("offsetY", d.offsetY),
            frameColor = p.getInt("frameColor", d.frameColor),
            frameLineColor = p.getInt("frameLineColor", d.frameLineColor),
            launcherButtonColor = p.getInt("launcherButtonColor", d.launcherButtonColor),
            showSpeed = p.getBoolean("showSpeed", d.showSpeed),
            clockColor = p.getInt("clockColor", d.clockColor),
            speedColor = p.getInt("speedColor", d.speedColor),
            launcherTextColor = p.getInt("launcherTextColor", d.launcherTextColor),
            visualizerColor = p.getInt("visualizerColor", d.visualizerColor),
            showVisualizer = p.getBoolean("showVisualizer", d.showVisualizer),
            fullscreen = p.getBoolean("fullscreen", d.fullscreen),
            bassBoost = p.getInt("bassBoost", d.bassBoost)
        )
    }

    fun save(ctx: Context, s: WidgetStyle) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("bgColor", s.bgColor)
            .putInt("bgTransparency", s.bgTransparency)
            .putInt("buttonColor", s.buttonColor)
            .putInt("buttonTransparency", s.buttonTransparency)
            .putInt("accentColor", s.accentColor)
            .putInt("iconColor", s.iconColor)
            .putInt("iconTransparency", s.iconTransparency)
            .putInt("textColor", s.textColor)
            .putInt("buttonScale", s.buttonScale)
            .putInt("cornerRadius", s.cornerRadius)
            .putBoolean("showArt", s.showArt)
            .putBoolean("showAlbum", s.showAlbum)
            .putInt("offsetX", s.offsetX)
            .putInt("offsetY", s.offsetY)
            .putInt("frameColor", s.frameColor)
            .putInt("frameLineColor", s.frameLineColor)
            .putInt("launcherButtonColor", s.launcherButtonColor)
            .putBoolean("showSpeed", s.showSpeed)
            .putInt("clockColor", s.clockColor)
            .putInt("speedColor", s.speedColor)
            .putInt("launcherTextColor", s.launcherTextColor)
            .putInt("visualizerColor", s.visualizerColor)
            .putBoolean("showVisualizer", s.showVisualizer)
            .putBoolean("fullscreen", s.fullscreen)
            .putInt("bassBoost", s.bassBoost)
            .apply()
    }
}
