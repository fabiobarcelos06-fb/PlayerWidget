package com.volumeporapp

import android.app.Application
import org.lsposed.hiddenapibypass.HiddenApiBypass

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // Libera o acesso às APIs internas do Android (IAudioService, PlayerProxy).
        try {
            HiddenApiBypass.addHiddenApiExemptions("L")
        } catch (_: Throwable) {
        }
        Store.init(this)
        Engine.init(this)
    }
}
