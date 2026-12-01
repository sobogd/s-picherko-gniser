package dev.sobogd.picherogniser

import android.app.Application

class PicherogniserApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
    }
}
