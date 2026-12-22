package com.playerwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * Moldura do launcher: borda escura em volta da tela, com uma aba em trapézio
 * no topo (relógio) e outra na base (controles), e uma linha contornando a abertura.
 * Só desenha; não recebe toques.
 */
class FrameView(context: Context) : View(context) {

    var frameColor = 0xFF000000.toInt()
    var lineColor = 0xFF6B7177.toInt()

    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = v * d

    // Medidas (dp), pensadas para telas de 1024x600
    val side = dp(14f)
    val topTabTop = dp(300f)      // largura da aba de cima, junto da borda
    val topTabBottom = dp(210f)   // largura da aba de cima, na ponta
    val topTabHeight = dp(72f)
    val bottomTabBottom = dp(470f) // largura da aba de baixo, junto da borda
    val bottomTabTop = dp(380f)    // largura da aba de baixo, na ponta
    val bottomTabHeight = dp(72f)

    /** Arredondamento de todos os cantos da moldura. */
    val cornerRadius = dp(24f)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        pathEffect = CornerPathEffect(dp(24f))
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
        pathEffect = CornerPathEffect(dp(24f))
    }

    init {
        isClickable = false
        isFocusable = false
    }

    /** Contorno da abertura (parte onde aparece a imagem de fundo). */
    private fun openingPath(w: Float, h: Float): Path {
        val cx = w / 2f
        val l = side
        val t = side
        val r = w - side
        val b = h - side
        val p = Path()
        // Sentido horário, começando no canto superior esquerdo
        p.moveTo(l, t)
        p.lineTo(cx - topTabTop / 2f, t)
        p.lineTo(cx - topTabBottom / 2f, t + topTabHeight)
        p.lineTo(cx + topTabBottom / 2f, t + topTabHeight)
        p.lineTo(cx + topTabTop / 2f, t)
        p.lineTo(r, t)
        p.lineTo(r, b)
        p.lineTo(cx + bottomTabBottom / 2f, b)
        p.lineTo(cx + bottomTabTop / 2f, b - bottomTabHeight)
        p.lineTo(cx - bottomTabTop / 2f, b - bottomTabHeight)
        p.lineTo(cx - bottomTabBottom / 2f, b)
        p.lineTo(l, b)
        p.close()
        return p
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val opening = openingPath(w, h)

        // Moldura = tela inteira menos a abertura
        val frame = Path().apply { addRect(RectF(0f, 0f, w, h), Path.Direction.CW) }
        frame.op(opening, Path.Op.DIFFERENCE)
        fill.color = frameColor
        c.drawPath(frame, fill)

        stroke.color = lineColor
        c.drawPath(opening, stroke)
    }
}
