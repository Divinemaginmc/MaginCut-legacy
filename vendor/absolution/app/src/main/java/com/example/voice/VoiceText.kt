package com.example.voice

import java.util.Locale

/**
 * Turns chat text into something a neural voice can perform: no emoji, no markdown, no
 * `[ACTION: …]` stage directions, slang expanded ("fr" → "for real"), names respelled so the
 * voice gets them right (MAGIN = "MAY-jin"), and natural comma pauses.
 */
object VoiceText {
    /** Pronunciation lexicon (respellings work on every engine; SSML phonemes don't). */
    private val LEXICON: List<Pair<Regex, String>> = listOf(
        Regex("\\bMAGIN[- ]?X\\b", RegexOption.IGNORE_CASE) to "Mayjin X",
        Regex("\\bMAGIN\\b", RegexOption.IGNORE_CASE) to "Mayjin",
        Regex("\\bEntity[- ]?303\\b", RegexOption.IGNORE_CASE) to "Entity three-oh-three",
        Regex("\\b303\\b") to "three-oh-three",
        Regex("\\bHerobrine\\b", RegexOption.IGNORE_CASE) to "Hero-brine",
        Regex("\\bNyxara\\b", RegexOption.IGNORE_CASE) to "Nix-ara",
        Regex("\\bVael\\b", RegexOption.IGNORE_CASE) to "Vale",
        Regex("\\bAbsolution\\b", RegexOption.IGNORE_CASE) to "Absolution",
        Regex("\\bGTA\\b") to "G T A",
        Regex("\\bAI\\b") to "A I",
        Regex("\\bXP\\b") to "X P",
        Regex("\\bHP\\b") to "H P",
        Regex("\\bNPC\\b", RegexOption.IGNORE_CASE) to "N P C"
    )

    private val SLANG: Map<String, String> = mapOf(
        "fr" to "for real", "frfr" to "for real for real", "idk" to "I don't know", "ngl" to "not gonna lie",
        "tbh" to "to be honest", "imo" to "in my opinion", "imho" to "in my honest opinion", "rn" to "right now",
        "u" to "you", "ur" to "your", "r" to "are", "pls" to "please", "plz" to "please", "thx" to "thanks",
        "ty" to "thank you", "tysm" to "thank you so much", "bc" to "because", "cuz" to "because", "cus" to "because",
        "smh" to "shaking my head", "btw" to "by the way", "omg" to "oh my god", "wtf" to "what the heck",
        "wth" to "what the heck", "brb" to "be right back", "gg" to "good game", "ggs" to "good games",
        "ong" to "on god", "istg" to "I swear to god", "nvm" to "never mind", "ppl" to "people",
        "irl" to "in real life", "gtg" to "got to go", "g2g" to "got to go", "tho" to "though", "ikr" to "I know right",
        "hbu" to "how about you", "wyd" to "what are you doing", "wbu" to "what about you", "np" to "no problem",
        "lol" to "haha", "lmao" to "hahaha", "lmfao" to "hahaha", "rofl" to "hahaha", "k" to "okay", "kk" to "okay",
        "ok" to "okay", "w" to "W", "l" to "L", "dm" to "D M", "dms" to "D Ms", "afk" to "A F K", "pov" to "P O V",
        "asap" to "as soon as possible", "jk" to "just kidding", "nah" to "nah", "ya" to "you", "yall" to "y'all",
        "abt" to "about", "msg" to "message", "bro" to "bro", "sus" to "sus", "tf" to "the heck", "fyi" to "for your info",
        "ily" to "I love you", "goat" to "GOAT", "lowkey" to "low-key", "highkey" to "high-key", "wanna" to "wanna"
    )

    private val ACTION = Regex("\\[(?:ACTION|action|Action|FX|fx|SFX|sfx|EMOTE|emote)\\s*:[^\\]]*]")
    private val ANY_TAG = Regex("\\[[A-Z_]{2,16}(?::[^\\]]*)?]")
    private val MD_LINK = Regex("\\[([^\\]]+)]\\((?:https?://)?[^)]+\\)")
    private val URL = Regex("https?://\\S+|www\\.\\S+")
    private val MD_MARK = Regex("[*_`~#>|]+")
    private val SURROGATE = Regex("[\\uD800-\\uDBFF][\\uDC00-\\uDFFF]")
    private val SYMBOLS = Regex("[\\p{So}\\p{Sk}\\p{Cs}\\uFE0F\\u200D\\u20E3\\u2600-\\u27BF]")
    private val STRETCH = Regex("([A-Za-z])\\1{2,}")
    private val PUNCT_RUN = Regex("([!?.,])\\1+")
    private val DASH = Regex("\\s+[-–—]+\\s+|—|–")
    private val ELLIPSIS = Regex("\\.{2,}|…")
    private val WORD = Regex("[A-Za-z][A-Za-z0-9']*")
    private val OPENERS = setOf("yo", "bro", "okay", "listen", "look", "honestly", "nah", "yeah", "bruh", "well", "so", "man", "dude", "wait", "hmm", "alright", "oh", "ah", "behold", "silence", "fool", "mortals", "squad")

    /** Full clean for speech. Returns "" when nothing speakable is left. */
    fun clean(raw: String, maxChars: Int = 320): String {
        var s = raw
        s = ACTION.replace(s, " ")
        s = ANY_TAG.replace(s, " ")
        s = MD_LINK.replace(s) { it.groupValues[1] }
        s = URL.replace(s, " link ")
        s = SURROGATE.replace(s, " ")
        s = SYMBOLS.replace(s, " ")
        s = MD_MARK.replace(s, " ")
        s = s.replace('\n', ' ').replace('\r', ' ')
        s = STRETCH.replace(s) { it.groupValues[1].repeat(2) }
        s = ELLIPSIS.replace(s, ", ")
        s = DASH.replace(s, ", ")
        s = PUNCT_RUN.replace(s) { it.groupValues[1] }
        LEXICON.forEach { (r, v) -> s = r.replace(s, v) }
        s = WORD.replace(s) { m ->
            val w = m.value
            val lower = w.lowercase(Locale.ROOT)
            // Keep real capitalised words like "U" in "U-turn" alone only when they're glued to a hyphen.
            SLANG[lower]?.let { exp -> if (w.length <= 6) exp else w } ?: w
        }
        s = addPauses(s)
        s = s.replace(Regex("\\s+"), " ").replace(Regex("\\s+([,.!?])"), "$1").replace(Regex("^[,.\\s]+"), "").trim()
        if (s.length > maxChars) {
            val cut = s.take(maxChars)
            val end = maxOf(cut.lastIndexOf(". "), cut.lastIndexOf("! "), cut.lastIndexOf("? "))
            s = if (end > maxChars / 2) cut.take(end + 1) else cut.substringBeforeLast(' ') + "."
        }
        return if (s.any { it.isLetterOrDigit() }) s else ""
    }

    /** Comma after interjection openers and before long "but / so / because" clauses. */
    private fun addPauses(s: String): String {
        val sentences = s.split(Regex("(?<=[.!?])\\s+"))
        return sentences.joinToString(" ") { sent ->
            var t = sent.trim()
            val first = t.substringBefore(' ').lowercase(Locale.ROOT).trimEnd(',', '!', '?')
            if (first in OPENERS && t.length > first.length + 3 && !t.substringBefore(' ').endsWith(",")) {
                t = t.replaceFirst(t.substringBefore(' '), t.substringBefore(' ').trimEnd(',') + ",")
            }
            if (t.length > 70) t = t.replace(Regex("(?<![,])\\s+(but|because|so|although|unless)\\s+"), ", $1 ")
            t
        }
    }
}
