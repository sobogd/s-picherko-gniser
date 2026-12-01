package dev.sobogd.picherogniser

import android.app.Service
import android.content.Intent
import android.os.IBinder

class OverlayService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        OverlayAccessibilityService.setOverlayEnabledFlag(true)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
