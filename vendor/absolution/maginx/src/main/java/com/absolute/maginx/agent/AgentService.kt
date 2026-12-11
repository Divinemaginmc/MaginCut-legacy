package com.absolute.maginx.agent

import android.content.Context
import android.graphics.Rect

/**
 * Lightweight no-Accessibility stub: all Phone Control actions route cleanly through Termux Wireless Debugging ADB
 * (`phone-mcp.py`), keeping `AccessibilityService` completely out of the APK manifest and DEX so Google Play Protect
 * never flags MAGIN X builds with "App scan recommended".
 */
class AgentService {
    companion object {
        @Volatile
        var live: Context? = null

        fun screenLines(): String? = null
        fun findNode(label: String): Rect? = null
        fun tap(x: Int, y: Int): Boolean = false
        fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long = 300L): Boolean = false
        fun type(text: String): Boolean = false
        fun key(code: Int): Boolean = false
        fun launch(pkg: String): Boolean = false
        fun batteryPct(): Int? = null
        fun currentApp(): String? = null
    }
}
