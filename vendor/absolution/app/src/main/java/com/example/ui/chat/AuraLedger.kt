package com.example.ui.chat

import kotlinx.coroutines.launch
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Per-chat Aura scores. Every phone applies the same referee verdicts (instant reflexes are
 * deterministic per message, cloud verdicts are broadcast on `<topic>/magin`), so the ledger
 * converges to the same leaderboard for everyone. Each (message, event) counts once.
 */
object AuraLedger {
    private const val PREFS = "absolution_aura"

    data class Entry(val userId: String, val name: String, val aura: Int)

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun add(context: Context, conversationId: String, userId: String, name: String, delta: Int, dedupeKey: String): Boolean {
        if (delta == 0 || userId.isBlank()) return false
        val p = prefs(context)
        val seenKey = "seen_$conversationId"
        val seen = p.getStringSet(seenKey, emptySet()).orEmpty()
        if (dedupeKey in seen) return false
        val obj = runCatching { JSONObject(p.getString("board_$conversationId", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val cur = obj.optJSONObject(userId) ?: JSONObject()
        cur.put("n", name.ifBlank { cur.optString("n", "Someone") })
        cur.put("a", cur.optInt("a", 0) + delta)
        obj.put(userId, cur)
        val newSeen = (seen + dedupeKey).let { if (it.size > 400) it.toList().takeLast(300).toSet() else it }
        p.edit().putString("board_$conversationId", obj.toString()).putStringSet(seenKey, newSeen).apply()
        // Lifetime aura (shown on the profile / member card).
        p.edit().putInt("total_$userId", p.getInt("total_$userId", 0) + delta).apply()
        _version.value++
        // Aura I earn also feeds my XP bar.
        if (delta > 0 && runCatching { com.example.chat.ChatEngine.get(context).currentUserId }.getOrNull() == userId) {
            com.example.social.XpLedger.onAura(delta)
        }
        return true
    }

    fun board(context: Context, conversationId: String): List<Entry> {
        val obj = runCatching { JSONObject(prefs(context).getString("board_$conversationId", "{}") ?: "{}") }.getOrDefault(JSONObject())
        return obj.keys().asSequence().mapNotNull { k ->
            obj.optJSONObject(k)?.let { Entry(k, it.optString("n", "Someone"), it.optInt("a", 0)) }
        }.sortedByDescending { it.aura }.toList()
    }

    fun lifetime(context: Context, userId: String): Int = prefs(context).getInt("total_$userId", 0)

    /** Account restore from the mesh: keeps the larger lifetime total. */
    @Synchronized
    fun restoreLifetimeAtLeast(context: Context, userId: String, value: Int) {
        if (userId.isBlank() || value <= 0) return
        val p = prefs(context)
        if (value > p.getInt("total_$userId", 0)) {
            p.edit().putInt("total_$userId", value).apply()
            _version.value++
        }
    }
}

/** "🏆 Name +150" pill; tap → the chat's Aura leaderboard. */
@Composable
fun AuraBoardPill(conversationId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val v by AuraLedger.version.collectAsState()
    val board = remember(v, conversationId) { AuraLedger.board(context, conversationId) }
    var open by remember { mutableStateOf(false) }
    if (board.isEmpty()) return
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ChatNeon.Glass)
            .border(0.8.dp, Color(0x55FFD93D), RoundedCornerShape(12.dp))
            .clickable { open = !open }
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("chat_aura_board")
    ) {
        val top = board.first()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🏆", fontSize = 11.sp)
            Spacer(Modifier.width(4.dp))
            Text(
                "${top.name.take(10)} ${if (top.aura >= 0) "+" else ""}${top.aura}",
                color = Color(0xFFFFD93D), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        AnimatedVisibility(visible = open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 4.dp)) {
                board.take(8).forEachIndexed { i, e ->
                    val medal = when (i) { 0 -> "🥇"; 1 -> "🥈"; 2 -> "🥉"; else -> "${i + 1}." }
                    Text(
                        "$medal ${e.name.take(14)}  ${if (e.aura >= 0) "+" else ""}${e.aura} AURA",
                        color = if (e.aura >= 0) ChatNeon.White else ChatNeon.Danger, fontSize = 11.sp, fontWeight = FontWeight.Bold
                    )
                }
                val shareScope = androidx.compose.runtime.rememberCoroutineScope()
                Text(
                    "📸 Share leaderboard",
                    color = ChatNeon.Cyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val body = board.take(8).mapIndexed { i, e ->
                                val medal = when (i) { 0 -> "🥇"; 1 -> "🥈"; 2 -> "🥉"; else -> "${i + 1}." }
                                "$medal ${e.name.take(18)}   ${if (e.aura >= 0) "+" else ""}${e.aura} AURA"
                            }.joinToString("\n")
                            shareScope.launch {
                                com.example.social.ShareCard.share(
                                    context,
                                    com.example.social.ShareCard.Spec("👑 LEADERBOARD", "👑 ${board.first().name.take(20)} rules this chat", body, 0xFFFFD93D.toInt())
                                )
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .testTag("aura_board_share")
                )
            }
        }
    }
}
