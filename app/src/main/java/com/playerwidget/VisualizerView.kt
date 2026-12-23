package com.playerwidget

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.media.audiofx.Visualizer
import android.view.View
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * Visualizador de 16 bandas da saída geral de áudio (sessão 0 = todos os apps).
 * Precisa da permissão de microfone (exigência do Android para o Visualizer),
 * mas não grava nada: só lê a intensidade de cada faixa de frequência.
 */
class VisualizerView(context: Context) : View(context) {

    var barColor = 0xFFFFA000.toInt()
        set(v) { field = v; invalidate() }

    private val bands = 16
    private val levels = FloatArray(bands)
    private val peaks = FloatArray(bands)
    private var viz: Visualizer? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)


    // Limites das 16 bandas, em Hz: de 40 Hz a 16 kHz, espaçados de forma logarítmica
    private val edges = FloatArray(bands + 1) { i -> 40f * (16000f / 40f).pow(i / bands.toFloat()) }

    private val decay = object : Runnable {
        override fun run() {
            var any = false
            for (i in 0 until bands) {
                levels[i] *= 0.82f
                peaks[i] = max(levels[i], peaks[i] - 0.015f)
                if (levels[i] > 0.01f || peaks[i] > 0.01f) any = true
            }
            invalidate()
            if (any) postDelayed(this, 40)
        }
    }

    fun start() {
        if (viz != null) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status = "Visualizador: falta a permissão de microfone"
            return
        }
        try {
            val v = Visualizer(0)
            val range = Visualizer.getCaptureSizeRange()
            v.captureSize = range[1].coerceAtMost(1024)
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(vz: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}
                override fun onFftDataCapture(vz: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft != null) process(fft, samplingRate)
                }
            }, Visualizer.getMaxCaptureRate(), false, true)
            v.enabled = true
            viz = v
            status = "Visualizador: ativo"
        } catch (e: Throwable) {
            viz = null
            status = "Visualizador: não suportado neste aparelho (${e.javaClass.simpleName})"
        }
    }

    fun stop() {
        try {
            viz?.enabled = false
            viz?.release()
        } catch (_: Throwable) {
        }
        viz = null
    }

    companion object {
        /** Situação do visualizador (mostrada nas configurações). */
        @Volatile var status: String = "Visualizador: desligado"
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    /** FFT do Visualizer: [r0, rN/2, r1, i1, r2, i2, ...]; samplingRate em mHz. */
    private fun process(fft: ByteArray, samplingRateMilliHz: Int) {
        val n = fft.size
        val sr = samplingRateMilliHz / 1000f
        val binHz = sr / n
        val bins = n / 2
        for (b in 0 until bands) {
            val from = (edges[b] / binHz).toInt().coerceIn(1, bins - 1)
            var to = (edges[b + 1] / binHz).toInt().coerceIn(1, bins - 1)
            if (to < from) to = from
            var sum = 0f
            var count = 0
            for (k in from..to) {
                val re = fft[2 * k].toFloat()
                val im = fft[2 * k + 1].toFloat()
                sum += hypot(re, im)
                count++
            }
            val mag = if (count > 0) sum / count else 0f
            val db = 20f * log10(mag + 1f)                  // ~0..45 dB
            val value = ((db - 6f) / 34f).coerceIn(0f, 1f)
            levels[b] = max(value, levels[b] * 0.82f)
            peaks[b] = max(levels[b], peaks[b] - 0.015f)
        }
        removeCallbacks(decay)
        postInvalidate()
        postDelayed(decay, 120)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val gap = w * 0.012f
        val bw = (w - gap * (bands - 1)) / bands
        val r = bw * 0.25f
        for (i in 0 until bands) {
            val x = i * (bw + gap)
            // trilho apagado
            paint.color = WidgetRenderer.tint(barColor, 0, 0.12f)
            c.drawRoundRect(x, 0f, x + bw, h, r, r, paint)
            // barra
            val bh = max(levels[i] * h, bw * 0.3f)
            paint.color = WidgetRenderer.tint(barColor, 0, 0.9f)
            c.drawRoundRect(x, h - bh, x + bw, h, r, r, paint)
            // pico
            val py = h - peaks[i] * h
            paint.color = barColor
            c.drawRoundRect(x, py - bw * 0.18f, x + bw, py, r, r, paint)
        }
    }
}
