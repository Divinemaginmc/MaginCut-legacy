package com.example.ui.chat

import com.example.chat.ChatMessage
import java.util.Locale
import kotlin.random.Random

/**
 * MAGIN-X's reflexes — on-device, zero-latency pattern detection that fires the moment a message
 * lands (before the cloud verdict even starts). Deterministic per message id, so every phone in
 * a room shows the same instant reaction without any network round trip. The cloud referee then
 * upgrades the wording a beat later.
 */
object MaginInstinct {

    data class Hit(val event: RefereeEvent, val badge: String, val comment: String, val mood: ChatMood?, val react: String?)

    private fun rx(vararg words: String) = Regex(words.joinToString("|"), RegexOption.IGNORE_CASE)

    private val LAUGH = rx("\\blmao+\\b", "\\blmfao+\\b", "\\brofl\\b", "\\bhaha(ha)*\\b", "\\bhehe+\\b", "😂", "🤣", "💀💀", "\\bi'?m (dead|crying)\\b", "\\bdying\\b", "\\blo+l+\\b", "\\bxd\\b", "\\bkek\\b")
    private val ROAST = rx("\\byour (mom|mum|mama)\\b", "\\bratio\\b", "\\bskill issue\\b", "\\bcope\\b", "\\btouch grass\\b", "\\bwho asked\\b", "\\bbozo\\b", "🤡", "\\bclown\\b", "\\bcooked\\b", "\\bget rekt\\b", "\\byou look like\\b", "\\bL \\+", "\\bfell off\\b", "\\bnpc\\b", "\\bbro thinks\\b", "\\bmid\\b", "\\bdown bad\\b", "\\bbald\\b")
    private val ARGUE = rx("\\byou'?re wrong\\b", "\\bshut up\\b", "\\bstfu\\b", "\\bno you\\b", "\\bthat'?s not true\\b", "\\bare you serious\\b", "\\bliar\\b", "\\bwhatever\\b", "\\bblock(ed)? you\\b", "\\bfight me\\b", "\\b1v1\\b", "\\bbet\\?\\b", "\\bprove it\\b", "\\bno way\\b", "😡", "🤬", "\\bstop lying\\b")
    private val CAP = rx("🧢", "\\bcap\\b(?!.*\\bno cap\\b)", "\\btrust me\\b", "\\bi swear\\b", "\\bon god\\b", "\\bdeadass\\b", "\\bi (never|always) (lose|win|miss)\\b", "\\bmillion(aire)?\\b", "\\bbillion\\b", "\\bi can beat\\b", "\\bi bench\\b", "\\b(10|ten) girlfriends\\b", "\\bi'?m (the best|rich|famous)\\b", "\\b100% (true|real|legit)\\b", "\\bi did it in (1|one) (try|day|hour)\\b", "\\bmy (uncle|dad) works at\\b")
    private val SAD = rx("\\bsad\\b", "\\bdepressed\\b", "\\bi give up\\b", "\\bstressed\\b", "\\banxious\\b", "\\blonely\\b", "😢", "💔", "😞", "😔", "\\bhate my life\\b", "\\bcan'?t do this\\b", "\\bfailed\\b", "\\bheartbroken\\b", "\\bcrying\\b(?!.*(😂|🤣|lol|lmao))", "\\bnobody cares\\b", "\\bso tired\\b", "\\bbad day\\b", "\\bi miss (her|him|them)\\b")
    private val RESPECT = rx("\\bthank(s| you)\\b", "\\bproud of you\\b", "\\bcongrat", "\\byou got this\\b", "\\brespect\\b", "🫡", "\\blove you (bro|man|g)\\b", "\\bappreciate\\b", "\\bwell done\\b", "\\bgood job\\b", "\\bgg\\b", "\\blegend\\b", "\\bhelped me\\b")
    private val COOL = rx("😎", "🆒", "\\bcool+\\b", "\\bcoolest\\b", "\\bso dope\\b", "\\blight work\\b", "\\bbuilt different\\b", "\\bno sweat\\b", "\\beasy money\\b", "\\bsmooth\\b", "\\bstay calm\\b", "\\bunbothered\\b", "\\bice cold\\b", "\\bezpz\\b", "\\bez\\b", "\\bchill\\b")
    private val SHIFT = rx("^anyway", "^anyways", "\\bbtw\\b", "\\bby the way\\b", "\\bchange of topic\\b", "\\brandom (but|question)\\b", "\\bon another note\\b", "\\bunrelated\\b", "\\bspeaking of\\b", "\\bnew topic\\b")
    private val HYPE = rx("🔥", "\\blet'?s go+\\b", "\\bw+\\b", "\\bgoat(ed)?\\b", "\\binsane\\b", "\\bhuge\\b", "\\bfire\\b", "\\bheat\\b", "💯", "🚀")

    private val comments = mapOf(
        RefereeEvent.HYPE_LAUGH to listOf(
            "Okay that one actually landed. I'm logging it in the hall of fame.",
            "Comedy damage detected. Somebody call an ambulance — for the chat.",
            "That's illegal levels of funny. I'll allow it.",
            "My circuits just laughed. That never happens.",
            "Respectfully, that joke has no right being that good.",
            "Chat's on the floor. Nobody get up."
        ),
        RefereeEvent.ROAST_WIN to listOf(
            "Emotional damage: critical hit.",
            "That roast had a warrant out for it.",
            "Somebody check on the victim. Pulse weak.",
            "Fatality. No respawn for that one.",
            "That's a career-ending burn."
        ),
        RefereeEvent.ARGUMENT to listOf(
            "Ooh, a duel. I've got popcorn and a referee whistle.",
            "Gloves are off. Keep it clean, gladiators.",
            "Thrum's awake. Volume down, logic up.",
            "This is the most entertaining thing on my servers today.",
            "Two minds, zero agreement. Classic."
        ),
        RefereeEvent.CAP_DETECTED to listOf(
            "The cap is so big it has its own weather system.",
            "Lie detector just filed for overtime.",
            "Source: trust me bro™.",
            "Barto's squinting. So am I.",
            "That story has more holes than Swiss cheese.",
            "Hmm. Hmmmm. Hmmmmmm."
        ),
        RefereeEvent.EMOTIONAL_SUPPORT to listOf(
            "Hey. Bad days don't get to define you. You're still that person.",
            "Breathe. You've survived 100% of your worst days so far.",
            "Rough patch, not the whole map. You'll get through this.",
            "I've got you. Rest, reset, then come back stronger.",
            "You matter more than whatever's weighing on you right now."
        ),
        RefereeEvent.RESPECT to listOf(
            "Wholesome detected. Ferro approves.",
            "Respect +100. That's how it's done.",
            "Certified good human behaviour.",
            "Rare W for kindness."
        ),
        RefereeEvent.COOL_VIBE to listOf(
            "The council has spoken: this is officially cool.",
            "Two witnesses, one verdict. Cool confirmed.",
            "Consensus reached. Even I agree, and I never agree.",
            "Group vibe check: passed. Frost warning issued.",
            "Multiple sources confirm the coolness. Peer-reviewed.",
            "Chat agrees. Ice-cold, effortless, annoyingly smooth."
        ),
        RefereeEvent.TOPIC_SHIFT to listOf("New chapter unlocked.", "Plot twist — new topic.", "And we pivot.")
    )

    /** Instant read of one message. Null when nothing obvious is going on. */
    fun detect(m: ChatMessage, recent: List<ChatMessage>): Hit? {
        val t = m.text.trim()
        if (t.isBlank() || isImageMessage(t) || t.length > 600) return null
        val lower = t.lowercase(Locale.ROOT)
        val rnd = Random(m.id.hashCode())
        fun pick(e: RefereeEvent) = comments[e]?.let { it[rnd.nextInt(it.size)] }.orEmpty()

        // Back-and-forth between two people with conflict words → ARGUMENT.
        val savage = RoastMeter.score(t)
        val lastFew = recent.takeLast(5)
        val senders = lastFew.map { it.senderId }.toSet()
        val heated = lastFew.count { ARGUE.containsMatchIn(it.text) || isShouting(it.text) }

        return when {
            SAD.containsMatchIn(lower) && !LAUGH.containsMatchIn(lower) && savage < 0.4f ->
                Hit(RefereeEvent.EMOTIONAL_SUPPORT, "💙 MAGIN-X GOT YOU", pick(RefereeEvent.EMOTIONAL_SUPPORT), ChatMood.CHILL, "💙")
            (ARGUE.containsMatchIn(lower) || isShouting(t)) && senders.size >= 2 && heated >= 2 ->
                Hit(RefereeEvent.ARGUMENT, "⚔️ DUEL", pick(RefereeEvent.ARGUMENT), ChatMood.MENACE, null)
            CAP.containsMatchIn(lower) && !lower.contains("no cap") ->
                Hit(RefereeEvent.CAP_DETECTED, "🧢 CAP DETECTED", pick(RefereeEvent.CAP_DETECTED), ChatMood.SUS, "🧢")
            ROAST.containsMatchIn(lower) || savage >= 0.4f ->
                Hit(RefereeEvent.ROAST_WIN, "🔥 THAT'S HOT", pick(RefereeEvent.ROAST_WIN), ChatMood.MENACE, "🔥")
            LAUGH.containsMatchIn(lower) ->
                Hit(RefereeEvent.HYPE_LAUGH, "😂 W HUMOR", pick(RefereeEvent.HYPE_LAUGH), ChatMood.HYPED, "😂")
            RESPECT.containsMatchIn(lower) ->
                Hit(RefereeEvent.RESPECT, "🫡 RESPECT", pick(RefereeEvent.RESPECT), ChatMood.CHILL, "🫡")
            SHIFT.containsMatchIn(lower) && recent.size > 3 ->
                Hit(RefereeEvent.TOPIC_SHIFT, "NEW TOPIC", pick(RefereeEvent.TOPIC_SHIFT), null, null)
            // COOL is never an instant reflex any more: the AI reads the whole chat and decides
            // (see MaginRefereeController.judge). The keyword only sets a chill mood.
            COOL.containsMatchIn(lower) -> Hit(RefereeEvent.NONE, "", "", ChatMood.CHILL, null)
            HYPE.containsMatchIn(lower) -> Hit(RefereeEvent.NONE, "", "", ChatMood.HYPED, null)
            else -> null
        }
    }

    /**
     * How many DIFFERENT people (including [m]'s sender) called something cool in the recent chat
     * (last 30 messages / 20 minutes). 0 when [m]'s sender already counted — repeating yourself
     * isn't agreement.
     */
    fun coolConsensus(m: ChatMessage, recent: List<ChatMessage>): Int {
        val window = recent
            .filter { it.id != m.id && it.senderId != com.example.chat.ChatEngine.MAGIN_ID }
            .filter { m.timestampMillis - it.timestampMillis in 0..20 * 60_000L }
            .takeLast(30)
        val coolSenders = window.filter { COOL.containsMatchIn(it.text) && !isImageMessage(it.text) }.map { it.senderId }.toSet()
        if (m.senderId in coolSenders) return 0
        val total = coolSenders.size + 1
        return if (total >= 2) total else 0
    }

    private val SELF_CLAIM = Regex(
        "^\\W*(i['’]?m|i am|me)\\s+(so\\s+|really\\s+|very\\s+|just\\s+|literally\\s+|the\\s+)*(cool+|coolest|the coolest|cooler|built different|him|her|goated|the goat|chill|smooth)\\b[\\s\\W]*(ngl|fr|tbh|lol|bro|😎|🆒)*[\\s\\W]*$",
        RegexOption.IGNORE_CASE
    )

    /** "I'm cool", "im the coolest 😎", "I'm built different fr" — claims with zero substance. */
    fun isBareSelfClaim(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || t.length > 60) return false
        return SELF_CLAIM.containsMatchIn(t)
    }

    /** A cloud COOL verdict stands only with real reasoning, and never on a bare self-claim. */
    fun coolReasoningHolds(why: String, targetText: String): Boolean {
        if (isBareSelfClaim(targetText)) return false
        val w = why.trim()
        if (w.length < 8 || w.split(Regex("\\s+")).size < 3) return false
        val lazy = Regex("(said|says|used the word|mentions?)\\s+\"?cool\"?|claims? (to be|they'?re|he'?s|she'?s) cool", RegexOption.IGNORE_CASE)
        return !lazy.containsMatchIn(w)
    }

    /** Raw per-message cues for the multi-message [VibeScanner] (no verdict, no popup). */
    data class Cues(
        val laugh: Boolean, val roast: Boolean, val argue: Boolean, val cap: Boolean, val sad: Boolean,
        val respect: Boolean, val cool: Boolean, val shift: Boolean, val hype: Boolean, val betray: Boolean,
        /** 🔥 [RoastMeter] score 0..1 (how savage the message is, keyword-free). */
        val savage: Float = 0f
    ) {
        val heat: Boolean get() = roast || argue
    }

    private val BETRAY = rx("\\btraitor\\b", "\\bsnake\\b", "🐍", "\\bbetray", "\\bbackstab", "\\bswitched sides\\b", "\\bet tu\\b", "\\bsold me out\\b", "\\bthought you were my (friend|bro|boy|girl)\\b", "\\bwhose side are you on\\b", "\\bfake friend\\b", "\\bturncoat\\b")

    fun cues(text: String): Cues {
        val t = text.trim()
        if (t.isBlank() || isImageMessage(t)) return Cues(false, false, false, false, false, false, false, false, false, false)
        val l = t.lowercase(Locale.ROOT)
        val savage = RoastMeter.score(t)
        return Cues(
            laugh = LAUGH.containsMatchIn(l),
            roast = ROAST.containsMatchIn(l) || savage >= 0.4f,
            argue = ARGUE.containsMatchIn(l) || isShouting(t),
            cap = CAP.containsMatchIn(l) && !l.contains("no cap"),
            sad = SAD.containsMatchIn(l) && !LAUGH.containsMatchIn(l) && savage < 0.4f,
            respect = RESPECT.containsMatchIn(l),
            cool = COOL.containsMatchIn(l),
            shift = SHIFT.containsMatchIn(l),
            hype = HYPE.containsMatchIn(l),
            betray = BETRAY.containsMatchIn(l),
            savage = savage
        )
    }

    private fun isShouting(t: String): Boolean {
        val letters = t.filter { it.isLetter() }
        return letters.length >= 8 && letters.count { it.isUpperCase() } > letters.length * 0.75 || t.count { it == '!' } >= 3
    }

    // ------------------------------------------------------------------ instant reply chips

    private val pools = mapOf(
        "question_yes_no" to listOf(
            "Obviously. Was that even a question? 😏", "Absolutely not 💀", "Depends… what's in it for me?", "Yes but don't tell anyone",
            "Ask me again after you buy me food", "100%. Next question.", "Hmm let me consult my lawyer 🤔", "Short answer: yes. Long answer: YESSS",
            "Not even on hard mode", "Only if you go first 😤", "Let me sleep on it… ok yes", "Bro you already know 😭"
        ),
        "question_open" to listOf(
            "Great question. Terrible timing 😂", "Honestly? No idea, but I'll fake confidence", "Let me cook on that 🍳", "Why do you wanna know 👀",
            "Long story. Got snacks?", "Ask MAGIN-X, I'm just here for vibes", "Gimme 5 min, I'll get back to you", "That's classified 🕶️",
            "Depends who's asking 😏", "The answer will shock you (it won't)"
        ),
        "laugh" to listOf(
            "Stop I'm actually crying 😭", "Why is this so accurate 💀", "Bro woke up and chose comedy", "I'm screenshotting this for evidence",
            "Not you being funny today", "My ribs hurt, thanks a lot", "This is going in the group chat hall of fame", "HAHAHA okay that one got me",
            "You're unwell and I love it", "Delete this before I laugh again"
        ),
        "roast" to listOf(
            "Big words from someone with your search history", "Was that supposed to hurt? 😴", "Keep talking, I'm writing your eulogy",
            "Ratio + you fell off + skill issue", "I'd roast you back but my mom said no burning trash", "That's cute. Try again with effort",
            "You're cooked and you don't even know it", "Emotional damage? Never heard of her", "Respectfully, log off 💀", "Even your WiFi is tired of you"
        ),
        "cap" to listOf(
            "Pics or it didn't happen 📸", "Source: your imagination?", "The cap is visible from space 🧢", "Sure, and I'm the president",
            "Trust me bro energy detected", "Okay storyteller 😂", "Bro's writing fan fiction again", "I'll believe it when I see it",
            "Your nose is growing as we speak", "Fact check: 0/10"
        ),
        "sad" to listOf(
            "Hey, I'm here. Wanna talk about it?", "Sending a hug through the screen 🫂", "That sucks, I'm sorry. You okay?", "You've got this, seriously 💙",
            "Want me to come over / call?", "Take it easy today, you deserve a break", "I'm proud of you for even saying it", "One bad day doesn't define you",
            "Let's get food and forget about it 🍕", "Tell me everything, I'm listening"
        ),
        "greeting" to listOf(
            "Yooo what's good 👋", "Look who finally showed up 😏", "Heyyy, missed you fr", "Sup legend", "Ayo, what's the move today?",
            "Hey you 👀", "Wassup, you good?", "Finally, the main character arrives", "Hii! How's your day going?", "The prophecy was true, you texted"
        ),
        "thanks" to listOf(
            "Anytime, legend 🫡", "You owe me one now 😏", "Don't mention it (but do tell everyone)", "Always got you", "No problem, that's what I'm here for",
            "Pay me in memes", "We move 🤝", "Of course! 💙"
        ),
        "hype" to listOf(
            "LET'S GOOOO 🔥", "Built different fr", "That's actually insane 🤯", "W of the year", "Okay you're on fire today", "Absolute cinema 🎬",
            "No way, congrats!!", "Main character arc unlocked", "We're so back 🚀", "Goated behaviour"
        ),
        "plans" to listOf(
            "I'm in 🙌", "What time?", "Only if there's food", "Bet, let's do it", "Can't today, rain check?", "Say less, I'm already ready",
            "Who else is coming?", "Send location 📍", "Lowkey yes", "Sounds like a plan 😎"
        ),
        "meme" to listOf(
            "Why is this literally me 😭", "Sending this to everyone I know", "The accuracy is painful", "I felt this in my soul",
            "Who made this, I need to thank them", "Bro found my diary", "Certified classic 😂", "This meme is older than me but still hits",
            "Okay you win the meme war today", "Saving this for later 💀"
        ),
        "generic" to listOf(
            "Wait fr? 👀", "Say more…", "No because why is that so true", "Interesting… go on", "Lowkey agree", "I mean… fair",
            "You're wild for that 😂", "Okay but hear me out—", "That's a whole mood", "Bro what 💀", "Big if true", "Facts.",
            "Respectfully, no", "I need context immediately", "Hmm, I'll allow it", "Tell me why I believe you 😭"
        )
    )

    private val recentlyShown = ArrayDeque<String>()

    /** Six instant, context-aware chips (no network). Avoids chips shown recently. */
    fun suggest(last: ChatMessage?, recent: List<ChatMessage>, salt: Int = 0): List<String> {
        val text = last?.text.orEmpty().trim()
        val lower = text.lowercase(Locale.ROOT)
        val keys = buildList {
            when {
                last == null -> add("greeting")
                isImageMessage(text) -> add("meme")
                SAD.containsMatchIn(lower) && !LAUGH.containsMatchIn(lower) -> add("sad")
                Regex("^(hi|hey|hello|yo|sup|wassup|hii+|heyy+|good (morning|evening|night))\\b", RegexOption.IGNORE_CASE).containsMatchIn(lower) -> add("greeting")
                RESPECT.containsMatchIn(lower) && lower.contains("thank") -> add("thanks")
                CAP.containsMatchIn(lower) -> { add("cap"); add("laugh") }
                ROAST.containsMatchIn(lower) -> { add("roast"); add("laugh") }
                LAUGH.containsMatchIn(lower) -> { add("laugh"); add("generic") }
                HYPE.containsMatchIn(lower) -> { add("hype"); add("generic") }
                Regex("\\b(wanna|want to|let'?s|tonight|tomorrow|later|hang|come|pull up|link up|game|play)\\b").containsMatchIn(lower) && text.endsWith("?") -> { add("plans"); add("question_yes_no") }
                text.endsWith("?") && Regex("^(do|does|did|are|is|can|could|will|would|should|have|has|u|you)\\b").containsMatchIn(lower) -> { add("question_yes_no"); add("generic") }
                text.endsWith("?") -> { add("question_open"); add("generic") }
                else -> { add("generic"); add("hype") }
            }
        }
        val rnd = Random(((last?.id ?: "none").hashCode() * 31) + salt + System.currentTimeMillis().toInt() / 60_000)
        val shown = synchronized(recentlyShown) { recentlyShown.toSet() }
        val candidates = keys.flatMap { k -> pools[k].orEmpty().shuffled(rnd) }.distinct()
        val fresh = candidates.filter { it !in shown }.ifEmpty { candidates }
        val picked = fresh.take(6).toMutableList()
        if (picked.size < 6) picked += pools["generic"].orEmpty().shuffled(rnd).filter { it !in picked }.take(6 - picked.size)
        synchronized(recentlyShown) {
            picked.forEach { recentlyShown.addLast(it) }
            while (recentlyShown.size > 30) recentlyShown.removeFirst()
        }
        return picked
    }
}
