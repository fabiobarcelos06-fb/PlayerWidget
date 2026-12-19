package com.volumeporapp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Liga o serviço sozinho quando o celular reinicia ou o app é atualizado. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        VolumeService.start(context)
    }
}
