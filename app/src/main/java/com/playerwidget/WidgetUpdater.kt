package com.playerwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.widget.RemoteViews
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object WidgetUpdater {

    const val ACTION_VOL_DOWN = "com.playerwidget.VOL_DOWN"
    const val ACTION_PREV = "com.playerwidget.PREV"
    const val ACTION_PLAY_PAUSE = "com.playerwidget.PLAY_PAUSE"
    const val ACTION_NEXT = "com.playerwidget.NEXT"
    const val ACTION_VOL_UP = "com.playerwidget.VOL_UP"

    /** Limite de pixels da imagem do widget (evita estourar a memória de RemoteViews). */
    private const val MAX_PIXELS = 400_000f

    fun updateAll(ctx: Context) {
        UiBus.notifyChanged()
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = mgr.getAppWidgetIds(ComponentName(ctx, PlayerWidgetProvider::class.java))
        if (ids.isNotEmpty()) update(ctx, mgr, ids)
    }

    fun update(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val st = StyleStore.load(ctx)
        val np = MediaHub.displayState(ctx)
        val status = if (MediaHub.hasNotificationAccess(ctx)) WidgetStatus.OK else WidgetStatus.NO_ACCESS
        val d = ctx.resources.displayMetrics.density
        val ox = (st.offsetX * d).roundToInt()
        val oy = (st.offsetY * d).roundToInt()
        val pad = intArrayOf(max(ox, 0), max(oy, 0), max(-ox, 0), max(-oy, 0))
        for (id in ids) {
            val (fullW, fullH) = sizePx(ctx, mgr, id)
            // Ajuste de posição: o conteúdo encolhe e anda dentro da área do widget
            val cw = (fullW - abs(ox)).coerceAtLeast(50)
            val ch = (fullH - abs(oy)).coerceAtLeast(30)
            val k = min(1f, sqrt(MAX_PIXELS / (cw.toFloat() * ch)))
            val w = (cw * k).roundToInt().coerceAtLeast(50)
            val h = (ch * k).roundToInt().coerceAtLeast(30)
            try {
                mgr.updateAppWidget(id, build(ctx, w, h, st, np, status, pad))
            } catch (_: Exception) {
                // Imagem grande demais para este aparelho: tenta com metade da resolução
                try {
                    mgr.updateAppWidget(id, build(ctx, w / 2, h / 2, st, np, status, pad))
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun build(
        ctx: Context, w: Int, h: Int,
        st: WidgetStyle, np: NowPlaying, status: WidgetStatus, pad: IntArray
    ): RemoteViews {
        val rv = RemoteViews(ctx.packageName, R.layout.widget_player)
        rv.setViewPadding(R.id.widget_root, pad[0], pad[1], pad[2], pad[3])
        rv.setImageViewBitmap(R.id.widget_canvas, WidgetRenderer.render(w, h, st, np, status))
        rv.setOnClickPendingIntent(R.id.btn_vol_down, broadcast(ctx, ACTION_VOL_DOWN, 1))
        rv.setOnClickPendingIntent(R.id.btn_prev, broadcast(ctx, ACTION_PREV, 2))
        rv.setOnClickPendingIntent(R.id.btn_play, broadcast(ctx, ACTION_PLAY_PAUSE, 3))
        rv.setOnClickPendingIntent(R.id.btn_next, broadcast(ctx, ACTION_NEXT, 4))
        rv.setOnClickPendingIntent(R.id.btn_vol_up, broadcast(ctx, ACTION_VOL_UP, 5))
        rv.setOnClickPendingIntent(R.id.btn_settings, settingsIntent(ctx))
        rv.setOnClickPendingIntent(R.id.area_info, infoIntent(ctx, status))
        return rv
    }

    /** Tamanho real do widget em pixels, conforme o redimensionamento feito pelo usuário. */
    private fun sizePx(ctx: Context, mgr: AppWidgetManager, id: Int): Pair<Int, Int> {
        val o = mgr.getAppWidgetOptions(id)
        val landscape = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        var wDp = if (landscape) o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        else o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        var hDp = if (landscape) o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        else o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        if (wDp <= 0) wDp = 300
        if (hDp <= 0) hDp = 130

        val d = ctx.resources.displayMetrics.density
        return Pair((wDp * d).roundToInt().coerceAtLeast(50), (hDp * d).roundToInt().coerceAtLeast(30))
    }

    private fun broadcast(ctx: Context, action: String, code: Int): PendingIntent {
        val i = Intent(ctx, PlayerWidgetProvider::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun settingsIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            ctx, 100, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Tocar no nome da música abre o player que está tocando. */
    private fun infoIntent(ctx: Context, status: WidgetStatus): PendingIntent {
        if (status == WidgetStatus.OK) {
            try {
                MediaHub.controller?.sessionActivity?.let { return it }
            } catch (_: Exception) {
            }
            val pkg = MediaHub.nowPlaying.packageName
            val launch = pkg?.let { ctx.packageManager.getLaunchIntentForPackage(it) }
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return PendingIntent.getActivity(
                    ctx, 101, launch,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
        }
        return settingsIntent(ctx)
    }
}
