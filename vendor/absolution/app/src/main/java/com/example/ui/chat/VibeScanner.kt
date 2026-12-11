package com.example.ui.chat

import com.example.chat.ChatEngine
import com.example.chat.ChatMessage
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * 🛰️ Multi-message Vibe Scanner. It replaces the old one-message "😎 Cool / 💀 Savage" popups.
 *
 * It reads a rolling window of the last [WINDOW] human messages and scores four signals:
 *  - **momentum**: how fast the room is moving (messages per minute across the window)
 *  - **tension**: beef, roasts, arguing and shouting, weighted by people answering each other
 *  - **humor**: laughter spread across people
 *  - **loyalty**: respect, support and teaming up
 *
 * It only intervenes at real PEAKS: a multi-message roast exchange, a group hype streak, a
 * betrayal, a topic shift, teaming up, a knockout. A global cooldown plus per-kind cooldowns
 * mean a normal message never gets a badge, and nothing ever fires back-to-back.
 *
 * It also drives the GTA HUD:
 *  - ⭐ [wanted] (0–5) rises with beef, roasting and chaos, and cools slowly in chill chat.
 *  - 💚 [respect] ($AURA) ticks up for funny moments, teaming up and wins.
 *
 * Pure Kotlin, so it can be unit-tested: no Android, and the clock is injectable.
 */
class VibeScanner(private val clock: () -> Long = { System.currentTimeMillis() }) {

    data class Reading(val momentum: Float, val tension: Float, val humor: Float, val loyalty: Float) {
        companion object { val CALM = Reading(0f, 0f, 0f, 0f) }
    }

    enum class PeakKind { ROAST_EXCHANGE, HYPE_STREAK, BETRAYAL, TOPIC_SHIFT, TEAM_UP, SUPPORT, KNOCKOUT }

    /** Star tier the HUD just ENTERED (upwards). The stage plays the matching GTA set-piece. */
    enum class Tier { CRUISING, PURSUIT, FIVE_STAR }

    data class Peak(
        val kind: PeakKind,
        /** The message the moment is about (bubble the mobs aim at). */
        val targetId: String,
        val reading: Reading,
        val winnerSender: String? = null,
        val loserSender: String? = null,
        val winnerMsgId: String? = null,
        val loserMsgId: String? = null,
        val auraDelta: Int = 0
    )

    data class Beat(val peak: Peak?, val tier: Tier?, val wanted: Float, val respect: Long, val reading: Reading)

    var wanted: Float = 0f
        private set
    var respect: Long = 0L
        private set
    var reading: Reading = Reading.CALM
        private set

    private val seen = LinkedHashSet<String>()
    private val window = ArrayDeque<ChatMessage>()
    private val lastKindAt = HashMap<PeakKind, Long>()
    private var lastPeakAt = 0L
    private var lastHeatAt = 0L
    private var lastTierAt = HashMap<Tier, Long>()
    private var lastTickAt = 0L

    fun restore(wanted: Float, respect: Long) {
        this.wanted = wanted.coerceIn(0f, 5f)
        this.respect = respect.coerceAtLeast(0L)
    }

    /** Mark history as already seen (opening a chat must never replay old peaks). */
    fun prime(history: List<ChatMessage>) {
        history.forEach { seen.add(it.id) }
        history.filter(::isHuman).takeLast(WINDOW).forEach { window.addLast(it) }
        trimSeen()
    }

    fun addRespect(amount: Int) {
        respect = (respect + amount).coerceIn(0L, 999_999L)
    }

    /**
     * Feed the full thread whenever it changes. Returns a [Beat] when the HUD moved or a
     * peak / tier set-piece should play, otherwise null.
     */
    fun feed(messages: List<ChatMessage>): Beat? {
        val fresh = messages.filter { seen.add(it.id) }
        trimSeen()
        val human = fresh.filter(::isHuman)
        if (human.isEmpty()) return null
        val now = clock()
        val starsBefore = stars()
        val respectBefore = respect
        for (m in human) {
            window.addLast(m)
            while (window.size > WINDOW) window.removeFirst()
            val c = MaginInstinct.cues(m.text)
            // ⭐ heat in, slow cool-down on chill messages.
            var dw = 0f
            if (c.roast) dw += 0.42f + c.savage * 0.5f
            if (c.argue) dw += 0.34f
            if (c.cap) dw += 0.18f
            if (c.betray) dw += 0.7f
            if (dw > 0f) lastHeatAt = now else dw = if (c.respect || c.laugh) -0.28f else -0.14f
            wanted = (wanted + dw).coerceIn(0f, 5f)
            // 💚 small ticks for good vibes (the big ones come from peaks).
            if (c.laugh) addRespect(10)
            if (c.respect) addRespect(15)
            if (c.hype) addRespect(5)
        }
        reading = read(window.toList(), now)
        val peak = detectPeak(human.last(), now)
        if (peak != null) {
            lastPeakAt = now
            lastKindAt[peak.kind] = now
            if (peak.auraDelta != 0) addRespect(peak.auraDelta)
            when (peak.kind) {
                PeakKind.ROAST_EXCHANGE -> wanted = min(5f, wanted + 0.6f)
                PeakKind.BETRAYAL -> wanted = min(5f, wanted + 0.8f)
                PeakKind.KNOCKOUT -> Unit
                else -> wanted = max(0f, wanted - 0.4f)
            }
        }
        var tier: Tier? = null
        val starsAfter = stars()
        if (peak?.kind == PeakKind.KNOCKOUT) {
            tier = Tier.FIVE_STAR
            lastTierAt[Tier.FIVE_STAR] = now
            wanted = 1.6f // the dust settles after a knockout, back to cruising
        } else if (starsAfter > starsBefore) {
            val t = when {
                starsAfter >= 5 -> null // five stars only ever pays off with a knockout peak
                starsAfter >= 3 -> Tier.PURSUIT
                starsAfter >= 1 -> Tier.CRUISING
                else -> null
            }
            if (t != null && now - (lastTierAt[t] ?: 0L) >= tierCooldown(t)) {
                tier = t
                lastTierAt[t] = now
            }
        }
        val moved = starsAfter != starsBefore || respect != respectBefore
        return if (peak != null || tier != null || moved) Beat(peak, tier, wanted, respect, reading) else null
    }

    /** Time-based cool-down: about one star every 2 minutes once the beef stops. */
    fun tick(): Boolean {
        val now = clock()
        val dt = if (lastTickAt == 0L) 0L else now - lastTickAt
        lastTickAt = now
        if (dt <= 0L || wanted <= 0f || now - lastHeatAt < 30_000L) return false
        val before = wanted
        wanted = max(0f, wanted - dt / 120_000f)
        return floor(before) != floor(wanted)
    }

    fun stars(): Int = floor(wanted + 1e-4f).toInt().coerceIn(0, 5)

    // ------------------------------------------------------------------ analysis

    private fun read(w: List<ChatMessage>, now: Long): Reading {
        if (w.isEmpty()) return Reading.CALM
        val n = w.size.toFloat()
        val cues = w.map { MaginInstinct.cues(it.text) }
        val spanMin = max(0.25f, (w.last().timestampMillis - w.first().timestampMillis) / 60_000f)
        val momentum = (n / spanMin / 8f).coerceIn(0f, 1f)
        var switches = 0
        for (i in 1 until w.size) if (cues[i].heat && cues[i - 1].heat && w[i].senderId != w[i - 1].senderId) switches++
        // 🔥 Savage roasts weigh more than a stray "cope" (crafted roasts used to read as chill).
        val tension = ((cues.count { it.heat } + 1.5f * cues.count { it.betray } + switches + cues.sumOf { it.savage.toDouble() }.toFloat()) / n).coerceIn(0f, 1f)
        val laughSenders = w.filterIndexed { i, _ -> cues[i].laugh || cues[i].hype }.map { it.senderId }.toSet().size
        val humor = ((cues.count { it.laugh } + 0.5f * cues.count { it.hype }) / n * (if (laughSenders >= 2) 1.3f else 0.8f)).coerceIn(0f, 1f)
        val loyalty = ((cues.count { it.respect } + 0.6f * cues.count { it.cool }) / n).coerceIn(0f, 1f)
        return Reading(momentum, tension, humor, loyalty)
    }

    private fun ready(kind: PeakKind, now: Long): Boolean {
        val globalGap = if (kind == PeakKind.KNOCKOUT) 8_000L else GLOBAL_COOLDOWN_MS
        if (now - lastPeakAt < globalGap) return false
        return now - (lastKindAt[kind] ?: 0L) >= kindCooldown(kind)
    }

    private fun detectPeak(newest: ChatMessage, now: Long): Peak? {
        val w = window.toList()
        if (w.size < 3) return null
        val cues = w.map { MaginInstinct.cues(it.text) }
        val recent = w.takeLast(8)
        val rc = cues.takeLast(8)
        val heatIdx = rc.indices.filter { rc[it].heat }
        val heatSenders = heatIdx.map { recent[it].senderId }.toSet()
        var alternations = 0
        for (k in 1 until heatIdx.size) if (recent[heatIdx[k]].senderId != recent[heatIdx[k - 1]].senderId) alternations++
        val exchange = heatIdx.size >= 3 && heatSenders.size >= 2 && alternations >= 1

        // 1) KNOCKOUT: a real roast exchange, the last roaster got laughs from somebody else and
        //    the opponent did not fire back, or the beef simply maxed out the stars.
        if (exchange && ready(PeakKind.KNOCKOUT, now)) {
            val lastRoastI = rc.indices.lastOrNull { rc[it].roast }
            if (lastRoastI != null) {
                val winner = recent[lastRoastI]
                val loserMsg = recent.subList(0, lastRoastI).lastOrNull { m -> m.senderId != winner.senderId && MaginInstinct.cues(m.text).heat }
                val after = recent.drop(lastRoastI + 1)
                val crowd = after.count { it.senderId != winner.senderId && MaginInstinct.cues(it.text).laugh }
                val loserFiredBack = loserMsg != null && after.any { it.senderId == loserMsg.senderId && MaginInstinct.cues(it.text).heat }
                val decisive = heatIdx.size >= 4 && ((crowd >= 1 && !loserFiredBack) || wanted >= 4.6f)
                if (loserMsg != null && decisive) {
                    return Peak(
                        PeakKind.KNOCKOUT, winner.id, reading,
                        winnerSender = winner.senderId, loserSender = loserMsg.senderId,
                        winnerMsgId = winner.id, loserMsgId = loserMsg.id, auraDelta = 450
                    )
                }
            }
        }
        // 2) BETRAYAL: explicit "snake / traitor", or somebody who was showing love in this window
        //    now turns heat on the same room.
        val nc = MaginInstinct.cues(newest.text)
        if (ready(PeakKind.BETRAYAL, now)) {
            val wasLoyal = w.dropLast(1).any { it.senderId == newest.senderId && MaginInstinct.cues(it.text).let { c -> c.respect } }
            val senders = w.map { it.senderId }.toSet().size
            if (nc.betray || (wasLoyal && nc.roast && senders >= 2 && reading.tension >= 0.3f)) {
                return Peak(PeakKind.BETRAYAL, newest.id, reading)
            }
        }
        // 3) ROAST EXCHANGE: several back-and-forth roasts between at least two people.
        if (exchange && rc.count { it.roast } >= 2 && ready(PeakKind.ROAST_EXCHANGE, now)) {
            val target = recent[heatIdx.last()]
            return Peak(PeakKind.ROAST_EXCHANGE, target.id, reading, winnerSender = target.senderId, winnerMsgId = target.id, auraDelta = 60)
        }
        // 4) HYPE STREAK: at least 4 of the last 6 are laughs/hype, from at least two people.
        val last6 = w.takeLast(6)
        val c6 = cues.takeLast(6)
        val hypeIdx = c6.indices.filter { c6[it].laugh || c6[it].hype }
        if (hypeIdx.size >= 4 && hypeIdx.map { last6[it].senderId }.toSet().size >= 2 && ready(PeakKind.HYPE_STREAK, now)) {
            // The joke that started it is the star.
            val star = last6.firstOrNull { m -> !MaginInstinct.cues(m.text).laugh } ?: last6[hypeIdx.first()]
            return Peak(PeakKind.HYPE_STREAK, star.id, reading, winnerSender = star.senderId, auraDelta = 150)
        }
        // 5) SUPPORT: someone is genuinely down (2+ sad messages), not a passing "sad".
        val sadBySender = w.filter { MaginInstinct.cues(it.text).sad }.groupingBy { it.senderId }.eachCount()
        if (nc.sad && (sadBySender[newest.senderId] ?: 0) >= 2 && ready(PeakKind.SUPPORT, now)) {
            return Peak(PeakKind.SUPPORT, newest.id, reading)
        }
        // 6) TEAM UP: respect/love bouncing between at least two people.
        val loyalIdx = c6.indices.filter { c6[it].respect }
        if (loyalIdx.size >= 3 && loyalIdx.map { last6[it].senderId }.toSet().size >= 2 && ready(PeakKind.TEAM_UP, now)) {
            return Peak(PeakKind.TEAM_UP, last6[loyalIdx.last()].id, reading, auraDelta = 100)
        }
        // 7) TOPIC SHIFT: an explicit pivot, or a hard vocabulary break after a coherent stretch.
        if (w.size >= 5 && ready(PeakKind.TOPIC_SHIFT, now) && (nc.shift || vocabularyBreak(w))) {
            return Peak(PeakKind.TOPIC_SHIFT, newest.id, reading)
        }
        return null
    }

    private fun vocabularyBreak(w: List<ChatMessage>): Boolean {
        if (w.size < 7) return false
        val before = words(w.dropLast(2).takeLast(6))
        val after = words(w.takeLast(2))
        if (before.size < 14 || after.size < 6) return false
        val shared = after.count { it in before }
        return shared == 0
    }

    private fun words(ms: List<ChatMessage>): Set<String> = ms.flatMap { m ->
        m.text.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 4 && it !in STOP }
    }.toSet()

    private fun isHuman(m: ChatMessage): Boolean =
        m.senderId != ChatEngine.MAGIN_ID && m.text.isNotBlank() && !isImageMessage(m.text) && !m.text.startsWith("⟦ABX:")

    private fun trimSeen() {
        while (seen.size > 600) seen.remove(seen.first())
    }

    companion object {
        const val WINDOW = 10
        /** No two interventions within this gap (knockouts excepted, they have their own). */
        const val GLOBAL_COOLDOWN_MS = 25_000L

        fun kindCooldown(k: PeakKind): Long = when (k) {
            PeakKind.KNOCKOUT -> 180_000L
            PeakKind.ROAST_EXCHANGE -> 60_000L
            PeakKind.HYPE_STREAK -> 90_000L
            PeakKind.BETRAYAL -> 120_000L
            PeakKind.TOPIC_SHIFT -> 150_000L
            PeakKind.TEAM_UP -> 120_000L
            PeakKind.SUPPORT -> 180_000L
        }

        fun tierCooldown(t: Tier): Long = when (t) {
            Tier.CRUISING -> 60_000L
            Tier.PURSUIT -> 50_000L
            Tier.FIVE_STAR -> 180_000L
        }

        private val STOP = setOf(
            "that", "this", "with", "have", "what", "your", "just", "like", "they", "them", "then", "there",
            "were", "will", "would", "about", "from", "when", "yeah", "okay", "really", "know", "dont", "thats",
            "it's", "it’s", "been", "some", "more", "want", "here", "only", "even", "also", "much", "very"
        )
    }
}
