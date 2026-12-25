# HUD Mirror

A small Android app that shows the next-turn arrow, distance, street name and
ETA from **Google Maps** or **Waze** as large, horizontally-mirrored text, so
you can set the phone screen-up in a windshield reflector mount and have the
navigation read correctly in the reflection.

## Why it works this way (read this first)

The obvious idea — "capture the phone's screen and show a flipped copy of it
full-screen" — turns out to be blocked by Android itself: a window that
covers the whole screen and tries to capture what's under it ends up
capturing itself (or, if you mark it "secure" to avoid that, Android just
renders it as a black rectangle in the capture). This is deliberate — it's
the same mechanism that stops a banking app's screen from showing up in a
screen recording — and there's no way around it without rooting the phone.

So instead of pixel-mirroring the whole screen, this app uses Android's
**Accessibility Service** API to *read* the on-screen text of Maps/Waze's
turn banner (distance, street, ETA, turn direction) — not a screenshot, just
text — and draws its own big, mirrored instruction panel from that. Trade-offs:

- You get the *key glance info* (turn arrow, distance, street, ETA), not a
  live mirrored copy of the whole map. For a HUD that's arguably the right
  amount of information anyway — a full moving map in a reflection is a lot
  more distracting to read while driving.
- Only one Settings toggle is needed (turn on the accessibility service,
  once) — no "record your screen?" popup every time, unlike a screen-mirror
  approach would need.
- It's a best-effort text scraper: Maps/Waze don't publish a stable API for
  this, so parsing is done with a handful of pattern-matching rules in
  `NavInfoParser.kt`. It works well for the common case (a distance + a
  direction word + a street name somewhere in the banner) but can occasionally
  pick the wrong bit of text, and an app update could shift the wording. If
  that happens, the word lists at the top of `NavInfoParser.kt` are the only
  place that needs tweaking — nothing else in the app depends on them.

## What's in this project

```
app/src/main/java/com/andy/hudmirror/
  MainActivity.kt              one-time setup screen
  HudAccessibilityService.kt   reads Maps/Waze, draws the mirrored overlay
  NavInfoParser.kt             the text-matching heuristics (tweak here)
  HudWidgetProvider.kt         home-screen widget (one-tap show/hide)
  HudToggleReceiver.kt         handles the widget tap
app/src/main/res/...           layouts, colors, the accessibility-service
                                declaration, the widget declaration
```

## Building it

This was written and reviewed by hand in a sandbox with no internet access
to Google's/Gradle's servers, so it has **not** been compiled or run on a
device yet — there may be a small typo or API mismatch to fix on first
build. To build it:

1. Install **Android Studio** (free, from developer.android.com) on a
   computer, if not already installed.
2. `File > Open`, pick the `HudMirror` folder (this one). Android Studio
   will offer to generate the Gradle wrapper and sync automatically — let it.
3. Plug your father's phone into the computer with USB, enable
   **Developer options > USB debugging** on the phone (tap Settings > About
   phone > Build number 7 times to unlock Developer options if it's not
   there yet), and accept the "Allow USB debugging?" prompt on the phone.
4. Pick the phone from the device dropdown in Android Studio and press
   **Run ▶**. The app installs and launches automatically.
5. If Android Studio reports a build error, paste it back to me — most
   likely a one-line fix (a resource name mismatch or an API level detail).

minSdk is 26 (Android 8.0 Oreo) and up, which should comfortably cover an
older-but-still-in-use phone; if his phone turns out to be older than that,
tell me the exact Android version and I'll lower it.

## Setting it up on the phone (one time)

1. Open the HUD Mirror app once.
2. Tap **"Enable accessibility service"** → find **HUD Mirror** in the list
   → turn it on → accept the permission screen (it explains, in plain
   language, that it only reads Maps/Waze's turn banner).
3. Long-press the home screen → **Widgets** → find **HUD Mirror** → drag its
   small round button onto the home screen. That button is now a one-tap
   HUD on/off switch.

## Using it while driving

1. Start a route in Google Maps or Waze as normal, with the phone handheld
   or on a regular mount.
2. Tap the **HUD Mirror** widget. A full-screen dark overlay appears with a
   big arrow, distance, street and ETA, mirrored.
3. Set the phone face-up in the windshield reflector mount. The reflection
   should now read correctly.
4. Tap the "✕ Close HUD" button (top-right of the overlay, briefly visible
   after each tap, then auto-hides) to turn it off, or tap the home-screen
   widget again.

If he switches to a different app (texting, music) the HUD dims
automatically rather than showing stale directions; it brightens again as
soon as Maps/Waze is back in front.

## Known limitations to expect

- Street-name extraction is the least reliable field (Maps/Waze don't label
  it distinctly in the accessibility tree) — distance, ETA and turn
  direction are much more dependable.
- Some Samsung/OEM battery-optimization settings can kill background
  accessibility services after a while; if the HUD stops updating, check
  Settings > Apps > HUD Mirror > Battery > "Unrestricted".
- No audio/voice guidance is added — he'll still hear Maps/Waze's own
  spoken turn-by-turn normally; this is a visual-only HUD.
