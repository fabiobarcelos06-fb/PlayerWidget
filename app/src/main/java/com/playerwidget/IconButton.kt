package com.playerwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/** Botão redondo desenhado com os mesmos ícones do player. */
class IconButton(context: Context, var kind: Kind) : View(context) {

    enum class Kind { VOL_DOWN, PREV, PLAY_PAUSE, NEXT, VOL_UP, GEAR, POWER, PLUS }

    /** Só para PLAY_PAUSE: mostra pausa quando está tocando. */
    var playing = false
        set(v) { field = v; invalidate() }

    /** true = círculo de fundo na cor de destaque (botão play). */
    var accent = false

    /** false = só o ícone, sem círculo (botões pequenos dos cantos). */
    var filled = true

    /** Cor fixa para o ícone (launcher). null = cor dos ícones das configurações. */
    var colorOverride: Int? = null

    /** Desenha um anel em volta do ícone (botão play do launcher). */
    var ring = false

    /** Fator de tamanho do ícone (1 = padrão). */
    var iconScale = 1f

    /** Cor fixa do círculo de fundo (launcher). null = cores das configurações do widget. */
    var fillOverride: Int? = null

    private var pressedNow = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isClickable = true
    }

    override fun onDraw(c: Canvas) {
        val st = StyleStore.load(context)
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f * 0.94f

        if (filled) {
            p.style = Paint.Style.FILL
            p.color = fillOverride
                ?: WidgetRenderer.tint(if (accent) st.accentColor else st.buttonColor, st.buttonTransparency)
            c.drawCircle(cx, cy, r, p)
        }
        if (pressedNow) {
            p.style = Paint.Style.FILL
            p.color = 0x40FFFFFF
            c.drawCircle(cx, cy, r, p)
        }

        p.style = Paint.Style.FILL
        p.color = colorOverride ?: WidgetRenderer.tint(st.iconColor, st.iconTransparency)
        if (ring) {
            val rp = Paint(p).apply {
                style = Paint.Style.STROKE
                strokeWidth = r * 0.09f
            }
            c.drawCircle(cx, cy, r * 0.9f, rp)
        }
        val s = r * (if (filled) 0.45f else if (ring) 0.42f else 0.62f) * iconScale
        when (kind) {
            Kind.VOL_DOWN -> WidgetRenderer.drawVolume(c, cx, cy, s, p, plus = false)
            Kind.VOL_UP -> WidgetRenderer.drawVolume(c, cx, cy, s, p, plus = true)
            Kind.PREV -> WidgetRenderer.drawPrev(c, cx, cy, s, p)
            Kind.NEXT -> WidgetRenderer.drawNext(c, cx, cy, s, p)
            Kind.PLAY_PAUSE ->
                if (playing) WidgetRenderer.drawPause(c, cx, cy, s, p) else WidgetRenderer.drawPlay(c, cx, cy, s, p)
            Kind.GEAR -> WidgetRenderer.drawGear(c, cx, cy, s * 1.1f, p)
            Kind.POWER -> drawPower(c, cx, cy, s)
            Kind.PLUS -> drawPlus(c, cx, cy, s)
        }
    }

    private fun drawPower(c: Canvas, cx: Float, cy: Float, s: Float) {
        val sp = Paint(p).apply {
            style = Paint.Style.STROKE
            strokeWidth = s * 0.2f
            strokeCap = Paint.Cap.ROUND
        }
        val rr = s * 0.8f
        c.drawArc(RectF(cx - rr, cy - rr, cx + rr, cy + rr), -60f, 300f, false, sp)
        c.drawLine(cx, cy - s * 1.0f, cx, cy - s * 0.15f, sp)
    }

    private fun drawPlus(c: Canvas, cx: Float, cy: Float, s: Float) {
        val sp = Paint(p).apply {
            style = Paint.Style.STROKE
            strokeWidth = s * 0.18f
            strokeCap = Paint.Cap.ROUND
        }
        c.drawLine(cx - s * 0.6f, cy, cx + s * 0.6f, cy, sp)
        c.drawLine(cx, cy - s * 0.6f, cx, cy + s * 0.6f, sp)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressedNow = true; invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { pressedNow = false; invalidate() }
        }
        return super.onTouchEvent(e)
    }
}
