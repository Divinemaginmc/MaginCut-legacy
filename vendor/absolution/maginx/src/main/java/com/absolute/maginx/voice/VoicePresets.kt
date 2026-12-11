package com.absolute.maginx.voice

/**
 * Preset voices for MAGIN X. Every preset is a Microsoft Edge neural voice (human-sounding, free, no key)
 * tuned with its own speed and pitch, plus an Amazon Polly backup voice and Android-TTS settings for
 * the offline last resort. All voices are original tunings: no real actor's voice is copied.
 */
data class VoicePreset(
    val id: String,
    val name: String,
    val emoji: String,
    val desc: String,
    val edgeVoice: String,
    /** Edge prosody, e.g. "-10%" (slower) / "+8%" (faster). */
    val rate: String,
    /** Edge prosody, e.g. "-12Hz" (deeper) / "+2Hz" (brighter). */
    val pitch: String,
    val polly: String,
    val ttsPitch: Float,
    val ttsRate: Float,
    val sample: String,
    /** Japanese voice used automatically when a reply is mostly Japanese (same speed and pitch tuning). */
    val japaneseVoice: String = "ja-JP-KeitaNeural"
)

object VoicePresets {
    const val AUTO = "auto"

    val all: List<VoicePreset> = listOf(
        VoicePreset(
            "magin", "MAGIN X", "✦", "Warm, confident, natural",
            "en-US-AndrewNeural", "+0%", "+0Hz", "Matthew", 1.0f, 1.0f,
            "Hey, it's MAGIN X. Ask me anything, or just talk. I'm all ears."
        ),
        VoicePreset(
            "shadow", "Shadow Monarch", "🗡️", "Deep, calm, dominant aura",
            "en-US-ChristopherNeural", "-10%", "-12Hz", "Brian", 0.72f, 0.88f,
            "Arise. Fear is just a level you haven't cleared yet. Stand up, and follow my lead."
        ),
        VoicePreset(
            "bestie", "Bestie", "💖", "Bright, expressive, fun",
            "en-US-AvaNeural", "+4%", "+2Hz", "Joanna", 1.12f, 1.04f,
            "Okay wait, tell me everything. I'm so ready for this tea!",
            japaneseVoice = "ja-JP-NanamiNeural"
        ),
        VoicePreset(
            "calm", "Calm Guide", "🌙", "Soft, slow and soothing",
            "en-US-EmmaNeural", "-8%", "-2Hz", "Joanna", 0.98f, 0.88f,
            "Take a slow breath in. And out. I'm here, and we'll figure this out together.",
            japaneseVoice = "ja-JP-NanamiNeural"
        ),
        VoicePreset(
            "hype", "Hype Sensei", "🔥", "Fast, energetic, savage",
            "en-US-SteffanNeural", "+10%", "+2Hz", "Joey", 1.08f, 1.12f,
            "Bro, you call that a plan? Okay, jokes aside, here's how we fix it. Let's go!"
        ),
        VoicePreset(
            "gent", "British Gentleman", "🎩", "Polished and witty",
            "en-GB-RyanNeural", "-2%", "-2Hz", "Brian", 0.95f, 0.98f,
            "Splendid question. Allow me to explain, briefly and brilliantly."
        ),
        VoicePreset(
            "lady", "British Lady", "👑", "Elegant and clear",
            "en-GB-SoniaNeural", "+0%", "+0Hz", "Amy", 1.05f, 1.0f,
            "Right then. Let's sort this out properly, shall we?",
            japaneseVoice = "ja-JP-NanamiNeural"
        ),
        VoicePreset(
            "shadow_jp", "Shadow Monarch · 日本語", "⚔️", "Deep Japanese voice, dark aura",
            "ja-JP-KeitaNeural", "-10%", "-14Hz", "Takumi", 0.72f, 0.88f,
            "起きろ。恐怖など、まだクリアしていないレベルにすぎない。立て。俺について来い。"
        ),
        VoicePreset(
            "keita", "Keita · Japanese", "🎌", "Natural Japanese male voice",
            "ja-JP-KeitaNeural", "+0%", "+0Hz", "Takumi", 0.95f, 1.0f,
            "こんにちは、MAGIN Xです。何でも聞いてください。一緒に解決しましょう。"
        ),
        VoicePreset(
            "nanami", "Nanami · Japanese", "🌸", "Warm Japanese female voice",
            "ja-JP-NanamiNeural", "+0%", "+0Hz", "Mizuki", 1.08f, 1.0f,
            "こんにちは！今日は何をお手伝いしましょうか？なんでも話してね。",
            japaneseVoice = "ja-JP-NanamiNeural"
        ),
        VoicePreset(
            "story", "Storyteller", "📖", "Rich, cinematic narrator",
            "en-US-GuyNeural", "-6%", "-4Hz", "Matthew", 0.9f, 0.92f,
            "Long ago, in a city of neon and rain, one voice changed everything."
        ),
        VoicePreset(
            "professor", "Professor", "🎓", "Low, measured lecture voice (dark psychology)",
            "en-US-ChristopherNeural", "-8%", "-6Hz", "Matthew", 0.84f, 0.9f,
            "Every conversation is a negotiation. The question is simply whether you know you're in one."
        ),
        VoicePreset(
            "villain", "Dark Villain", "😈", "Cold, slow, menacing",
            "en-GB-ThomasNeural", "-12%", "-16Hz", "Brian", 0.65f, 0.85f,
            "You came all this way. How adorable. Now listen very carefully."
        )
    )

    fun byId(id: String): VoicePreset? = all.firstOrNull { it.id == id }

    /** "Auto" picks a voice that suits the personality. */
    fun forPersona(personaId: String): VoicePreset = byId(
        when (personaId) {
            "mentor" -> "shadow"
            "psychoroast", "roast", "psychology" -> "professor"
            "learning" -> "bestie"
            "story" -> "story"
            else -> "magin"
        }
    ) ?: all.first()

    fun resolve(choice: String, personaId: String): VoicePreset =
        if (choice == AUTO) forPersona(personaId) else byId(choice) ?: forPersona(personaId)

    /** True when a reply is mostly Japanese (kana or kanji), so an English voice would mangle it. */
    fun looksJapanese(text: String): Boolean {
        var jp = 0
        var latin = 0
        for (c in text) {
            when {
                c in '\u3040'..'\u30FF' || c in '\u4E00'..'\u9FFF' || c in '\uFF66'..'\uFF9F' -> jp++
                c in 'a'..'z' || c in 'A'..'Z' -> latin++
            }
        }
        return jp >= 4 && jp * 2 >= latin
    }

    /** Splits text for streaming playback: a short first piece (fast start), then bigger pieces. */
    fun chunks(text: String, firstMax: Int = 220, max: Int = 450): List<String> {
        val out = ArrayList<String>()
        var rest = text.trim()
        while (rest.isNotEmpty()) {
            val limit = if (out.isEmpty()) firstMax else max
            if (rest.length <= limit) { out += rest; break }
            val window = rest.take(limit + 1)
            var cut = maxOf(
                maxOf(window.lastIndexOf(". "), window.lastIndexOf("! "), window.lastIndexOf("? ")),
                maxOf(window.lastIndexOf('。'), window.lastIndexOf('！'), window.lastIndexOf('？'))
            )
            if (cut < limit / 3) cut = maxOf(maxOf(window.lastIndexOf(", "), window.lastIndexOf("; "), window.lastIndexOf(": ")), window.lastIndexOf('、'))
            if (cut < limit / 3) cut = window.lastIndexOf(' ')
            if (cut <= 0) cut = limit - 1
            out += rest.take(cut + 1).trim()
            rest = rest.drop(cut + 1).trim()
        }
        return out.filter { it.isNotBlank() }
    }
}
