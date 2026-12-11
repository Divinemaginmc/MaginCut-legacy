package com.example.social

import android.content.Context
import com.example.ai.magin.MaginMsg
import com.example.ai.magin.MaginPersona
import com.example.ai.magin.MaginTier
import com.example.ai.magin.MaginX
import com.example.chat.ChatEngine
import com.example.chat.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * In-chat games refereed by the phone that started them (MAGIN-X speaks for everyone):
 *
 *  • `/trivia` — MAGIN-X asks; the first correct answer typed in chat wins +50 XP + an XP-orb burst.
 *  • `/roastbattle @user` — 3 rounds, fiery banner per round, MAGIN-X judges, Warden boom, +150 Aura.
 */
object ChatGames {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = ConcurrentHashMap<String, Job>()

    private val _active = MutableStateFlow<Map<String, String>>(emptyMap())
    /** conversationId → "trivia" | "roastbattle" while a chat game runs (UI hint). */
    val active: StateFlow<Map<String, String>> = _active.asStateFlow()

    private data class Q(val q: String, val answers: List<String>)

    private val BANK = listOf(
        Q("What block do you need to build a Nether portal?", listOf("obsidian")),
        Q("How many hearts does a Minecraft player have by default?", listOf("10", "ten")),
        Q("What mob drops Ender Pearls?", listOf("enderman", "endermen")),
        Q("Which planet is known as the Red Planet?", listOf("mars")),
        Q("What is the capital of Japan?", listOf("tokyo")),
        Q("In what game do you catch Pokémon with a Poké Ball?", listOf("pokemon", "pokémon")),
        Q("What colour do you get by mixing blue and yellow?", listOf("green")),
        Q("Who is the plumber hero of Nintendo?", listOf("mario", "super mario")),
        Q("What is 7 × 8?", listOf("56", "fifty six")),
        Q("What is the largest ocean on Earth?", listOf("pacific", "pacific ocean")),
        Q("What gas do plants absorb from the air?", listOf("co2", "carbon dioxide")),
        Q("Which company makes the PlayStation?", listOf("sony")),
        Q("What is the fastest land animal?", listOf("cheetah")),
        Q("What is the hardest natural material?", listOf("diamond", "diamonds")),
        Q("Which game features the Ender Dragon?", listOf("minecraft")),
        Q("How many sides does a hexagon have?", listOf("6", "six")),
        Q("What is the chemical symbol for gold?", listOf("au")),
        Q("In which country are the pyramids of Giza?", listOf("egypt")),
        Q("What is the boiling point of water in °C?", listOf("100", "one hundred")),
        Q("Which battle royale has a \"Battle Bus\"?", listOf("fortnite")),
        Q("Who painted the Mona Lisa?", listOf("da vinci", "leonardo da vinci", "leonardo")),
        Q("What is the square root of 144?", listOf("12", "twelve")),
        Q("Which animal is known as the King of the Jungle?", listOf("lion")),
        Q("What is the main language spoken in Brazil?", listOf("portuguese")),
        Q("How many players are on a football (soccer) team on the field?", listOf("11", "eleven")),
        Q("What is the smallest planet in our solar system?", listOf("mercury")),
        Q("Which hedgehog runs fast in SEGA games?", listOf("sonic")),
        Q("What is frozen water called?", listOf("ice")),
        Q("Which mob explodes and hisses in Minecraft?", listOf("creeper")),
        Q("What year did World War II end?", listOf("1945")),
        Q("Which ninja anime features Naruto Uzumaki?", listOf("naruto")),
        Q("What is the largest continent?", listOf("asia")),
        Q("How many minutes are in an hour?", listOf("60", "sixty")),
        Q("What is the capital of Kenya?", listOf("nairobi")),
        Q("What currency is used in the United Kingdom?", listOf("pound", "pounds", "pound sterling", "gbp")),
        Q("What do bees make?", listOf("honey")),
        Q("Which game has Master Chief?", listOf("halo")),
        Q("What is H2O?", listOf("water")),
        Q("Which ore glows red in Minecraft caves?", listOf("redstone")),
        Q("How many legs does a spider have?", listOf("8", "eight")),
        Q("Which tool mines obsidian in Minecraft?", listOf("diamond pickaxe", "netherite pickaxe", "pickaxe")),
        Q("What is the tallest mountain on Earth?", listOf("everest", "mount everest")),
        Q("Which social app is known for short vertical videos with a music note logo?", listOf("tiktok")),
        Q("What is 15 + 27?", listOf("42", "forty two")),
        Q("Which superhero is from Wakanda?", listOf("black panther")),
        Q("Which element has the symbol O?", listOf("oxygen")),
        Q("What do you call a baby cat?", listOf("kitten")),
        Q("Which game is about crewmates and impostors?", listOf("among us")),
        Q("What is the longest river in Africa?", listOf("nile", "the nile")),
        Q("How many days are in a leap year?", listOf("366")),
        Q("Which instrument has 88 keys?", listOf("piano")),
        Q("What shape has three sides?", listOf("triangle"))
    )

    fun isCommand(text: String): Boolean {
        val t = text.trim().lowercase()
        return t == "/trivia" || t.startsWith("/trivia ") || t.startsWith("/roastbattle") || t == "/arcade"
    }

    fun busy(conversationId: String): Boolean = running[conversationId]?.isActive == true

    private fun setActive(conv: String, kind: String?) {
        _active.value = if (kind == null) _active.value - conv else _active.value + (conv to kind)
    }

    // ------------------------------------------------------------------ answer matching

    private fun norm(s: String): String = s.lowercase()
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\b(the|a|an)\\b"), " ")
        .replace(Regex("\\s+"), " ").trim()

    private fun lev(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        return d[a.length][b.length]
    }

    fun isCorrect(answer: String, accepted: List<String>): Boolean {
        val a = norm(answer)
        if (a.isEmpty() || a.length > 60) return false
        return accepted.any { x ->
            val b = norm(x)
            if (a == b) return@any true
            // "it's obsidian" / "obsidian!!" also count
            if (b.length >= 3 && a.split(' ').size <= 4 && Regex("\\b" + Regex.escape(b) + "\\b").containsMatchIn(a)) return@any true
            val tol = if (b.length >= 9) 2 else if (b.length >= 5) 1 else 0
            tol > 0 && lev(a, b) <= tol
        }
    }

    // ------------------------------------------------------------------ /trivia

    fun startTrivia(context: Context, conversationId: String) {
        if (busy(conversationId)) return
        val engine = ChatEngine.get(context)
        val q = BANK.random()
        running[conversationId] = scope.launch {
            setActive(conversationId, "trivia")
            try {
                val askedAt = System.currentTimeMillis()
                engine.sendAsMagin(conversationId, "🧠 TRIVIA TIME — first correct answer wins +50 XP!\n❓ ${q.q}\n⏱️ 30 seconds. Go.")
                val winner = withTimeoutOrNull(30_000) {
                    engine.messages(conversationId).first { list ->
                        list.any { m -> m.timestampMillis >= askedAt - 500 && m.senderId != ChatEngine.MAGIN_ID && isCorrect(m.text, q.answers) }
                    }.filter { m -> m.timestampMillis >= askedAt - 500 && m.senderId != ChatEngine.MAGIN_ID && isCorrect(m.text, q.answers) }
                        .minByOrNull { it.timestampMillis }
                }
                if (winner == null) {
                    engine.sendAsMagin(conversationId, "⏱️ Time. Nobody got it — the answer was “${q.answers.first()}”. I expected nothing and I'm still disappointed.")
                } else {
                    val wid = if (winner.outgoing) engine.currentUserId else winner.senderId
                    val wname = if (winner.outgoing) engine.currentUserName.ifBlank { "You" } else winner.senderName
                    val card = JSONObject().put("kind", "trivia").put("w", wid).put("wn", wname).put("xp", 50)
                        .put("q", q.q).put("a", q.answers.first())
                    engine.sendAsMagin(conversationId, SocialTokens.encode("result", card))
                    ArcadeHub.awardXp(context, conversationId, wid, wname, 50, "trivia")
                }
            } finally {
                setActive(conversationId, null)
                running.remove(conversationId)
            }
        }
    }

    // ------------------------------------------------------------------ /roastbattle

    /**
     * [opponentId]/[opponentName] come from the @mention. The challenger is me. Each round waits
     * until both fighters have posted (max 60 s), then MAGIN-X judges all three rounds.
     */
    fun startRoastBattle(context: Context, conversationId: String, opponentId: String, opponentName: String) {
        if (busy(conversationId)) return
        val engine = ChatEngine.get(context)
        val meId = engine.currentUserId
        val meName = engine.currentUserName.ifBlank { "Challenger" }
        if (meId.isBlank() || opponentId == meId) return
        running[conversationId] = scope.launch {
            setActive(conversationId, "roastbattle")
            try {
                val rounds = mutableListOf<Pair<String, String>>()
                for (r in 1..3) {
                    val banner = JSONObject().put("a", meId).put("an", meName).put("b", opponentId).put("bn", opponentName).put("r", r).put("of", 3)
                    val t0 = System.currentTimeMillis()
                    engine.sendAsMagin(conversationId, SocialTokens.encode("battle", banner))
                    delay(400)
                    val got = withTimeoutOrNull(60_000) {
                        engine.messages(conversationId).first { list -> roundLines(list, t0, meId, opponentId).let { it.first != null && it.second != null } }
                            .let { roundLines(it, t0, meId, opponentId) }
                    } ?: engine.messages(conversationId).first().let { roundLines(it, t0, meId, opponentId) }
                    rounds += (got.first ?: "…(silence)") to (got.second ?: "…(silence)")
                }
                val transcript = rounds.mapIndexed { i, (a, b) -> "Round ${i + 1}\n$meName: $a\n$opponentName: $b" }.joinToString("\n\n")
                val verdict = withTimeoutOrNull(9_000) {
                    runCatching {
                        MaginX.askFast(
                            listOf(
                                MaginMsg("system", MaginPersona.SYSTEM_PROMPT + "\nYou are judging a 3-round roast battle. Reply ONLY as JSON: {\"winner\":\"A\" or \"B\",\"line\":\"one savage verdict line, max 35 words, no action tags\"}. A = $meName, B = $opponentName. Silence loses its round."),
                                MaginMsg("user", transcript.take(3_000))
                            ),
                            maxTokens = 140, temperature = 0.8, timeoutMs = 8_500L, tier = MaginTier.FAST, background = false
                        )
                    }.getOrNull()
                }
                val parsed = verdict?.let { raw -> runCatching { JSONObject(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1)) }.getOrNull() }
                val aWins = when (parsed?.optString("winner")?.trim()?.uppercase()) {
                    "A" -> true
                    "B" -> false
                    else -> score(rounds.map { it.first }) >= score(rounds.map { it.second })
                }
                val (wid, wname, lname) = if (aWins) Triple(meId, meName, opponentName) else Triple(opponentId, opponentName, meName)
                val line = parsed?.optString("line")?.replace(Regex("\\[ACTION:[^\\]]*\\]"), "")?.trim()?.takeIf { it.length > 8 }
                    ?: "$wname cooked. $lname brought a butter knife to a Thrum fight."
                engine.sendAsMagin(conversationId, "🏆 ROAST BATTLE VERDICT: $wname wins (+150 Aura)\n$line")
                ArcadeHub.publishResult(
                    context, conversationId, "roastbattle", wid, wname, 150,
                    listOf(ArcadeHub.Player(meId, meName), ArcadeHub.Player(opponentId, opponentName)),
                    "3-round roast battle"
                )
            } finally {
                setActive(conversationId, null)
                running.remove(conversationId)
            }
        }
    }

    private fun roundLines(list: List<ChatMessage>, since: Long, aId: String, bId: String): Pair<String?, String?> {
        val fresh = list.filter { it.timestampMillis >= since && it.senderId != ChatEngine.MAGIN_ID && !SocialTokens.isToken(it.text) }
        val a = fresh.firstOrNull { it.outgoing || it.senderId == aId }?.text
        val b = fresh.firstOrNull { !it.outgoing && it.senderId == bId }?.text
        return a to b
    }

    /** Offline fallback judge: length, punch and emoji spice. */
    private fun score(lines: List<String>): Int = lines.sumOf { l ->
        if (l.startsWith("…(silence)")) 0 else l.length.coerceAtMost(160) + (if (l.contains('?')) 10 else 0) + Regex("[💀🔥😂🤡🧢]").findAll(l).count() * 8
    }
}
