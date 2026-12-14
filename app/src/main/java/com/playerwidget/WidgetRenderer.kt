package com.playerwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class WidgetStatus { OK, NO_ACCESS }

/**
 * Desenha o widget inteiro numa imagem do tamanho exato que ele ocupa na tela.
 * Todas as medidas são proporcionais à largura/altura, então o widget mantém
 * a proporção em qualquer tamanho.
 *
 * Layout:
 *   ┌──────────────────────────────────────┐
 *   │ [capa]  Nome da faixa             ⚙  │  ← painel (55% da altura)
 *   │         Artista                      │
 *   ├──────────────────────────────────────┤
 *   │  Vol-   Voltar   ▶/❚❚   Avançar  Vol+ │  ← controles (45%)
 *   └──────────────────────────────────────┘
 */
object WidgetRenderer {

    /** Precisa bater com os pesos 55/45 em res/layout/widget_player.xml */
    const val PANEL_FRACTION = 0.55f

    /** Precisa bater com os pesos 6/1 em res/layout/widget_player.xml */
    const val GEAR_FRACTION = 1f / 7f

    fun render(
        width: Int,
        height: Int,
        st: WidgetStyle,
        np: NowPlaying,
        status: WidgetStatus
    ): Bitmap {
        val bw = width.coerceAtLeast(1)
        val bh = height.coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val w = bw.toFloat()
        val h = bh.toFloat()

        val minSide = min(w, h)
        val pad = minSide * 0.06f
        val corner = minSide * st.cornerRadius / 100f

        // Fundo
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = tint(st.bgColor, st.bgTransparency)
        c.drawRoundRect(RectF(0f, 0f, w, h), corner, corner, p)

        // Painel de informações
        val panelBottom = h * PANEL_FRACTION
        val panel = RectF(pad, pad, w - pad, panelBottom - pad * 0.3f)
        if (panel.height() > 2f && panel.width() > 2f) {
            val pc = corner * 0.7f
            p.color = tint(st.buttonColor, st.buttonTransparency, 0.55f)
            c.drawRoundRect(panel, pc, pc, p)
            drawInfo(c, panel, w, st, np, status)
        }

        // Controles
        drawControls(c, w, h, panelBottom, pad, st, np.isPlaying)
        return bmp
    }

    // ---------------------------------------------------------------- painel

    private fun drawInfo(
        c: Canvas,
        panel: RectF,
        w: Float,
        st: WidgetStyle,
        np: NowPlaying,
        status: WidgetStatus
    ) {
        val inner = panel.height() * 0.12f
        val top = panel.top + inner
        val bottom = panel.bottom - inner
        val contentH = bottom - top
        if (contentH <= 2f) return

        // Engrenagem (fica na coluna da direita, que é a área de toque das configurações)
        val gearLeft = w * (1f - GEAR_FRACTION)
        val gearR = min(panel.right - gearLeft, panel.height()) * 0.26f
        if (gearR > 1f) {
            val gp = Paint(Paint.ANTI_ALIAS_FLAG)
            gp.color = tint(st.iconColor, st.iconTransparency, 0.85f)
            drawGear(c, (gearLeft + panel.right) / 2f, panel.centerY(), gearR, gp)
        }

        var textLeft = panel.left + inner
        val textRight = gearLeft - inner * 0.5f

        // Capa
        if (st.showArt) {
            val s = min(contentH, (textRight - textLeft) * 0.4f)
            if (s > 4f) {
                val r = RectF(
                    textLeft, top + (contentH - s) / 2f,
                    textLeft + s, top + (contentH + s) / 2f
                )
                drawArt(c, r, np.art, st)
                textLeft = r.right + inner
            }
        }

        val avail = textRight - textLeft
        if (avail < 10f) return

        // Textos
        val (line1, line2) = when {
            status == WidgetStatus.NO_ACCESS && !np.hasMedia ->
                "Toque na engrenagem" to "e libere o acesso às notificações"
            !np.hasMedia && np.isPlaying -> "Tocando" to "Este player não informa o nome da faixa"
            !np.hasMedia -> "Nada tocando" to "Abra um player de música"
            else -> (np.title ?: "Sem título") to (np.artist ?: "Artista desconhecido")
        }
        val line3 = if (st.showAlbum && np.hasMedia) np.album else null

        val titleSize = min(
            contentH * (if (line3 != null) 0.30f else 0.36f),
            avail * 0.16f
        )
        data class Line(val text: String, val size: Float, val alpha: Float, val bold: Boolean)

        val lines = mutableListOf(
            Line(line1, titleSize, 1f, true),
            Line(line2, titleSize * 0.8f, 0.75f, false)
        )
        if (line3 != null) lines.add(Line(line3, titleSize * 0.68f, 0.55f, false))

        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        val total = lines.fold(0f) { acc, l -> acc + l.size * 1.25f }
        var y = top + (contentH - total) / 2f
        for (l in lines) {
            tp.textSize = l.size
            tp.typeface = if (l.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            tp.color = tint(st.textColor, 0, l.alpha)
            val lh = l.size * 1.25f
            val fm = tp.fontMetrics
            val baseline = y + (lh - (fm.descent - fm.ascent)) / 2f - fm.ascent
            val shown = TextUtils.ellipsize(l.text, tp, avail, TextUtils.TruncateAt.END).toString()
            c.drawText(shown, textLeft, baseline, tp)
            y += lh
        }
    }

    private fun drawArt(c: Canvas, r: RectF, art: Bitmap?, st: WidgetStyle) {
        val radius = r.width() * 0.14f
        val clip = Path().apply { addRoundRect(r, radius, radius, Path.Direction.CW) }
        c.save()
        c.clipPath(clip)
        if (art != null && !art.isRecycled) {
            // recorte quadrado central (center-crop)
            val side = min(art.width, art.height)
            val src = Rect(
                (art.width - side) / 2, (art.height - side) / 2,
                (art.width + side) / 2, (art.height + side) / 2
            )
            c.drawBitmap(art, src, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            c.drawColor(tint(st.buttonColor, st.buttonTransparency))
            val np = Paint(Paint.ANTI_ALIAS_FLAG)
            np.color = tint(st.iconColor, st.iconTransparency, 0.7f)
            drawNote(c, r.centerX(), r.centerY(), r.width() * 0.3f, np)
        }
        c.restore()
    }

    // ------------------------------------------------------------- controles

    private fun drawControls(
        c: Canvas,
        w: Float,
        h: Float,
        rowTop: Float,
        pad: Float,
        st: WidgetStyle,
        playing: Boolean
    ) {
        val rowBottom = h - pad * 0.6f
        val rowH = rowBottom - rowTop
        if (rowH <= 2f) return
        val cy = (rowTop + rowBottom) / 2f
        val cellW = w / 5f
        val maxR = min(cellW, rowH) / 2f * 0.96f
        val scale = st.buttonScale / 100f
        val r = min(maxR * 0.82f * scale, maxR)
        val playR = min(r * 1.15f, maxR)

        val circle = Paint(Paint.ANTI_ALIAS_FLAG)
        circle.color = tint(st.buttonColor, st.buttonTransparency)
        val accent = Paint(Paint.ANTI_ALIAS_FLAG)
        accent.color = tint(st.accentColor, st.buttonTransparency)
        val icon = Paint(Paint.ANTI_ALIAS_FLAG)
        icon.color = tint(st.iconColor, st.iconTransparency)

        // Ordem: Vol- | Voltar | Play/Pausa | Avançar | Vol+
        for (i in 0 until 5) {
            val cx = cellW * (i + 0.5f)
            val rr = if (i == 2) playR else r
            c.drawCircle(cx, cy, rr, if (i == 2) accent else circle)
            val s = rr * 0.45f
            when (i) {
                0 -> drawVolume(c, cx, cy, s, icon, plus = false)
                1 -> drawPrev(c, cx, cy, s, icon)
                2 -> if (playing) drawPause(c, cx, cy, s, icon) else drawPlay(c, cx, cy, s, icon)
                3 -> drawNext(c, cx, cy, s, icon)
                4 -> drawVolume(c, cx, cy, s, icon, plus = true)
            }
        }
    }

    // ---------------------------------------------------------------- ícones

    private fun drawPrev(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        c.drawRoundRect(RectF(cx - s, cy - 0.75f * s, cx - 0.72f * s, cy + 0.75f * s), s * 0.08f, s * 0.08f, p)
        tri(c, p, cx + 0.85f * s, cy - 0.75f * s, cx + 0.85f * s, cy + 0.75f * s, cx - 0.55f * s, cy)
    }

    private fun drawNext(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        c.drawRoundRect(RectF(cx + 0.72f * s, cy - 0.75f * s, cx + s, cy + 0.75f * s), s * 0.08f, s * 0.08f, p)
        tri(c, p, cx - 0.85f * s, cy - 0.75f * s, cx - 0.85f * s, cy + 0.75f * s, cx + 0.55f * s, cy)
    }

    private fun drawPlay(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        tri(c, p, cx - 0.5f * s, cy - 0.8f * s, cx - 0.5f * s, cy + 0.8f * s, cx + 0.85f * s, cy)
    }

    private fun drawPause(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        val rr = s * 0.1f
        c.drawRoundRect(RectF(cx - 0.65f * s, cy - 0.75f * s, cx - 0.2f * s, cy + 0.75f * s), rr, rr, p)
        c.drawRoundRect(RectF(cx + 0.2f * s, cy - 0.75f * s, cx + 0.65f * s, cy + 0.75f * s), rr, rr, p)
    }

    private fun drawVolume(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, plus: Boolean) {
        val ox = cx - 0.3f * s
        val speaker = Path().apply {
            moveTo(ox - 0.75f * s, cy - 0.28f * s)
            lineTo(ox - 0.35f * s, cy - 0.28f * s)
            lineTo(ox + 0.15f * s, cy - 0.72f * s)
            lineTo(ox + 0.15f * s, cy + 0.72f * s)
            lineTo(ox - 0.35f * s, cy + 0.28f * s)
            lineTo(ox - 0.75f * s, cy + 0.28f * s)
            close()
        }
        c.drawPath(speaker, p)

        val sp = Paint(p)
        sp.style = Paint.Style.STROKE
        sp.strokeWidth = s * 0.18f
        sp.strokeCap = Paint.Cap.ROUND
        val sx = cx + 0.62f * s
        val half = 0.32f * s
        c.drawLine(sx - half, cy, sx + half, cy, sp)
        if (plus) c.drawLine(sx, cy - half, sx, cy + half, sp)
    }

    private fun drawGear(c: Canvas, cx: Float, cy: Float, r: Float, p: Paint) {
        val teeth = 8
        val rIn = r * 0.74f
        val step = 2.0 * PI / teeth
        val toothHalf = step * 0.20
        val baseHalf = step * 0.28
        val path = Path()
        fun pt(radius: Float, a: Double, first: Boolean = false) {
            val x = cx + radius * cos(a).toFloat()
            val y = cy + radius * sin(a).toFloat()
            if (first) path.moveTo(x, y) else path.lineTo(x, y)
        }
        for (i in 0 until teeth) {
            val a = i * step
            pt(rIn, a - baseHalf, first = i == 0)
            pt(r, a - toothHalf)
            pt(r, a + toothHalf)
            pt(rIn, a + baseHalf)
            pt(rIn, a + step / 2)
        }
        path.close()
        path.addCircle(cx, cy, r * 0.32f, Path.Direction.CW)
        path.fillType = Path.FillType.EVEN_ODD
        c.drawPath(path, p)
    }

    private fun drawNote(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint) {
        c.drawOval(RectF(cx - 0.75f * s, cy + 0.35f * s, cx + 0.05f * s, cy + 0.95f * s), p)
        c.drawRect(RectF(cx - 0.1f * s, cy - 0.95f * s, cx + 0.05f * s, cy + 0.65f * s), p)
        val flag = Path().apply {
            moveTo(cx + 0.05f * s, cy - 0.95f * s)
            lineTo(cx + 0.7f * s, cy - 0.55f * s)
            lineTo(cx + 0.7f * s, cy - 0.25f * s)
            lineTo(cx + 0.05f * s, cy - 0.6f * s)
            close()
        }
        c.drawPath(flag, p)
    }

    private fun tri(
        c: Canvas, p: Paint,
        x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float
    ) {
        val path = Path()
        path.moveTo(x1, y1)
        path.lineTo(x2, y2)
        path.lineTo(x3, y3)
        path.close()
        c.drawPath(path, p)
    }

    /** Aplica transparência (0 = opaco, 100 = invisível) e um fator extra de opacidade. */
    fun tint(color: Int, transparency: Int, factor: Float = 1f): Int {
        val a = ((100 - transparency.coerceIn(0, 100)) / 100f * 255f * factor)
            .roundToInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }
}
