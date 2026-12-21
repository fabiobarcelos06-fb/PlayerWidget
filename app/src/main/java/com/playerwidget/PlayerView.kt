package com.playerwidget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * O player do widget como uma tela de verdade, para o launcher.
 * Usa o mesmo desenho (WidgetRenderer) e os mesmos comandos (MediaActions).
 */
class PlayerView(context: Context) : View(context) {

    private var bmp: Bitmap? = null
    private var pressedZone = NONE
    private val pressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x40FFFFFF }
    private val listener = Runnable { refresh() }

    init {
        isClickable = true
        contentDescription = context.getString(R.string.cd_info)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        UiBus.add(listener)
        refresh()
    }

    override fun onDetachedFromWindow() {
        UiBus.remove(listener)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        refresh()
    }

    fun refresh() {
        if (width <= 0 || height <= 0) return
        val st = StyleStore.load(context)
        val status = if (MediaHub.hasNotificationAccess(context) || MediaHub.showingCarBluetooth(context))
            WidgetStatus.OK else WidgetStatus.NO_ACCESS
        bmp = WidgetRenderer.render(width, height, st, MediaHub.displayState(context), status)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        bmp?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        if (pressedZone >= BTN_0) {
            val panelBottom = height * WidgetRenderer.PANEL_FRACTION
            val cellW = width / 5f
            val i = pressedZone - BTN_0
            val r = min(cellW, height - panelBottom) / 2f * 0.9f
            canvas.drawCircle(cellW * (i + 0.5f), (panelBottom + height) / 2f, r, pressPaint)
        } else if (pressedZone == GEAR || pressedZone == INFO) {
            val panelBottom = height * WidgetRenderer.PANEL_FRACTION
            val left = if (pressedZone == GEAR) width * (1f - WidgetRenderer.GEAR_FRACTION) else 0f
            val right = if (pressedZone == GEAR) width.toFloat() else width * (1f - WidgetRenderer.GEAR_FRACTION)
            canvas.drawRoundRect(left, 0f, right, panelBottom, 24f, 24f, pressPaint)
        }
    }

    private fun zoneAt(x: Float, y: Float): Int {
        if (x < 0 || y < 0 || x > width || y > height) return NONE
        val panelBottom = height * WidgetRenderer.PANEL_FRACTION
        if (y < panelBottom) {
            return if (x >= width * (1f - WidgetRenderer.GEAR_FRACTION)) GEAR else INFO
        }
        val i = (x / (width / 5f)).toInt().coerceIn(0, 4)
        return BTN_0 + i
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedZone = zoneAt(e.x, e.y)
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val z = zoneAt(e.x, e.y)
                val was = pressedZone
                pressedZone = NONE
                invalidate()
                if (z == was && z != NONE) {
                    performClick()
                    act(z)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedZone = NONE
                invalidate()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun act(zone: Int) {
        val ctx = context
        when (zone) {
            GEAR -> ctx.startActivity(
                Intent(ctx, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            INFO -> openPlayer()
            BTN_0 -> MediaActions.volume(ctx, up = false)
            BTN_0 + 1 -> MediaActions.previous(ctx)
            BTN_0 + 2 -> MediaActions.playPause(ctx)
            BTN_0 + 3 -> MediaActions.next(ctx)
            BTN_0 + 4 -> MediaActions.volume(ctx, up = true)
        }
        // Atualiza o ícone de play/pausa logo depois do toque
        postDelayed({ refresh() }, 400)
        postDelayed({ refresh() }, 1200)
    }

    /** Toque no nome da música: abre o app que está tocando. */
    private fun openPlayer() {
        val ctx = context
        try {
            if (MediaHub.showingCarBluetooth(ctx)) {
                ctx.packageManager.getLaunchIntentForPackage("com.autochips.bluetooth")?.let {
                    ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return
                }
            }
            MediaHub.controller?.sessionActivity?.let {
                it.send()
                return
            }
            MediaHub.nowPlaying.packageName
                ?.let { ctx.packageManager.getLaunchIntentForPackage(it) }
                ?.let {
                    ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return
                }
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val NONE = -1
        private const val INFO = 0
        private const val GEAR = 1
        private const val BTN_0 = 10
    }
}
