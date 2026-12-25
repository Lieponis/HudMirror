package com.andy.hudmirror

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

/** Fired by the home-screen widget tap. */
class HudToggleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val service = HudAccessibilityService.instance
        if (service == null) {
            Toast.makeText(
                context,
                "Turn on the HUD Mirror accessibility service first (open the app once).",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        service.toggleOverlay()
    }
}
