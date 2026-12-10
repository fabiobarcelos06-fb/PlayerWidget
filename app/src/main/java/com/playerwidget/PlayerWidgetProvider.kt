package com.playerwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService

class PlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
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
        when (intent.action) {
            WidgetUpdater.ACTION_VOL_DOWN -> MediaActions.volume(context, up = false)
            WidgetUpdater.ACTION_PREV -> MediaActions.previous(context)
            WidgetUpdater.ACTION_PLAY_PAUSE -> MediaActions.playPause(context)
            WidgetUpdater.ACTION_NEXT -> MediaActions.next(context)
            WidgetUpdater.ACTION_VOL_UP -> MediaActions.volume(context, up = true)
            else -> super.onReceive(context, intent)
        }
    }
}
