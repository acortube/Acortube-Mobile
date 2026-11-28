package io.github.formathyun.acortube

import android.app.Application

class AcortubeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        Notifier.ensureChannels(this)
        Engine.start(this)
        Downloads.init(this)
    }
}
