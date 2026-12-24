package com.playerwidget

import android.app.Activity
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Permissão de "administrador do dispositivo", usada SÓ para bloquear (apagar) a tela.
 * Com ela, o botão desligar apaga a tela por completo, inclusive a luz de fundo,
 * sem parar o aparelho nem a música. Para voltar, use o botão físico da central.
 */
class ScreenOffAdmin : DeviceAdminReceiver()

object ScreenOff {

    fun admin(ctx: Context) = ComponentName(ctx, ScreenOffAdmin::class.java)

    fun isEnabled(ctx: Context): Boolean = try {
        (ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).isAdminActive(admin(ctx))
    } catch (_: Exception) {
        false
    }

    /** Apaga a tela: de verdade se a permissão estiver ativa; senão, tela preta com brilho mínimo. */
    fun turnOff(activity: Activity) {
        if (isEnabled(activity)) {
            try {
                (activity.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).lockNow()
                return
            } catch (_: Exception) {
            }
        }
        activity.startActivity(Intent(activity, ScreenOffActivity::class.java))
    }

    /** Abre a tela do Android para ativar a permissão. */
    fun requestEnable(activity: Activity) {
        val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin(activity))
            .putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Usado apenas para apagar a tela pelo botão desligar do Player Launcher. " +
                    "A música e o aparelho continuam funcionando."
            )
        try {
            activity.startActivity(i)
        } catch (_: Exception) {
        }
    }

    /** Desativa a permissão (necessário antes de desinstalar o app). */
    fun disable(ctx: Context) {
        try {
            (ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).removeActiveAdmin(admin(ctx))
        } catch (_: Exception) {
        }
    }
}
