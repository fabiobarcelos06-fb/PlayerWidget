package com.playerwidget

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer

/**
 * Banho de grave aplicado na saída geral de áudio (sessão 0 = todos os apps).
 * Usa o efeito BassBoost do aparelho; se ele não existir, reforça as bandas
 * graves do equalizador do sistema.
 *
 * Observação: na central, o som que vem do celular pelo Bluetooth só recebe o
 * efeito se passar pelo áudio do Android (e não direto pelo chip de som).
 */
object AudioFx {

    private const val PRIORITY = 1000
    private var bass: BassBoost? = null
    private var eq: Equalizer? = null
    private var current = -1

    @Volatile var status: String = "Banho de grave: desligado"

    fun apply(ctx: Context) = setBass(StyleStore.load(ctx).bassBoost)

    @Synchronized
    fun setBass(level: Int) {
        val lv = level.coerceIn(0, 100)
        if (lv == current && (lv == 0 || bass != null || eq != null)) return
        current = lv
        if (lv == 0) {
            release()
            status = "Banho de grave: desligado"
            return
        }

        // 1) Efeito de grave do aparelho
        try {
            val b = bass ?: BassBoost(PRIORITY, 0).also { bass = it }
            if (b.strengthSupported) {
                b.setStrength((lv * 10).toShort())   // 0..1000
                b.enabled = true
                releaseEq()
                status = "Banho de grave: $lv% (efeito de grave do aparelho)"
                return
            }
        } catch (_: Throwable) {
            releaseBass()
        }

        // 2) Reserva: reforço das bandas graves do equalizador
        try {
            val e = eq ?: Equalizer(PRIORITY, 0).also { eq = it }
            val max = e.bandLevelRange[1].toInt()   // em milibéis
            for (band in 0 until e.numberOfBands) {
                val hz = e.getCenterFreq(band.toShort()) / 1000
                val weight = when {
                    hz <= 120 -> 1.0f
                    hz <= 250 -> 0.6f
                    hz <= 500 -> 0.25f
                    else -> 0f
                }
                e.setBandLevel(band.toShort(), (max * weight * lv / 100f).toInt().toShort())
            }
            e.enabled = true
            status = "Banho de grave: $lv% (equalizador do sistema)"
        } catch (_: Throwable) {
            releaseEq()
            status = "Banho de grave: não suportado neste aparelho"
        }
    }

    private fun release() {
        releaseBass()
        releaseEq()
    }

    private fun releaseBass() {
        try { bass?.release() } catch (_: Throwable) {}
        bass = null
    }

    private fun releaseEq() {
        try { eq?.release() } catch (_: Throwable) {}
        eq = null
    }
}
