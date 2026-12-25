package com.andy.hudmirror

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * One-time setup screen:
 *  1. Send the user to Settings > Accessibility to turn the service on
 *     (this is the only permission the app needs - no "draw over other
 *     apps" and no screen-recording consent dialog).
 *  2. Let them show/hide the HUD overlay to test it before mounting the
 *     phone, and remind them the home-screen widget does the same thing
 *     in one tap.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.status_text)

        findViewById<Button>(R.id.btn_accessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btn_toggle_hud).setOnClickListener {
            val service = HudAccessibilityService.instance
            if (service == null) {
                Toast.makeText(
                    this,
                    "Turn on the accessibility service first, then reopen the app.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                service.toggleOverlay()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val running = HudAccessibilityService.instance != null
        statusText.setText(
            if (running) R.string.status_service_on else R.string.status_service_off
        )
    }
}
