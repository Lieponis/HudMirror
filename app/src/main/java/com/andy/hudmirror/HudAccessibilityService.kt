package com.andy.hudmirror

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

/**
 * Watches Google Maps / Waze via the accessibility tree (no screen capture,
 * so there is no "mirroring my own overlay" feedback loop and no repeated
 * system permission dialog) and keeps a full-screen, mirrored overlay in
 * sync with the next-turn banner, plus a live speed readout from GPS.
 */
class HudAccessibilityService : AccessibilityService(), LocationListener {

    companion object {
        @Volatile var instance: HudAccessibilityService? = null
            private set
        private const val TARGET_MAPS = "com.google.android.apps.maps"
        private const val TARGET_WAZE = "com.waze"
        private const val CONTROL_BAR_FADE_MS = 4000L
        private const val PREFS = "hud_prefs"
        private const val KEY_ROTATION = "rotation_degrees"
        private const val KEY_BRIGHTNESS = "brightness"
        private val BRIGHTNESS_STEPS = listOf(0.15f, 0.3f, 0.5f, 0.7f, 1f)
    }

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var overlayVisible = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val hideControlBar = Runnable { overlayView?.findViewById<View>(R.id.control_bar)?.visibility = View.GONE }

    private lateinit var prefs: SharedPreferences
    private var locationManager: LocationManager? = null
    private var tickOn = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            pkg != TARGET_MAPS && pkg != TARGET_WAZE
        ) {
            // User switched away from the nav app - dim the turn-by-turn
            // cluster so it never shows stale directions (speed keeps going).
            setDimmed(true)
            return
        }

        if (pkg != TARGET_MAPS && pkg != TARGET_WAZE) return
        setDimmed(false)

        val root = rootInActiveWindow ?: return
        try {
            val info = NavInfoParser.parse(root) ?: return
            if (overlayVisible) applyNavInfo(info)
        } finally {
            root.recycle()
        }
    }

    override fun onInterrupt() { /* no-op */ }

    override fun onDestroy() {
        super.onDestroy()
        removeOverlayIfShown()
        instance = null
    }

    fun toggleOverlay() {
        if (overlayVisible) hideOverlay() else showOverlay()
    }

    fun showOverlay() {
        if (overlayVisible) return
        val wm = windowManager ?: return

        val view = overlayView ?: LayoutInflater.from(this).inflate(R.layout.hud_overlay, null).also {
            overlayView = it
        }

        view.findViewById<View>(R.id.mirrored_content).scaleX = -1f

        view.findViewById<View>(R.id.btn_close_hud).setOnClickListener { hideOverlay() }
        view.findViewById<View>(R.id.btn_rotate).setOnClickListener { cycleRotation() }
        view.findViewById<View>(R.id.btn_brighter).setOnClickListener { adjustBrightness(+1) }
        view.findViewById<View>(R.id.btn_dimmer).setOnClickListener { adjustBrightness(-1) }
        view.findViewById<View>(R.id.overlay_root).setOnClickListener { wakeControlBar() }

        val brightness = BRIGHTNESS_STEPS.getOrElse(prefs.getInt(KEY_BRIGHTNESS, BRIGHTNESS_STEPS.size - 1)) { 1f }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            screenBrightness = brightness
        }

        try {
            wm.addView(view, params)
            overlayVisible = true
            applyRotation(prefs.getInt(KEY_ROTATION, 90))
            wakeControlBar()
            startLocationUpdates()
        } catch (t: Throwable) {
            // Overlay window creation can fail on some OEM skins; fail quietly
            // rather than crashing the whole accessibility service.
            overlayView = null
        }
    }

    fun hideOverlay() {
        removeOverlayIfShown()
        stopLocationUpdates()
    }

    private fun removeOverlayIfShown() {
        if (!overlayVisible) return
        val wm = windowManager
        val view = overlayView
        if (wm != null && view != null) {
            try {
                wm.removeView(view)
            } catch (_: Throwable) {
                // already removed
            }
        }
        overlayVisible = false
    }

    private fun setDimmed(dimmed: Boolean) {
        val view = overlayView ?: return
        if (!overlayVisible) return
        // Only the turn-by-turn cluster dims; speed/ETA stay legible.
        view.findViewById<View>(R.id.hud_arrow).alpha = if (dimmed) 0.15f else 0.6f
        view.findViewById<View>(R.id.hud_distance).alpha = if (dimmed) 0.15f else 1f
        view.findViewById<View>(R.id.hud_street).alpha = if (dimmed) 0.15f else 0.6f
    }

    private fun wakeControlBar() {
        val bar = overlayView?.findViewById<View>(R.id.control_bar) ?: return
        bar.visibility = View.VISIBLE
        mainHandler.removeCallbacks(hideControlBar)
        mainHandler.postDelayed(hideControlBar, CONTROL_BAR_FADE_MS)
    }

    private fun applyNavInfo(info: NavInfo) {
        val view = overlayView ?: return
        view.findViewById<TextView>(R.id.hud_distance).text = info.distance ?: "--"
        view.findViewById<TextView>(R.id.hud_street).text = info.street ?: ""
        view.findViewById<TextView>(R.id.hud_eta).text = info.eta?.let { "ETA $it" } ?: ""
        view.findViewById<ImageView>(R.id.hud_arrow).rotation = NavInfoParser.rotationDegrees(info.direction)
    }

    // ---- Physical-mount rotation (0/90/180/270), independent of the
    // ---- system's own display rotation, which usually stays portrait-locked
    // ---- even when the phone is turned sideways in a HUD reflector mount.

    private fun cycleRotation() {
        val current = prefs.getInt(KEY_ROTATION, 90)
        val next = (current + 90) % 360
        prefs.edit().putInt(KEY_ROTATION, next).apply()
        applyRotation(next)
    }

    private fun applyRotation(degrees: Int) {
        val rotator = overlayView?.findViewById<View>(R.id.rotator) ?: return
        val wm = windowManager ?: return
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)

        val lp = rotator.layoutParams
        if (degrees == 90 || degrees == 270) {
            // Swap the content's own box so that after a 90/270 rotation its
            // bounding box exactly covers the real (portrait) screen again.
            lp.width = metrics.heightPixels
            lp.height = metrics.widthPixels
        } else {
            lp.width = WindowManager.LayoutParams.MATCH_PARENT
            lp.height = WindowManager.LayoutParams.MATCH_PARENT
        }
        rotator.layoutParams = lp
        rotator.rotation = degrees.toFloat()
    }

    // ---- Brightness ----

    private fun adjustBrightness(delta: Int) {
        val wm = windowManager ?: return
        val view = overlayView ?: return
        val idx = (prefs.getInt(KEY_BRIGHTNESS, BRIGHTNESS_STEPS.size - 1) + delta)
            .coerceIn(0, BRIGHTNESS_STEPS.size - 1)
        prefs.edit().putInt(KEY_BRIGHTNESS, idx).apply()
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        params.screenBrightness = BRIGHTNESS_STEPS[idx]
        try {
            wm.updateViewLayout(view, params)
        } catch (_: Throwable) {
            // view not attached (shouldn't happen while overlayVisible)
        }
    }

    // ---- Speed (independent of Maps/Waze - read straight from GPS) ----

    private fun startLocationUpdates() {
        val lm = locationManager ?: return
        val hasPermission = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            overlayView?.findViewById<TextView>(R.id.hud_speed)?.text = "--"
            return
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 100L, 0f, this, Looper.getMainLooper())
        } catch (_: Throwable) {
            // GPS provider unavailable on this device/emulator; speed just stays "--"
        }
    }

    private fun stopLocationUpdates() {
        try {
            locationManager?.removeUpdates(this)
        } catch (_: Throwable) {
        }
    }

    override fun onLocationChanged(location: Location) {
        val view = overlayView ?: return
        val kmh = if (location.hasSpeed()) (location.speed * 3.6f).roundToInt() else null
        view.findViewById<TextView>(R.id.hud_speed).text = kmh?.toString() ?: "--"

        // Blink the tick dot once per fix, as a visible "it's updating" pulse.
        tickOn = !tickOn
        view.findViewById<View>(R.id.speed_tick).alpha = if (tickOn) 1f else 0.25f
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) { /* no-op */ }
    override fun onProviderEnabled(provider: String) { /* no-op */ }
    override fun onProviderDisabled(provider: String) { /* no-op */ }
}
