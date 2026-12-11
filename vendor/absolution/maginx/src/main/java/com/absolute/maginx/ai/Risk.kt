package com.absolute.maginx.ai

import com.absolute.maginx.plugins.ExposedTool

/**
 * Which tool calls need the user's OK first: anything that changes the outside world (sends, posts, deletes, pays,
 * pushes, books...). Reading, searching and MAGIN X's own sandboxed helpers (memory, thinking, the files sandbox,
 * fetch, the installer) never ask. Pure and unit-tested.
 */
object Risk {
    private val verbs = Regex(
        "(?i)(^|[_.-])(create|delete|remove|destroy|drop|send|post|publish|push|merge|commit|write|update|edit|patch|put|" +
            "pay|purchase|buy|checkout|order|book|transfer|withdraw|cancel|deploy|uninstall|execute|exec|run|email|mail|" +
            "message|reply|tweet|comment|upload|move|rename|archive|close|invite|share|approve|reject|fork|star|follow|" +
            "subscribe|charge|refund|submit|trigger|dispatch|kill|restart|reset|revoke|grant|add)([_.-]|$)"
    )
    private val camel = Regex("([a-z0-9])([A-Z])")

    /** Built-in plugins that only touch MAGIN X's own private storage or read the web. */
    private val safeNatives = setOf("memory", "thinking", "filesystem", "fetch")

    /**
     * The Linux tools decide per command (Owner Console → Linux rules): "npm test" runs, "npm install x" asks.
     * Blocked commands return false here because the Linux runtime refuses them by itself.
     */
    fun sensitive(t: ExposedTool?, argsJson: String?): Boolean {
        if (t != null && t.plugin.kind == "native" && t.plugin.native == "linux") {
            if (t.tool.readOnly) return false
            val args = com.absolute.maginx.plugins.PluginHost.parseArgs(argsJson) ?: return true
            return com.absolute.maginx.linux.LinuxRules.forTool(t.tool.name, args).needsOk
        }
        return sensitive(t)
    }

    fun sensitive(t: ExposedTool?): Boolean {
        if (t == null || t.tool.readOnly) return false
        if (t.plugin.kind == "local") return false
        if (t.plugin.kind == "native" && t.plugin.native in safeNatives) return false
        // Phone control (mxlinux://phone, the /termux Phone tab): the owner chose full hands-off — no dialogs.
        // The guards live in the server instead: coordinates are clamped, waits capped, and phone_stop disconnects.
        if (t.plugin.kind == "mcp" &&
            t.plugin.url?.startsWith(com.absolute.maginx.linux.Linux.MCP_SCHEME + com.absolute.maginx.termux.PhoneSetup.MCP_NAME) == true
        ) return false
        return verbs.containsMatchIn(camel.replace(t.tool.name, "$1_$2"))
    }
}
