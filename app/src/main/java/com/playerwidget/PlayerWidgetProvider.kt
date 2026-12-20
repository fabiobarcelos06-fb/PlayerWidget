package com.playerwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService

class PlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        CarBluetooth.start(context)
        WidgetUpdater.update(context, appWidgetManager, appWidgetIds)
    }

    /** Chamado quando o usuário redimensiona o widget: redesenha no tamanho novo. */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        WidgetUpdater.update(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onEnabled(context: Context) {
        if (MediaHub.hasNotificationAccess(context)) {
            try {
                NotificationListenerService.requestRebind(
                    ComponentName(context, MediaListenerService::class.java)
                )
            } catch (_: Exception) {
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        CarBluetooth.start(context)
        when (intent.action) {
            WidgetUpdater.ACTION_VOL_DOWN -> MediaActions.volume(context, up = false)
            WidgetUpdater.ACTION_VOL_UP -> MediaActions.volume(context, up = true)
            WidgetUpdater.ACTION_PREV -> { MediaActions.previous(context); refreshSoon(context) }
            WidgetUpdater.ACTION_PLAY_PAUSE -> { MediaActions.playPause(context); refreshSoon(context) }
            WidgetUpdater.ACTION_NEXT -> { MediaActions.next(context); refreshSoon(context) }
            else -> super.onReceive(context, intent)
        }
    }

    /** Redesenha logo após o toque, para o ícone de play/pausa acompanhar mesmo sem sessão de mídia. */
    private fun refreshSoon(context: Context) {
        val app = context.applicationContext
        val pending = goAsync()
        val h = Handler(Looper.getMainLooper())
        h.postDelayed({ WidgetUpdater.updateAll(app) }, 400)
        h.postDelayed({
            WidgetUpdater.updateAll(app)
            pending.finish()
        }, 1200)
    }
}
