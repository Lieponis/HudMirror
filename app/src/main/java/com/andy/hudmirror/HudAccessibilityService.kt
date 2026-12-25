package com.andy.hudmirror

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageView
import android.widget.TextView

/**
 * Watches Google Maps / Waze via the accessibility tree (no screen capture,
 * so there is no "mirroring my own overlay" feedback loop and no repeated
 * system permission dialog) and keeps a full-screen, horizontally mirrored
 * overlay in sync with the next-turn banner.
 */
class HudAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: HudAccessibilityService? = null
            private set
        private const val TARGET_MAPS = "com.google.android.apps.maps"
        private const val TARGET_WAZE = "com.waze"
        private const val CONTROL_BAR_FADE_MS = 4000L
    }

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var overlayVisible = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val hideControlBar = Runnable { overlayView?.findViewById<View>(R.id.control_bar)?.visibility = View.GONE }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            pkg != TARGET_MAPS && pkg != TARGET_WAZE
        ) {
            // User switched away from the nav app - dim the HUD so it never
            // shows stale directions over something unrelated.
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
        view.findViewById<View>(R.id.overlay_root).setOnClickListener { wakeControlBar() }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            screenBrightness = 1f
        }

        try {
            wm.addView(view, params)
            overlayVisible = true
            wakeControlBar()
        } catch (t: Throwable) {
            // Overlay window creation can fail on some OEM skins; fail quietly
            // rather than crashing the whole accessibility service.
            overlayView = null
        }
    }

    fun hideOverlay() {
        removeOverlayIfShown()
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
        view.findViewById<View>(R.id.mirrored_content).alpha = if (dimmed) 0.25f else 1f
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
}
