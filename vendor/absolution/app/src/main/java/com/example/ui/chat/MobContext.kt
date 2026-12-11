package com.example.ui.chat

import java.util.Locale

/**
 * Reads one chat message and returns a hint for the living 3D mobs (or null for an ordinary
 * message, which gets no special reaction):
 *
 *  - "link"     → suspicious link: the Villager pops up with "HRMMM?!"
 *  - "vault"    → Vault share / ID copy: the Enderman teleports in carrying an Ender Chest
 *  - "sad"      → the Iron Golem kneels with a poppy (and the Allay brings a cookie)
 *  - "argument" → the Warden sniffs (Madness: pounds the input and fires a Sonic Boom)
 *  - "laugh"    → the Skeleton laughs its skull off / the Allay orbits the bubble
 *  - "hype"     → the Creeper swells and pops into fireworks
 *  - "typo"     → (my message) the Skeleton may take a trick shot that sticks in the bubble
 *  - "weak"     → (my message) a low-effort roast — same rare trick shot
 *  - "bluff"    → cap / bluffing: Villager HRMMM with a 🧢
 *  - "meme"     → image / GIF: couch co-op + high-five
 *
 * Pure function, no Android types — unit tested in MobContextTest.
 */
object MobContext {
    private val SHORTENERS = listOf("bit.ly", "tinyurl.", "t.co/", "goo.gl", "cutt.ly", "is.gd", "rb.gy", "shorturl.", "grabify", "iplogger", "2no.co", "bit.do")
    private val SCAM = listOf("free nitro", "free robux", "airdrop", "claim your", "claim now", "verify your account", "gift card", "you won", "wallet connect", "seed phrase", "login to claim", "steamcommunity.ru", "discord-gift", "dlscord", "free vbucks")
    private val RISKY_EXT = listOf(".apk", ".exe", ".scr", ".zip", ".bat", ".msi")
    private val VAULT = listOf("vault", "🔐", "my id is", "my chat id", "absolution id", "copy my id")
    private val SAD = listOf("i'm sad", "im sad", "so sad", "feel sad", "feeling down", "depressed", "crying", "i cried", "lonely", "heartbroken", "miss you", "i give up", "tired of everything", "hurts so", "can't do this", "cant do this", "worst day", "nobody cares", "😢", "😭", "💔", "🥺", "😞", "😔")
    private val ARGUE = listOf("shut up", "stfu", "you're wrong", "youre wrong", "ur wrong", "fight me", "say that again", "who asked", "nobody asked", "🤬", "😡", "you started it", "stop lying", "you lie")
    private val LAUGH = listOf("lmao", "lmfao", "rofl", "😂", "🤣", "💀💀", "i'm dead", "im dead", "dead 💀", "crying 😂", "hahaha", "hahah", "hehehe", "lolol", "bwahaha")
    private val HYPE = listOf("let's go", "lets go", "letsgo", "lesgo", "lfg", "🔥🔥", "sheesh", "goated", "🐐", "insane", "w rizz", "massive w", "huge w", "hype", "🚀🚀")
    private val BLUFF = listOf("🧢", "cap", "capping", "no cap", "stop capping", "that's cap", "thats cap")
    private val WEAK = listOf("ur mom", "your mom", "ok and", "ok and?", "ratio", "cope", "skill issue", "bozo", "touch grass", "cry about it", "ok boomer", "you're mid", "ur mid", "l bozo", "stay mad", "seethe")
    private val TYPOS = setOf(
        "teh", "recieve", "recieved", "definately", "definatly", "seperate", "wierd", "becuase", "beacuse", "becasue", "thier", "alot",
        "untill", "occured", "tommorow", "tomorow", "goverment", "freind", "beleive", "belive", "wich", "wnat", "waht", "adn", "taht",
        "jsut", "knwo", "liek", "nto", "hte", "yuo", "dont'", "cant'", "whta", "thsi", "abd", "wiht", "becaus", "probaly", "realy",
        "acually", "accross", "agian", "arguement", "calender", "concious", "embarass", "existance", "foriegn", "gaurd", "happend",
        "independant", "knowlege", "neccessary", "noticable", "occassion", "persue", "posession", "prefered", "remeber", "rember",
        "sentance", "succesful", "suprise", "truely", "wether", "whcih", "writting", "youre welcome", "comming", "begining", "finaly"
    )

    fun classify(text: String?, outgoing: Boolean, isImage: Boolean = false): String? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val t = raw.lowercase(Locale.ROOT)
        if (isImage) return "meme"
        val hasLink = t.contains("http://") || t.contains("https://") || t.contains("www.")
        if (hasLink && (SHORTENERS.any { t.contains(it) } || SCAM.any { t.contains(it) } || RISKY_EXT.any { ext -> t.split(' ', '\n').any { w -> w.substringBefore('?').endsWith(ext) } })) return "link"
        if (!hasLink && SCAM.any { t.contains(it) }) return "link"
        if (VAULT.any { t.contains(it) }) return "vault"
        if (SAD.any { t.contains(it) }) return "sad"
        if (ARGUE.any { t.contains(it) }) return "argument"
        if (LAUGH.any { t.contains(it) }) return "laugh"
        if (HYPE.any { t.contains(it) }) return "hype"
        val words = t.split(Regex("[^a-z']+")).filter { it.isNotBlank() }
        if (BLUFF.any { b -> if (b.length <= 3 && b.all { it.isLetter() }) words.contains(b) else t.contains(b) }) return "bluff"
        if (outgoing) {
            if (raw.length <= 40 && WEAK.any { w -> t == w || t.startsWith("$w ") || t.endsWith(" $w") || t.contains(" $w ") || t.trimEnd('!', '.', '?') == w }) return "weak"
            if (words.any { it in TYPOS }) return "typo"
            if (Regex("\\b(\\w+) \\1\\b").containsMatchIn(t) && !Regex("\\b(ha|he|no|so|very|bye|go|yes|ok|la|lol|w|l)\\s\\1\\b").containsMatchIn(t)) return "typo"
        }
        return null
    }
}
