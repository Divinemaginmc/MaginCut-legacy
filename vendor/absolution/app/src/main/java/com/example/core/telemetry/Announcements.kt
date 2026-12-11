package com.example.core.telemetry

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * Owner → everyone broadcasts. The owner posts from the Owner Console / web dashboard; every app
 * polls the single live announcement (RLS only exposes active, unexpired rows) when it opens and
 * every ~5 minutes while open, and shows it once as a neon banner.
 */
object Announcements {
    data class Announcement(val id: Long, val title: String, val body: String)

    private const val PREFS = "absolution_announcements"
    private const val KEY_DISMISSED = "dismissed_id"

    @Volatile private var appCtx: Context? = null
    private val _current = MutableStateFlow<Announcement?>(null)
    val current: StateFlow<Announcement?> = _current.asStateFlow()

    fun init(context: Context) {
        appCtx = context.applicationContext
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        val ctx = appCtx ?: return@withContext
        val raw = SupabaseRpc.get(
            "app_announcements?select=id,title,body&active=eq.true&order=created_at.desc&limit=1"
        ) ?: return@withContext
        val a = parseLatest(raw)
        val dismissed = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_DISMISSED, 0L)
        _current.value = a?.takeIf { it.id != dismissed }
    }

    fun dismiss() {
        val a = _current.value ?: return
        appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putLong(KEY_DISMISSED, a.id)?.apply()
        _current.value = null
        Telemetry.event("announcement_seen", mapOf("id" to a.id))
    }

    internal fun parseLatest(raw: String): Announcement? = runCatching {
        val arr = JSONArray(raw)
        if (arr.length() == 0) return@runCatching null
        val o = arr.getJSONObject(0)
        val title = o.optString("title").trim()
        val body = o.optString("body").trim()
        if (title.isEmpty() && body.isEmpty()) null else Announcement(o.optLong("id"), title, body)
    }.getOrNull()
}

private val Pink = Color(0xFFFF2E9A)
private val PinkSoft = Color(0xFFFF7AC1)
private val Plum = Color(0xFF5A0F33)
private val Night = Color(0xFF14040D)

/** Floating neon banner shown at the top of the app when the owner broadcasts something. */
@Composable
fun AnnouncementOverlay() {
    val a by Announcements.current.collectAsState()
    LaunchedEffect(Unit) { Announcements.refresh() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible = a != null,
            enter = slideInVertically(tween(420)) { -it } + fadeIn(tween(300)),
            exit = slideOutVertically(tween(320)) { -it } + fadeOut(tween(220))
        ) {
            val item = a ?: return@AnimatedVisibility
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(listOf(Night.copy(alpha = 0.96f), Plum.copy(alpha = 0.94f))),
                        RoundedCornerShape(18.dp)
                    )
                    .border(1.dp, Brush.linearGradient(listOf(Pink, PinkSoft.copy(alpha = 0.5f))), RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("📣 ", fontSize = 15.sp)
                    Text(
                        text = item.title.ifBlank { "Absolution" }.uppercase(),
                        color = PinkSoft,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (item.body.isNotBlank()) {
                    Text(item.body, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { Announcements.dismiss() }) {
                        Text("GOT IT", color = Pink, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    }
                }
            }
        }
    }
}
