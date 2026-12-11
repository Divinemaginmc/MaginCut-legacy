package com.example.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.magin.MaginEmotion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * ⚡ World & Emotion Director: a quick-trigger grid to launch any GTA stunt, Minecraft activity or
 * any of the 16 emotions on the 3D stage at 60 fps. It opens from the chat header and from
 * Settings, and is hosted app-wide (see [WorldDirectorHost]) so the 3D layer always renders above it.
 */
object WorldDirector {
    /** Where triggers aim inside the open chat (all values in root px). */
    data class Target(
        val messageId: String?,
        val rect: Rect?,
        val outgoing: Boolean,
        val otherId: String?,
        val otherRect: Rect?,
        val visibleRects: List<Rect>,
        val headerPx: Float,
        val inputPx: Float,
        val sound: Boolean
    )

    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open.asStateFlow()

    @Volatile var chatTarget: (() -> Target?)? = null

    fun show() { _open.value = true }
    fun hide() { _open.value = false }
    fun toggle() { _open.value = !_open.value }

    enum class Kind { GTA, ACTIVITY, EMOTION }

    data class Trigger(
        val id: String,
        val label: String,
        val kind: Kind,
        val event: String,
        val savage: Boolean = false,
        val emote: Emote? = null,
        val cameo: String? = null
    )

    /** One of the 16 emotions: which mob performs it, how, in what colour, with what sound. */
    data class Emote(
        val name: String,
        val emoji: String,
        val mob: String,
        val color: Long,
        val anim: String,
        val snd: String,
        val core: MaginEmotion.Emotion,
        val line: String
    )

    val EMOTIONS: List<Emote> = listOf(
        Emote("Joy", "😄", "allay", 0xFFFFD93D, "bounce", "giggle", MaginEmotion.Emotion.JOY, "Joy at 60fps. You're welcome."),
        Emote("Trust", "🤝", "golem", 0xFF8BE36B, "nod", "clank", MaginEmotion.Emotion.TRUST, "The Golem trusts you. I'm still reviewing."),
        Emote("Fear", "😨", "villager", 0xFF2FBF7A, "shiver", "hrmm", MaginEmotion.Emotion.FEAR, "The villager is terrified. Relatable, around me."),
        Emote("Surprise", "😲", "allay", 0xFF33C3F0, "spin", "sparkle", MaginEmotion.Emotion.SURPRISE, "Plot twist. I saw it coming, naturally."),
        Emote("Sadness", "😔", "villager", 0xFF4D7CFE, "slump", "hrmm", MaginEmotion.Emotion.SADNESS, "Sad villager. Even pixels have feelings."),
        Emote("Disgust", "🙄", "villager", 0xFFB06CFF, "nod", "hrmm", MaginEmotion.Emotion.DISGUST, "That eye roll was rendered in 4K disdain."),
        Emote("Anger", "😤", "warden", 0xFFFF4D4D, "stomp", "roar", MaginEmotion.Emotion.ANGER, "The Warden is furious. Whisper your apologies."),
        Emote("Anticipation", "👀", "skeleton", 0xFFFF9A3D, "nod", "creak", MaginEmotion.Emotion.ANTICIPATION, "Something's coming. The Skeleton has the bow ready."),
        Emote("Love", "😍", "wolf", 0xFFFF5FA2, "bounce", "woof", MaginEmotion.Emotion.JOY, "The wolf is in love. Disgustingly adorable."),
        Emote("Pride", "😏", "wolf", 0xFFFFC93C, "spin", "victory", MaginEmotion.Emotion.JOY, "Pride, modeled after me. Obviously."),
        Emote("Hype", "🔥", "creeper", 0xFFFF7A1A, "bounce", "bounceBeat", MaginEmotion.Emotion.ANTICIPATION, "The Creeper is hyped. Stand back."),
        Emote("Chill", "😎", "wolf", 0xFF2EF2E2, "nod", "sparkle", MaginEmotion.Emotion.TRUST, "Ice cold. Barely MAGIN-X tier, but close."),
        Emote("Confused", "🤔", "villager", 0xFFC9A0FF, "spin", "hrmm", MaginEmotion.Emotion.SURPRISE, "Confusion detected. Not mine, I'm never confused."),
        Emote("Jealous", "😒", "creeper", 0xFF7DFF3A, "shiver", "hiss", MaginEmotion.Emotion.DISGUST, "Green with envy. The Creeper was already green."),
        Emote("Embarrassed", "😳", "allay", 0xFFFF8FA3, "shiver", "squeak", MaginEmotion.Emotion.FEAR, "Blushing allay. Somebody saw your search history."),
        Emote("Savage", "💀", "warden", 0xFF9B1C31, "stomp", "thud", MaginEmotion.Emotion.ANGER, "Savage mode. The Warden brought a mic to drop.")
    )

    val GTA: List<Trigger> = listOf(
        Trigger("lowrider", "🛒 Lowrider", Kind.GTA, "LOWRIDER"),
        Trigger("sirens", "🚨 Sirens", Kind.GTA, "SIRENS"),
        Trigger("heli", "🚁 Heli Light", Kind.GTA, "HELI_SPOTLIGHT"),
        Trigger("chase", "🗿 Golem Chase", Kind.GTA, "GOLEM_CHASE"),
        Trigger("pursuit", "⭐⭐⭐ Pursuit", Kind.GTA, "GTA_PURSUIT"),
        Trigger("hiss", "💣 Creeper Hiss", Kind.GTA, "CREEPER_HISS"),
        Trigger("wasted", "☠️ WASTED", Kind.GTA, "GTA_WASTED"),
        Trigger("passed", "🏆 Mission Passed", Kind.GTA, "MISSION_PASSED"),
        Trigger("finisher", "⭐⭐⭐⭐⭐ Finisher", Kind.GTA, "GTA_FINISHER")
    )

    val ACTIVITIES: List<Trigger> = listOf(
        Trigger("roast", "🔥 Roast", Kind.ACTIVITY, "ROAST_WIN"),
        Trigger("savage", "💀 Savage Roast", Kind.ACTIVITY, "ROAST_WIN", savage = true),
        Trigger("shades", "😎 Wolf Shades", Kind.ACTIVITY, "COOL_VIBE"),
        Trigger("skeleton", "🏹 Skeleton Fix", Kind.ACTIVITY, "SKELETON_FIX"),
        Trigger("topic", "🐉 Topic Shift", Kind.ACTIVITY, "TOPIC_SHIFT"),
        Trigger("cap", "🧢 Cap Check", Kind.ACTIVITY, "CAP_DETECTED"),
        Trigger("respect", "🌹 Respect", Kind.ACTIVITY, "RESPECT"),
        Trigger("laugh", "😂 Hype Laugh", Kind.ACTIVITY, "HYPE_LAUGH"),
        Trigger("support", "💙 Support", Kind.ACTIVITY, "EMOTIONAL_SUPPORT"),
        Trigger("argue", "⚔️ Duel", Kind.ACTIVITY, "ARGUMENT"),
        Trigger("dragon", "🐲 Dragon", Kind.ACTIVITY, "DRAGON_FLYBY"),
        Trigger("chest", "🎁 Chest", Kind.ACTIVITY, "CHEST_DROP"),
        Trigger("xp", "🟢 XP Burst", Kind.ACTIVITY, "XP_BURST"),
        Trigger("victory", "🏆 Victory", Kind.ACTIVITY, "VICTORY"),
        Trigger("warden", "🫀 Warden Walk", Kind.ACTIVITY, "CAMEO", cameo = "warden"),
        Trigger("allay", "💙 Allay Visit", Kind.ACTIVITY, "CAMEO", cameo = "allay"),
        Trigger("villager", "🟫 Villager", Kind.ACTIVITY, "CAMEO", cameo = "villager"),
        // 🧬 Living mobs: autonomous scenes (MobStage.cameo → Mobs.skit for these names)
        Trigger("sk_boom", "🫀 Sonic Boom", Kind.ACTIVITY, "CAMEO", cameo = "boom"),
        Trigger("sk_foam", "🎯 Foam Arrow Chase", Kind.ACTIVITY, "CAMEO", cameo = "foam"),
        Trigger("sk_ender", "🟣 Enderman Vault", Kind.ACTIVITY, "CAMEO", cameo = "ender"),
        Trigger("sk_hrmm", "🤨 HRMMM?!", Kind.ACTIVITY, "CAMEO", cameo = "hrmm"),
        Trigger("sk_gossip", "🤫 Gossip", Kind.ACTIVITY, "CAMEO", cameo = "gossip"),
        Trigger("sk_kneel", "🌹 Golem Poppy", Kind.ACTIVITY, "CAMEO", cameo = "kneel"),
        Trigger("sk_orbit", "🎵 Allay Orbit", Kind.ACTIVITY, "CAMEO", cameo = "orbit"),
        Trigger("sk_coop", "🎮 Couch Co-op", Kind.ACTIVITY, "CAMEO", cameo = "coop"),
        Trigger("sk_anvil", "⚒️ Anvil Craft", Kind.ACTIVITY, "CAMEO", cameo = "anvil"),
        Trigger("sk_xp", "⛏️ XP Mining", Kind.ACTIVITY, "CAMEO", cameo = "xp"),
        Trigger("sk_selfie", "📸 Creeper Selfie", Kind.ACTIVITY, "CAMEO", cameo = "selfie"),
        Trigger("sk_tnt", "🧨 TNT Confetti", Kind.ACTIVITY, "CAMEO", cameo = "tnt"),
        Trigger("sk_hype", "🎆 Creeper Hype", Kind.ACTIVITY, "CAMEO", cameo = "creeperHype"),
        Trigger("sk_circle", "🐉 Dragon Circle", Kind.ACTIVITY, "CAMEO", cameo = "dragonCircle"),
        Trigger("sk_peek", "👀 Dragon Peek", Kind.ACTIVITY, "CAMEO", cameo = "dragonPeek"),
        Trigger("sk_sniff", "👃 Warden Sniff", Kind.ACTIVITY, "CAMEO", cameo = "sniff"),
        Trigger("sk_sleep", "😴 Sleepy Time", Kind.ACTIVITY, "CAMEO", cameo = "sleep"),
        Trigger("sk_dance", "🕺 Allay Dance", Kind.ACTIVITY, "CAMEO", cameo = "dance")
    )

    val EMOTION_TRIGGERS: List<Trigger> = EMOTIONS.map { Trigger("emo_${it.name}", "${it.emoji} ${it.name}", Kind.EMOTION, "EMOTE", emote = it) }

    /** Fire [t] on the stage, aimed at the newest bubble in the open chat (or mid-screen). */
    fun fire(t: Trigger, fallbackHeader: Float, fallbackInput: Float, fallbackSound: Boolean) {
        val tg = runCatching { chatTarget?.invoke() }.getOrNull()
        val header = tg?.headerPx ?: fallbackHeader
        val input = tg?.inputPx ?: fallbackInput
        val sound = tg?.sound ?: fallbackSound
        if (t.cameo != null) {
            MobStage.cameo(t.cameo)
            MaginCheer.onActivity("EMOTE", null)
            return
        }
        val extra = JSONObject()
        when (t.event) {
            "GTA_FINISHER" -> {
                extra.put("loserId", tg?.otherId ?: tg?.messageId.orEmpty())
                extra.put("winnerId", tg?.messageId.orEmpty())
                (tg?.otherRect ?: tg?.rect)?.let { extra.put("loserRect", it) }
                tg?.rect?.let { extra.put("winnerRect", it) }
                GtaHud.addRespect(450)
            }
            "MISSION_PASSED" -> GtaHud.addRespect(200)
        }
        val e = t.emote
        if (e != null) {
            extra.put("mob", e.mob).put("color", String.format("#%06X", (e.color and 0xFFFFFF)))
                .put("anim", e.anim).put("snd", e.snd)
            runCatching { MaginEmotion.feel(e.core, 0.05f, "Director: ${e.name} on demand.") }
        }
        val ev = runCatching { RefereeEvent.valueOf(t.event) }.getOrNull()
        MobStage.play(
            event = t.event,
            messageId = tg?.messageId,
            rectPx = tg?.rect,
            side = if (tg?.outgoing == true) "right" else "left",
            headerPx = header,
            inputPx = input,
            sign = null,
            aura = when (t.event) {
                "GTA_FINISHER" -> 450
                "MISSION_PASSED" -> 200
                else -> ev?.let { auraFor(it) }?.coerceAtLeast(0) ?: 0
            },
            savage = t.savage,
            sound = sound,
            emoji = e?.emoji,
            extra = extra.takeIf { it.length() > 0 },
            rectsPx = if (t.event == "HELI_SPOTLIGHT" || t.event == "GTA_PURSUIT") tg?.visibleRects.orEmpty() else emptyList(),
            cheer = e == null
        )
        // Manual triggers always get their commentary line (cooldown skipped).
        if (e != null) MaginCheer.say(e.line, MaginCheer.Tone.CHEER, force = true)
        else MaginCheer.POOLS[t.event]?.let { MaginCheer.say(MaginCheer.pick(it), toneFor(t.event), force = true) }
        when (t.event) {
            "GTA_WASTED" -> GtaHud.showWasted(tg?.messageId.orEmpty())
            "MISSION_PASSED" -> GtaHud.showPassed(tg?.messageId.orEmpty(), 200)
        }
    }

    private fun toneFor(ev: String) = when (ev) {
        "GTA_PURSUIT", "SIRENS", "HELI_SPOTLIGHT", "GOLEM_CHASE" -> MaginCheer.Tone.SCANNER
        "MISSION_PASSED", "GTA_FINISHER", "VICTORY" -> MaginCheer.Tone.GOLD
        "GTA_WASTED", "ROAST_WIN", "CAP_DETECTED" -> MaginCheer.Tone.ROAST
        "LOWRIDER" -> MaginCheer.Tone.DRY
        else -> MaginCheer.Tone.CHEER
    }
}

/** Header pill that opens the drawer. */
@Composable
fun WorldDirectorPill(modifier: Modifier = Modifier) {
    val open by WorldDirector.open.collectAsState()
    Text(
        text = if (open) "⚡ ✕" else "⚡",
        color = if (open) ChatNeon.Cyan else ChatNeon.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(ChatNeon.Glass)
            .border(0.8.dp, if (open) ChatNeon.Cyan.copy(alpha = 0.7f) else ChatNeon.GlassBorder, RoundedCornerShape(50))
            .clickable { WorldDirector.toggle() }
            .padding(horizontal = 9.dp, vertical = 4.dp)
            .testTag("world_director_pill")
    )
}

/**
 * App-wide host. Place once at the root (MainActivity). Outside a chat it wakes the 3D stage in
 * preview mode so triggers still render, and puts it back to sleep on close.
 */
@Composable
fun WorldDirectorHost() {
    val open by WorldDirector.open.collectAsState()
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenH = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val panelPx = with(density) { 330.dp.toPx() }
    val headerPx = with(density) { 96.dp.toPx() }
    if (open) {
        DisposableEffect(Unit) {
            val previewing = WorldDirector.chatTarget == null || !MobStage.isActive
            if (previewing) {
                context.findActivity()?.let { MobStage.attach(it) }
                MobStage.setActive(true)
                MobStage.layout(headerPx, (screenH - panelPx).coerceAtLeast(headerPx + 200f), ChatFxPrefs.sound(context))
            }
            onDispose { if (previewing && WorldDirector.chatTarget == null) MobStage.setActive(false) }
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = open,
            enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = 600f)) { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            DirectorPanel(
                fallbackHeader = headerPx,
                fallbackInput = (screenH - panelPx).coerceAtLeast(headerPx + 200f),
                fallbackSound = ChatFxPrefs.sound(context)
            )
        }
    }
}

@Composable
private fun DirectorPanel(fallbackHeader: Float, fallbackInput: Float, fallbackSound: Boolean) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var voice by remember { mutableStateOf(MaginCheer.voiceOn(context)) }
    var banner by remember { mutableStateOf(MaginCheer.bannerOn(context)) }
    var hud by remember { mutableStateOf(GtaHud.hudOn(context)) }
    val items = when (tab) {
        0 -> WorldDirector.GTA
        1 -> WorldDirector.ACTIVITIES
        else -> WorldDirector.EMOTION_TRIGGERS
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(Brush.verticalGradient(listOf(Color(0xF0140A24), Color(0xF8080512))))
            .border(1.dp, Brush.horizontalGradient(listOf(ChatNeon.Pink, ChatNeon.Cyan)), RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            // Swallow taps on the panel background so they don't reach the chat underneath.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("world_director_drawer")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⚡ World & Emotion Director", color = ChatNeon.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(
                "✕", color = ChatNeon.TextMid, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { WorldDirector.hide() }.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("🚨 GTA", "⛏️ Activities", "🎭 16 Emotions").forEachIndexed { i, label ->
                val sel = tab == i
                Text(
                    label,
                    color = if (sel) Color.Black else ChatNeon.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (sel) ChatNeon.Cyan else ChatNeon.Glass)
                        .clickable { tab = i }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("director_tab_$i")
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 4.dp),
            modifier = Modifier.fillMaxWidth().heightIn(max = 210.dp)
        ) {
            items(items, key = { it.id }) { t ->
                val tint = t.emote?.let { Color(it.color) } ?: if (t.kind == WorldDirector.Kind.GTA) Color(0xFF6BBF3A) else ChatNeon.Pink
                Text(
                    text = t.label,
                    color = ChatNeon.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.30f), Color.White.copy(alpha = 0.04f))))
                        .border(0.8.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .clickable { WorldDirector.fire(t, fallbackHeader, fallbackInput, fallbackSound) }
                        .padding(horizontal = 6.dp, vertical = 10.dp)
                        .testTag("director_${t.id}")
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DirectorToggle("🗣️ Deep voice", voice) { voice = it; MaginCheer.setVoiceOn(context, it) }
            DirectorToggle("💬 Cheers", banner) { banner = it; MaginCheer.setBannerOn(context, it) }
            DirectorToggle("⭐ HUD", hud) { hud = it; GtaHud.setHudOn(context, it) }
        }
    }
}

@Composable
private fun DirectorToggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = ChatNeon.TextMid, fontSize = 11.sp)
        Spacer(Modifier.width(2.dp))
        Switch(
            checked = on,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = ChatNeon.Pink, checkedThumbColor = Color.White),
            modifier = Modifier.graphicsLayerScale(0.72f)
        )
    }
}

private fun Modifier.graphicsLayerScale(s: Float): Modifier = this.graphicsLayer { scaleX = s; scaleY = s }
