package com.absolute.maginx.termux

import com.absolute.maginx.linux.B64

/**
 * Phone-control facts (pure, unit-tested): paths, the adb command lines and the parsers the Phone tab uses.
 * The server itself is assets/linux/phone-mcp.py (written into Termux, started as an MCP server through the
 * bridge), so MAGIN X's AI gets read_screen / tap_screen / type_message / open_app / phone_stop tools.
 */
object PhoneSetup {
    const val PY_ASSET = "linux/phone-mcp.py"
    const val SERVER_PATH = "~/.maginx/phone-mcp.py"
    const val SERVER_CMD = "python ~/.maginx/phone-mcp.py"
    const val MCP_NAME = "phone"
    const val IME_PKG = "com.android.adbkeyboard"
    const val IME_ID = "com.android.adbkeyboard/.AdbIME"
    const val APK_API = "https://api.github.com/repos/senzhk/ADBKeyBoard/releases/latest"
    const val PORT_FILE = "~/.maginx/phone.json"
    /** The in-app Agent Server (AgentService over localhost): the fast path phone-mcp.py tries before adb. */
    const val AGENT_PORT = 8766

    /** {"port":43517} — the server re-reads this on every command, so a new port applies without a restart. */
    fun confJson(port: Int): String = "{\"port\":$port}"

    /** With the fast path: the agent key lets phone-mcp.py use MAGIN X's Agent Service (localhost, no adb). */
    fun confJson(port: Int, agentKey: String): String =
        "{\"port\":$port,\"agent_port\":$AGENT_PORT,\"agent_key\":\"" + agentKey.replace("\"", "").replace("\\", "").take(100) + "\"}"

    /** adb devices → how many are actually connected (state "device"). */
    fun devices(out: String): Int = out.lines().count { it.contains('\t') && it.trim().endsWith("device") }

    fun hasKeyboard(imeList: String): Boolean = imeList.lines().any { it.trim() == IME_PKG }

    fun pairOk(out: String): Boolean = out.contains("Successful", true) || out.contains("paired", true) && !out.contains("failed", true)

    fun connectOk(out: String): Boolean = out.contains("connected", true) && !out.contains("failed", true) && !out.contains("cannot", true)

    /** Wireless debugging ports are 4–5 digits; everything else the user typed goes. */
    fun cleanPort(raw: String): String = raw.trim().filter { it.isDigit() }.take(5)

    fun pairScript(port: String, code: String): String = "adb pair 127.0.0.1:$port ${code.trim().replace(" ", "")}"

    fun connectScript(port: String): String = "adb connect 127.0.0.1:$port"

    /** Enables the helper keyboard and switches to it (echo is the success marker). */
    fun enableKeyboardScript(): String = "ime enable $IME_ID >/dev/null 2>&1; ime set $IME_ID >/dev/null 2>&1; echo MX_KB_ON"

    /**
     * Android 13+ locks accessibility for apps installed by another app (in-app updates count) — the toggle
     * "keeps turning off". Clearing ACCESS_RESTRICTED_SETTINGS over the adb link (shell uid may set appops)
     * makes the toggle stick. Connect runs this automatically; it's idempotent.
     */
    const val AGENT_PKG = "com.absolute.maginx"
    const val RESTRICT_OP = "ACCESS_RESTRICTED_SETTINGS"
    fun restrictFixScript(): String = "appops set $AGENT_PKG $RESTRICT_OP allow; appops get $AGENT_PKG $RESTRICT_OP"

    /** `appops get` output → is the restriction cleared? ("No operation" = this Android doesn't restrict at all.) */
    fun restrictOk(out: String): Boolean = out.contains("allow") || out.contains("No operation", true)

    /** Our accessibility service as a settings component string. */
    const val AGENT_COMPONENT = "$AGENT_PKG/$AGENT_PKG.agent.AgentService"

    /**
     * Some ROMs drop the accessibility service when the app process dies (user closes the app) and never rebind.
     * adb (shell uid) may flip the secure settings directly: APPEND us to the enabled list (never overwrite —
     * TalkBack etc. must stay), then set accessibility_enabled. Idempotent.
     */
    fun a11yEnableScript(): String =
        "cur=\$(settings get secure enabled_accessibility_services); " +
            "case \"\$cur\" in *$AGENT_COMPONENT*) ;; " +
            "*) [ -n \"\$cur\" ] && settings put secure enabled_accessibility_services \"\$cur:$AGENT_COMPONENT\" " +
            "|| settings put secure enabled_accessibility_services $AGENT_COMPONENT ;; esac; " +
            "settings put secure accessibility_enabled 1; settings get secure enabled_accessibility_services"

    /** The settings output → is our service among the enabled ones? */
    fun a11yOk(out: String): Boolean = out.contains(AGENT_COMPONENT)

    /** Both repairs in one ride: clear the restricted-settings flag AND re-enable the service. */
    fun agentHealScript(): String = restrictFixScript() + "; " + a11yEnableScript()

    /** Types through ADBKeyBoard: base64 broadcast — spaces, quotes and emojis never break. */
    fun keyboardBroadcast(text: String): String = "am broadcast -a ADB_INPUT_B64 --es msg " + B64.encode(text.toByteArray(Charsets.UTF_8))

    /** The `input text` fallback (no helper keyboard): Termux-style escaping. */
    fun inputTextScript(text: String): String {
        val safe = text.replace("\\", "\\\\").replace("'", "'\\''").replace(" ", "%s").replace("$", "\\$")
        return "input text '$safe'"
    }
}
