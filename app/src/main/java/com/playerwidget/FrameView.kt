package com.playerwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.view.View
import kotlin.math.min
import kotlin.math.sqrt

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

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
        strokeJoin = Paint.Join.ROUND
    }

    init {
        isClickable = false
        isFocusable = false
    }

    /** Pontos do contorno da abertura (parte onde aparece a imagem de fundo), sentido horário. */
    private fun openingPoints(w: Float, h: Float): List<PointF> {
        val cx = w / 2f
        val l = side
        val t = side
        val r = w - side
        val b = h - side
        return listOf(
            PointF(l, t),
            PointF(cx - topTabTop / 2f, t),
            PointF(cx - topTabBottom / 2f, t + topTabHeight),
            PointF(cx + topTabBottom / 2f, t + topTabHeight),
            PointF(cx + topTabTop / 2f, t),
            PointF(r, t),
            PointF(r, b),
            PointF(cx + bottomTabBottom / 2f, b),
            PointF(cx + bottomTabTop / 2f, b - bottomTabHeight),
            PointF(cx - bottomTabTop / 2f, b - bottomTabHeight),
            PointF(cx - bottomTabBottom / 2f, b),
            PointF(l, b)
        )
    }

    /** Polígono com todos os cantos arredondados (curva em cada vértice). */
    private fun roundedPath(pts: List<PointF>, radius: Float): Path {
        val path = Path()
        val n = pts.size
        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val cur = pts[i]
            val next = pts[(i + 1) % n]
            val a = towards(cur, prev, radius)
            val b = towards(cur, next, radius)
            if (i == 0) path.moveTo(a.x, a.y) else path.lineTo(a.x, a.y)
            path.quadTo(cur.x, cur.y, b.x, b.y)
        }
        path.close()
        return path
    }

    /** Ponto a "dist" de "from" na direção de "to" (no máximo metade do segmento). */
    private fun towards(from: PointF, to: PointF, dist: Float): PointF {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val len = sqrt(dx * dx + dy * dy)
        if (len == 0f) return PointF(from.x, from.y)
        val d = min(dist, len / 2f)
        return PointF(from.x + dx / len * d, from.y + dy / len * d)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val opening = roundedPath(openingPoints(w, h), cornerRadius)

        // Moldura = tela inteira menos a abertura (par-ímpar: a abertura fica vazada)
        val frame = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(RectF(0f, 0f, w, h), Path.Direction.CW)
            addPath(opening)
        }
        fill.color = frameColor
        c.drawPath(frame, fill)

        stroke.color = lineColor
        c.drawPath(opening, stroke)
    }
}
