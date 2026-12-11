package com.example.ui.chat

import java.util.Locale

/**
 * 🔥 RoastMeter — on-device "how savage is this message?" score (0..1), zero latency.
 *
 * The old detector only knew ~20 slang keywords ("ratio", "skill issue"…), so a crafted, creative
 * roast ("your haircut looks like a failed captcha") scored as nothing and the room read as
 * 😎 Chill. This scorer looks at the *shape* of a roast instead:
 *  - who it is aimed at (you / your / bro / this guy / MAGIN / the bot…),
 *  - insult words (weighted), roast structures ("built like…", "personality of a…",
 *    "even your mirror…", "nobody asked"), savage comparisons ("like a discount/expired/lagging…"),
 *  - crowd signals (💀 😭 🤡 🫵), shouting, length (crafted roasts are longer),
 *  - and it backs off for self-talk, support and "sorry" moments.
 * Tiers: 0.25 mild · 0.45 spicy · 0.65 savage · 0.85 nuclear.
 */
object RoastMeter {

    enum class Tier(val min: Float, val label: String) {
        NONE(0f, ""), MILD(0.25f, "MILD"), SPICY(0.45f, "SPICY"), SAVAGE(0.65f, "SAVAGE"), NUCLEAR(0.85f, "NUCLEAR")
    }

    data class Read(val score: Float, val tier: Tier, val atAi: Boolean)

    private fun rx(vararg p: String) = Regex(p.joinToString("|"), RegexOption.IGNORE_CASE)

    /** Someone is being addressed / targeted. */
    private val TARGET = rx(
        "\\byou\\b", "\\byour\\b", "\\byou'?re\\b", "\\byoure\\b", "\\bur\\b", "\\bu\\b", "\\bya\\b", "\\byall\\b", "\\by'all\\b",
        "\\bbro\\b", "\\bbruh\\b", "\\bthis (guy|dude|girl|kid|clown|man|bot)\\b", "\\bhe\\b", "\\bshe\\b", "\\bhis\\b", "\\bher\\b",
        "\\bimagine\\b", "\\bnobody\\b", "🫵", "\\bmagin\\b", "\\bmayjin\\b", "\\bbot\\b", "\\bai\\b"
    )

    /** Aimed at the AI itself. */
    private val AT_AI = rx(
        "\\bmagin(-?x)?\\b", "\\bmayjin\\b", "\\b(stupid|dumb|useless|broken|trash|lame) (bot|ai|robot)\\b", "\\byou'?re (just )?(a|an) (bot|ai|robot|program|chatbot|calculator|toaster)\\b",
        "\\bclanker\\b", "\\btoaster\\b", "\\bchat ?gpt\\b", "\\bsiri\\b", "\\balexa\\b", "\\bcalculator\\b", "\\bautocorrect\\b", "\\bwindows (xp|vista)\\b",
        "\\bai\\b", "\\bbot\\b", "\\brobot\\b"
    )

    /** Weighted insult words. */
    private val INSULT_HEAVY = rx(
        "\\bugly\\b", "\\bstupid\\b", "\\bidiot\\b", "\\bmoron\\b", "\\bdumbass\\b", "\\bpathetic\\b", "\\bworthless\\b", "\\buseless\\b",
        "\\bdisgusting\\b", "\\bbrain ?dead\\b", "\\bbraincells?\\b", "\\bdog ?water\\b", "\\bgarbage\\b", "\\btrash\\b", "\\bclown\\b", "🤡",
        "\\bbozo\\b", "\\bloser\\b", "\\bnpc\\b", "\\bdelusional\\b", "\\birrelevant\\b", "\\bembarrassing\\b", "\\bfraud\\b", "\\bbum\\b",
        "\\bpeasant\\b", "\\bclanker\\b", "\\bwashed\\b", "\\bcooked\\b", "\\bfell off\\b", "\\bratio\\b", "\\bskill issue\\b", "\\bno rizz\\b",
        "\\bnegative aura\\b", "\\b-?\\d{2,} aura\\b", "\\bbrokie\\b", "\\bdown bad\\b",
        // dismissing the AI
        "\\bglorified (autocomplete|calculator|search engine|toaster|chatbot)\\b", "\\b(calculator|toaster|microwave|fridge|printer) with\\b", "\\bclippy\\b"
    )
    private val INSULT_LIGHT = rx(
        "\\bdumb\\b", "\\bweird(o)?\\b", "\\bcreepy\\b", "\\blame\\b", "\\bbroke\\b", "\\bfat\\b", "\\blazy\\b", "\\bslow\\b", "\\bcringe\\b",
        "\\bmid\\b", "\\bbald\\b", "\\bshort\\b", "\\bnerd\\b", "\\bsmell(s|y)?\\b", "\\bstinks?\\b", "\\bstinky\\b", "\\bbasic\\b", "\\bboring\\b",
        "\\bdry\\b", "\\bcope\\b", "\\bseethe\\b", "\\bmald\\b", "\\bL\\b", "\\bbot\\b", "\\bfake\\b", "\\bsus\\b", "\\bannoying\\b", "\\bclueless\\b",
        "\\bunemployed\\b", "\\bjobless\\b", "\\bfriendless\\b", "\\bsingle\\b", "\\bvirgin\\b", "\\bbroke ass\\b", "\\bmold(y)?\\b", "\\bcrusty\\b"
    )

    /** Classic roast sentence shapes. */
    private val STRUCTURE = rx(
        "\\b(you|u|he|she|bro) (look|looks|sound|sounds|smell|smells|dress|dresses|type|types|act|acts|talk|talks|walk|walks|play|plays|rap|raps|dance|dances|code|codes) like\\b",
        "\\b(you'?re|youre|ur|he'?s|she'?s|bro'?s|bro is) (the type|the kind|built like|giving)\\b", "\\bbuilt like\\b",
        "\\b(the )?personality of (a|an)\\b", "\\bface (only )?a mother\\b", "\\bonly (a|your) mother could\\b",
        "\\beven (your|ur|his|her) (mom|mum|mama|dad|mirror|wifi|shadow|reflection|dog|cat|grandma|phone|teacher|own)\\b",
        "\\byour (mom|mum|mama|face|hair|haircut|hairline|forehead|breath|life|code|fit|outfit|drip|voice|teeth|shoes|grades|girlfriend|boyfriend|gf|bf|room|house|car|bank account|wifi|phone|rizz|aura|jokes?|vibe|whole|existence|parents|edits?|music|takes?) (is|are|looks?|smells?|so|got|has|have|could|be|was)\\b",
        "\\bso (ugly|dumb|stupid|broke|fat|slow|bald|short|lame|boring|annoying|weird) (that|even)\\b",
        "\\bnobody (asked|cares|likes you|wants|invited)\\b", "\\bwho (asked|let you|invited you|hurt you)\\b", "\\bimagine (being|having|looking|thinking)\\b",
        "\\bsit (yo|your) .{0,10}down\\b", "\\bsit down\\b", "\\bstay in your lane\\b", "\\bgo back to\\b", "\\bget a (job|life|haircut|grip)\\b", "\\btouch grass\\b",
        "\\b(you|u|he|she) (got|have|has) (no|zero|negative) (rizz|friends|aura|life|bitches|skill|brain|talent|game|drip|chance)\\b",
        "\\b(zero|no|negative) (rizz|aura|braincells|friends|talent|drip)\\b", "\\bthat'?s why\\b", "\\bno wonder\\b", "\\bthe audacity\\b",
        "\\byou fumbled\\b", "\\brent free\\b", "\\bcry about it\\b", "\\bstay mad\\b", "\\bdon'?t quit your day job\\b",
        "\\bmust be (exhausting|hard|tough) being\\b", "\\bif (i|you) wanted\\b.*\\b(i'?d|you'?d)\\b", "\\bi'?ve seen\\b.*\\b(better|smarter|more)\\b",
        "\\b(dumber|uglier|slower|broker|lamer|weaker|worse) than\\b", "\\bmore (useless|annoying|lost|confused|broken) than\\b",
        "\\bless (useful|charisma|personality|aura) than\\b",
        "\\b(you'?re|youre|ur|you are) (just |literally |basically |only )(a|an) \\w+",
        "\\b(lose|losing|lost) (an argument|a fight|a race|to) (with |to )?(a|an) \\w+", "\\bmom said\\b", "\\bplays? (roblox|fortnite) (unironically)?\\b"
    )

    /** Savage comparisons ("like a wet napkin", "like a lagging NPC"). */
    private val COMPARE = rx(
        "\\blike (a|an|the) (wet|broken|expired|discount|knockoff|off-?brand|lagging|laggy|buffering|soggy|burnt|bootleg|budget|crusty|moldy|rusty|dollar store|walmart|temu|wish|clearance|default|unpaid|unfinished|failed|abandoned|deleted|corrupted|pixelated|low ?battery|dead|melted|stale|half-?baked|loading)\\b",
        "\\blike (a|an) (npc|bot|toaster|calculator|potato|captcha|windows update|loading screen|404|error message|participation trophy|side quest|tutorial level|minecraft villager|wet napkin|traffic cone|parking ticket)\\b",
        "\\b(walking|human|living|certified|professional) (red flag|l|npc|disappointment|mistake|tutorial|404|side quest|participation trophy)\\b",
        "\\bfailed (captcha|abortion|experiment|tutorial)\\b", "\\bbudget version of\\b", "\\btemu (version|edition)\\b", "\\bwish\\.com\\b"
    )

    private val CROWD = rx("💀", "😭", "🤡", "🫵", "😹", "🤣", "😂", "🗑️", "🚮", "🔥", "\\blmao+\\b", "\\blmfao+\\b", "\\bhaha+\\b", "\\bdead\\b")
    private val SOFTEN = rx("\\bjk\\b", "\\bjust kidding\\b", "\\bi'?m kidding\\b", "\\blove you\\b", "\\bno hate\\b", "❤️", "🫶")
    private val SUPPORT = rx(
        "\\byou (got|can do) this\\b", "\\bproud of you\\b", "\\byou'?re (amazing|awesome|the best|so (kind|sweet|smart|good))\\b", "\\bthank(s| you)\\b",
        "\\bi'?m sorry\\b", "\\bare you ok(ay)?\\b", "\\bhope you'?re\\b", "\\btake care\\b", "\\bget well\\b",
        "\\b(a|an|the|my) (sweetheart|sweetie|legend|genius|angel|gem|king|queen|star|blessing|icon|real one|goat|hero|champ|treasure)\\b"
    )
    private val SELF = rx("^\\s*(i|i'?m|im|my|me)\\b")

    fun score(text: String): Float = read(text).score

    fun read(raw: String): Read {
        val t = raw.trim()
        if (t.length < 3 || t.length > 900 || isImageMessage(t)) return Read(0f, Tier.NONE, false)
        val l = t.lowercase(Locale.ROOT)
        val words = l.split(Regex("\\s+")).count { it.isNotBlank() }
        val target = TARGET.containsMatchIn(l)
        val atAi = AT_AI.containsMatchIn(l)

        var s = 0f
        s += (INSULT_HEAVY.findAll(l).count() * 0.3f).coerceAtMost(0.6f)
        s += (INSULT_LIGHT.findAll(l).count() * 0.14f).coerceAtMost(0.3f)
        s += (STRUCTURE.findAll(l).count() * 0.34f).coerceAtMost(0.62f)
        s += (COMPARE.findAll(l).count() * 0.3f).coerceAtMost(0.5f)
        if (s <= 0f) return Read(0f, Tier.NONE, atAi)

        // Aim matters: an insult with nobody on the end of it is just a word.
        s *= if (target || atAi) 1f else 0.55f
        // Self-talk ("I'm so dumb lol") is not a roast.
        if (SELF.containsMatchIn(l) && !Regex("\\byou|\\byour|\\bur\\b|\\bbro\\b").containsMatchIn(l)) s *= 0.35f
        if (target || atAi) s += (CROWD.findAll(t).count() * 0.07f).coerceAtMost(0.16f)
        if (atAi) s *= 1.15f // roasting MAGIN-X itself: the arena takes it personally
        if (words >= 10 && s >= 0.3f) s += 0.1f
        if (words >= 18 && s >= 0.45f) s += 0.08f
        val letters = t.filter { it.isLetter() }
        if (letters.length >= 10 && letters.count { it.isUpperCase() } > letters.length * 0.7f) s += 0.08f
        if (SOFTEN.containsMatchIn(l)) s *= 0.8f
        if (SUPPORT.containsMatchIn(l)) s *= 0.3f
        val score = s.coerceIn(0f, 1f)
        return Read(score, tierOf(score), atAi)
    }

    fun tierOf(score: Float): Tier = Tier.entries.last { score >= it.min }

    /** Savage-meter fill for one message (0..100 scale): roasts pump it fast, chill chat drains it. */
    fun meterGain(score: Float, argue: Boolean, laugh: Boolean): Float = when {
        score >= 0.85f -> 48f
        score >= 0.65f -> 34f
        score >= 0.45f -> 22f
        score >= 0.25f -> 10f
        argue -> 8f
        laugh -> 3f
        else -> -6f
    }
}
