package com.andy.hudmirror

import android.view.accessibility.AccessibilityNodeInfo

enum class TurnDirection { STRAIGHT, SLIGHT_LEFT, LEFT, SHARP_LEFT, SLIGHT_RIGHT, RIGHT, SHARP_RIGHT, U_TURN, ROUNDABOUT }

data class NavInfo(
    val distance: String?,
    val street: String?,
    val eta: String?,
    val direction: TurnDirection
)

/**
 * Best-effort scraper: Google Maps and Waze expose their turn-by-turn banner
 * as plain text / content-description inside the accessibility tree, but
 * neither app publishes stable view IDs for it, and the exact wording shifts
 * between app versions. Rather than hunting for one exact node, this walks
 * every node on screen, collects the readable strings, and pattern-matches
 * the pieces a HUD actually needs: distance, next street, ETA and turn
 * direction. If a future app update changes the wording, tweak the word
 * lists below - no other file needs to change.
 */
object NavInfoParser {

    private val distanceRegex = Regex("""\b\d+(?:[.,]\d+)?\s?(?:ft|mi|m|km|yd)\b""", RegexOption.IGNORE_CASE)
    private val etaClockRegex = Regex("""\b\d{1,2}:\d{2}\s?(?:AM|PM|am|pm)?\b""")
    private val etaMinutesRegex = Regex("""\b\d+\s?(?:min|mins|minutes)\b""", RegexOption.IGNORE_CASE)

    // Ordered so more specific phrases are checked before generic ones.
    private val directionKeywords = listOf(
        listOf("u-turn", "u turn", "make a u-turn") to TurnDirection.U_TURN,
        listOf("roundabout", "traffic circle", "rotary") to TurnDirection.ROUNDABOUT,
        listOf("sharp left") to TurnDirection.SHARP_LEFT,
        listOf("sharp right") to TurnDirection.SHARP_RIGHT,
        listOf("slight left", "keep left", "bear left") to TurnDirection.SLIGHT_LEFT,
        listOf("slight right", "keep right", "bear right") to TurnDirection.SLIGHT_RIGHT,
        listOf("turn left", "left turn") to TurnDirection.LEFT,
        listOf("turn right", "right turn") to TurnDirection.RIGHT,
        listOf("continue", "head", "straight", "merge") to TurnDirection.STRAIGHT
    )

    // Strings that are clearly UI chrome, not a street / instruction name.
    private val ignoreWords = setOf(
        "search", "menu", "navigate", "reroute", "rerouting", "end route", "end",
        "mute", "unmute", "share eta", "share trip", "report", "home", "work",
        "ok", "cancel", "settings", "overview", "directions", "go", "start",
        "avoid tolls", "avoid highways", "traffic", "layers", "recenter"
    )

    fun parse(root: AccessibilityNodeInfo?): NavInfo? {
        if (root == null) return null
        val strings = LinkedHashSet<String>()
        collectText(root, strings, 0)
        if (strings.isEmpty()) return null

        var distance: String? = null
        var eta: String? = null
        var direction: TurnDirection? = null
        var street: String? = null

        for (raw in strings) {
            val s = raw.trim()
            if (s.isEmpty()) continue
            val lower = s.lowercase()

            if (distance == null) {
                distanceRegex.find(s)?.let { distance = it.value }
            }
            if (eta == null) {
                (etaClockRegex.find(s) ?: etaMinutesRegex.find(s))?.let { eta = it.value }
            }
            if (direction == null) {
                for ((words, dir) in directionKeywords) {
                    if (words.any { lower.contains(it) }) {
                        direction = dir
                        break
                    }
                }
            }
        }

        // Street / instruction name: first remaining string that isn't the
        // distance/eta text itself, isn't UI chrome, and looks like a label
        // rather than a number or a single short word.
        for (raw in strings) {
            val s = raw.trim()
            if (s.isEmpty() || s.length < 3 || s.length > 42) continue
            val lower = s.lowercase()
            if (ignoreWords.any { lower == it }) continue
            if (distanceRegex.matches(s) || etaClockRegex.matches(s) || etaMinutesRegex.matches(s)) continue
            if (s.all { it.isDigit() || it == '.' || it == ':' } ) continue
            street = s
            break
        }

        if (distance == null && eta == null && direction == null && street == null) return null

        return NavInfo(
            distance = distance,
            street = street,
            eta = eta,
            direction = direction ?: TurnDirection.STRAIGHT
        )
    }

    private fun collectText(node: AccessibilityNodeInfo, out: MutableSet<String>, depth: Int) {
        if (depth > 40) return // guard against unexpectedly deep/broken trees
        node.text?.toString()?.let { if (it.isNotBlank()) out.add(it) }
        node.contentDescription?.toString()?.let { if (it.isNotBlank()) out.add(it) }
        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            try {
                collectText(child, out, depth + 1)
            } finally {
                child.recycle()
            }
        }
    }

    fun shortLabel(direction: TurnDirection): String = when (direction) {
        TurnDirection.STRAIGHT -> "AHEAD"
        TurnDirection.SLIGHT_RIGHT -> "SLIGHT\nRIGHT"
        TurnDirection.RIGHT -> "RIGHT"
        TurnDirection.SHARP_RIGHT -> "SHARP\nRIGHT"
        TurnDirection.U_TURN -> "U-TURN"
        TurnDirection.SHARP_LEFT -> "SHARP\nLEFT"
        TurnDirection.LEFT -> "LEFT"
        TurnDirection.SLIGHT_LEFT -> "SLIGHT\nLEFT"
        TurnDirection.ROUNDABOUT -> "ROUND-\nABOUT"
    }

    fun rotationDegrees(direction: TurnDirection): Float = when (direction) {
        TurnDirection.STRAIGHT -> 0f
        TurnDirection.SLIGHT_RIGHT -> 30f
        TurnDirection.RIGHT -> 90f
        TurnDirection.SHARP_RIGHT -> 135f
        TurnDirection.U_TURN -> 180f
        TurnDirection.SHARP_LEFT -> -135f
        TurnDirection.LEFT -> -90f
        TurnDirection.SLIGHT_LEFT -> -30f
        TurnDirection.ROUNDABOUT -> 45f
    }
}
