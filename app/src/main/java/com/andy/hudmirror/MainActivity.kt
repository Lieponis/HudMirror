package com.andy.hudmirror

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * One-time setup screen:
 *  1. Send the user to Settings > Accessibility to turn the service on
 *     (this is the only permission the app needs for the HUD itself - no
 *     "draw over other apps" and no screen-recording consent dialog).
 *  2. Grant location access, used only for the on-HUD speed readout.
 *  3. Let them show/hide the HUD overlay to test it before mounting the
 *     phone, and remind them the home-screen widget does the same thing
 *     in one tap.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView

    private val requestLocationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            Toast.makeText(
                this,
                if (granted) "Location granted - speed readout enabled." else "Speed readout needs location access.",
                Toast.LENGTH_LONG
            ).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.status_text)

        findViewById<Button>(R.id.btn_accessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btn_location).setOnClickListener {
            requestLocationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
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

        val hasLocation = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        findViewById<Button>(R.id.btn_location).text = if (hasLocation) {
            getString(R.string.btn_location_granted)
        } else {
            getString(R.string.btn_location_grant)
        }
    }
}
