package com.volumeporapp

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/** Descobre qual perfil usar a partir da saída de áudio conectada agora. */
object Devices {
    // Tipos de saída (valores do AudioDeviceInfo)
    private const val BT_A2DP = 8
    private const val BLE_HEADSET = 26
    private const val BLE_SPEAKER = 27
    private const val BLE_BROADCAST = 30
    private const val HEARING_AID = 23
    private const val WIRED_HEADSET = 3
    private const val WIRED_HEADPHONES = 4
    private const val USB_HEADSET = 22

    private val BLUETOOTH_TYPES = setOf(BT_A2DP, BLE_HEADSET, BLE_SPEAKER, BLE_BROADCAST, HEARING_AID)
    private val WIRED_TYPES = setOf(WIRED_HEADSET, WIRED_HEADPHONES, USB_HEADSET)

    fun currentProfile(ctx: Context): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outs: Array<AudioDeviceInfo> = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        outs.firstOrNull { it.type in BLUETOOTH_TYPES }?.let { dev ->
            val name = dev.productName?.toString()?.trim().orEmpty()
            return name.ifEmpty { "Bluetooth" }
        }
        if (outs.any { it.type in WIRED_TYPES }) return Store.WIRED_PROFILE
        return Store.DEFAULT_PROFILE
    }
}
