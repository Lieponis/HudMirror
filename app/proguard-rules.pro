# Keep the accessibility service class and its public API reachable from the
# Android framework (reflection) even if minification is ever turned on.
-keep class com.andy.hudmirror.HudAccessibilityService { *; }
-keep class com.andy.hudmirror.HudWidgetProvider { *; }
-keep class com.andy.hudmirror.HudToggleReceiver { *; }
