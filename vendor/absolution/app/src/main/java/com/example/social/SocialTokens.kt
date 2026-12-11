package com.example.social

import org.json.JSONObject

/**
 * Rich chat payloads ride inside ordinary chat text so they travel through the existing MQTT
 * pipeline (outbox, QoS 1, dedup, history) untouched:
 *
 *   ⟦ABX:lobby⟧{"m":"…","g":"reflex","s":100,…}   ⚔️ GAME LOBBY card
 *   ⟦ABX:drop⟧{"type":"meme","content":"…"}       🎁 Vault drop (Ender Chest)
 *   ⟦ABX:voice⟧{"url":"…","ms":5200,"bass":true}   🎙️ Voice note
 *   ⟦ABX:share⟧{"kind":"roast","title":"…"}        📸 Share card
 *
 * Anything that fails to parse just renders as text, so nothing can crash a bubble.
 */
object SocialTokens {
    private const val OPEN = "⟦ABX:"
    private const val CLOSE = "⟧"

    data class Token(val kind: String, val data: JSONObject)

    fun encode(kind: String, data: JSONObject): String = "$OPEN$kind$CLOSE$data"

    fun parse(text: String?): Token? {
        val t = text?.trim() ?: return null
        if (!t.startsWith(OPEN)) return null
        val end = t.indexOf(CLOSE)
        if (end <= OPEN.length) return null
        val kind = t.substring(OPEN.length, end).trim()
        if (kind.isEmpty() || kind.length > 16) return null
        val json = runCatching { JSONObject(t.substring(end + CLOSE.length)) }.getOrNull() ?: return null
        return Token(kind, json)
    }

    fun isToken(text: String?): Boolean = parse(text) != null

    /** Inbox / notification preview for a token message. */
    fun preview(text: String): String? {
        val tok = parse(text) ?: return null
        return when (tok.kind) {
            "lobby" -> "⚔️ Game lobby · ${ArcadeGames.byId(tok.data.optString("g"))?.title ?: "Arcade"}"
            "drop" -> "🎁 Vault drop · ${VaultItem.typeLabel(tok.data.optString("type"))}"
            "voice" -> "🎙️ Voice note"
            "share" -> "📸 Share card"
            "result" -> if (tok.data.optString("kind") == "trivia") "🧠 Trivia · ${tok.data.optString("wn")} wins" else "👑 Arcade result"
            "battle" -> "🔥 Roast battle · Round ${tok.data.optInt("r", 1)}/3"
            else -> "✨ Absolution card"
        }
    }
}
