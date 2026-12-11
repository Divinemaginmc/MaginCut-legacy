package com.absolute.maginx.ai

import com.absolute.maginx.plugins.ExposedTool
import com.absolute.maginx.plugins.PJson
import com.absolute.maginx.plugins.asObj

/**
 * Turns a short request ("goku punching saitama the best") into what image models need: a detailed English prompt that
 * spells out who/what is in it (models don't know that Saitama is bald), the best shape, and a fun one-line caption.
 * Also finds the best image tool among the installed plugins and fills in its arguments.
 */
object ImagePlan {
    data class Plan(val prompt: String, val aspect: ImageGen.Aspect, val caption: String, val sticker: Boolean)

    val SYSTEM = """
        You write prompts for an AI image generator (FLUX-class). Reply with ONLY one JSON object, no code fences:
        {"prompt": "...", "aspect": "16:9" | "9:16" | "1:1" | "4:5", "caption": "..."}
        prompt: one rich English paragraph, 60-120 words. Keep exactly what the user asked for, then add:
        - every named character, person or brand drawn by LOOKS, because the model may not know names: hair (or bald),
          face, outfit and colours, signature items, the source (e.g. "Saitama from One Punch Man: completely bald shiny
          head, no hair, yellow jumpsuit, white cape, red gloves and boots");
        - the action and pose made clear and dynamic (who does what to whom), camera angle, setting, lighting, mood;
        - the art style: official anime key visual for anime characters, photo-realistic for real scenes, the user's
          style if they gave one; "highly detailed, sharp focus, vibrant colours".
        Drop filler like "the best", "please", "an image of". No text or watermarks in the picture unless asked.
        aspect: 16:9 for scenes, fights, landscapes, wallpapers for desktop; 9:16 for phone wallpapers, posters, full-body
        characters standing; 1:1 for logos, icons, stickers, emojis, avatars, portraits; 4:5 for social posts.
        caption: one short, hype line for the chat with 1-2 emojis that fits the picture (e.g. "🔥 Goku just sent Saitama
        flying! ⚡"). Same language as the user.
    """.trimIndent()

    private val stickerRx = Regex("\\b(stickers?|emojis?|emoticons?|die-?cut)\\b", RegexOption.IGNORE_CASE)

    fun wantsSticker(text: String) = stickerRx.containsMatchIn(text)

    fun aspectByLabel(label: String?): ImageGen.Aspect? = ImageGen.aspects.firstOrNull { it.label == label?.trim() }

    /** Shape from the words alone (when the planner is unreachable). */
    fun guessAspect(text: String): ImageGen.Aspect {
        val t = text.lowercase()
        val label = when {
            Regex("\\b(phone|mobile|story|stories|reel|tiktok|poster|portrait mode|vertical)\\b").containsMatchIn(t) -> "9:16"
            Regex("\\b(logo|icon|sticker|emoji|avatar|pfp|profile pic)").containsMatchIn(t) -> "1:1"
            Regex("\\b(fight|fighting|punch|punching|battle|vs\\.?|versus|landscape|scene|wallpaper|banner|cinematic|city|race|chase)\\b").containsMatchIn(t) -> "16:9"
            else -> "1:1"
        }
        return aspectByLabel(label) ?: ImageGen.aspects[0]
    }

    /** Planner reply -> Plan; falls back to the user's own words. */
    fun parse(reply: String?, request: String): Plan {
        val sticker = wantsSticker(request)
        val obj = reply?.let { r ->
            val s = r.indexOf('{')
            val e = r.lastIndexOf('}')
            if (s >= 0 && e > s) PJson.parseOrNull(r.substring(s, e + 1)).asObj() else null
        }
        var prompt = (obj?.get("prompt") as? String)?.trim()?.takeIf { it.length >= 20 }
        // A famous character the planner didn't describe (or no planner at all): add the looks ourselves.
        val looks = Characters.describe(request)
        if (prompt != null && looks.isNotBlank() && !prompt.contains(looks.substringAfter(": ").take(25), ignoreCase = true)) {
            prompt = "$prompt. $looks."
        }
        val aspect = if (sticker) aspectByLabel("1:1")!! else aspectByLabel(obj?.get("aspect") as? String) ?: guessAspect(request)
        val caption = (obj?.get("caption") as? String)?.trim()?.take(160).orEmpty()
        return Plan(
            prompt = (prompt ?: Characters.enrich(request)).take(1900),
            aspect = aspect,
            caption = caption,
            sticker = sticker
        )
    }

    private val makeName = Regex("(generate|create|make|draw|text_?to_?image|txt2img|paint|render)", RegexOption.IGNORE_CASE)
    private val imageWord = Regex("(image|picture|photo|art|illustration|img|flux|sdxl|diffusion|draw)", RegexOption.IGNORE_CASE)
    private val notGen = Regex("(edit|remove|compress|convert|resize|crop|search|upscale|filter|collage|describe|analy|caption|pdf|qr|ocr|banner|ad_|_ad\\b|list|template|video|gif|meme|lut|background)", RegexOption.IGNORE_CASE)
    private val promptKeys = listOf("prompt", "description", "text", "input", "query", "idea", "instruction")

    /** The installed plugin tool best suited to drawing this, or null. Stickers prefer a sticker tool. */
    fun pickTool(exposed: List<ExposedTool>, sticker: Boolean): ExposedTool? = exposed
        .filter { it.plugin.kind == "mcp" || it.plugin.kind == "http" }
        .mapNotNull { t -> score(t, sticker).takeIf { it > 0 }?.let { t to it } }
        .maxByOrNull { it.second }?.first

    fun score(t: ExposedTool, sticker: Boolean): Int {
        val n = t.tool.name
        val d = t.tool.description
        if (promptKey(t) == null) return 0
        val isSticker = Regex("sticker|emoji", RegexOption.IGNORE_CASE).containsMatchIn(n)
        var s = when {
            isSticker -> if (sticker) 30 else 0
            Regex("^(generate|create|make)_?(an_?)?(image|picture|art|illustration)s?$", RegexOption.IGNORE_CASE).matches(n) -> 25
            Regex("text_?to_?image|txt2img|image_?gen", RegexOption.IGNORE_CASE).containsMatchIn(n) -> 22
            makeName.containsMatchIn(n) && imageWord.containsMatchIn(n) && !notGen.containsMatchIn(n) -> 15
            Regex("generat\\w* an? (image|picture)|text-to-image|image generation", RegexOption.IGNORE_CASE).containsMatchIn(d) && !notGen.containsMatchIn(n) -> 8
            else -> 0
        }
        if (s > 0 && Regex("\\bflux\\b", RegexOption.IGNORE_CASE).containsMatchIn(d)) s += 2
        return s
    }

    @Suppress("UNCHECKED_CAST")
    private fun props(t: ExposedTool): Map<String, Any?> = (t.tool.schema["properties"] as? Map<String, Any?>).orEmpty()

    fun promptKey(t: ExposedTool): String? {
        val p = props(t)
        promptKeys.firstOrNull { k -> p.containsKey(k) }?.let { return it }
        val req = (t.tool.schema["required"] as? List<*>)?.map { it.toString() }.orEmpty()
        return req.firstOrNull { k -> p[k].asObj()?.get("type") == "string" }
    }

    /** Arguments for the chosen tool: the prompt, plus the shape when the tool takes one. */
    fun args(t: ExposedTool, plan: Plan): Map<String, Any?> {
        val p = props(t)
        val key = promptKey(t) ?: "prompt"
        val max = (p[key].asObj()?.get("maxLength") as? Number)?.toInt() ?: 2000
        val out = linkedMapOf<String, Any?>(key to plan.prompt.take(max))
        fun limit(name: String, v: Int): Int {
            val s = p[name].asObj()
            val lo = (s?.get("minimum") as? Number)?.toInt() ?: 256
            val hi = (s?.get("maximum") as? Number)?.toInt() ?: 1536
            return ((v + 32) / 64 * 64).coerceIn(lo, hi)
        }
        if (p.containsKey("width") && p.containsKey("height")) {
            // Keep the shape, biggest size the tool allows.
            val hi = (p["width"].asObj()?.get("maximum") as? Number)?.toInt() ?: 1344
            val scale = hi.toDouble() / maxOf(plan.aspect.w, plan.aspect.h)
            out["width"] = limit("width", (plan.aspect.w * scale).toInt())
            out["height"] = limit("height", (plan.aspect.h * scale).toInt())
        }
        listOf("aspect_ratio", "aspectRatio", "aspect", "ratio").firstOrNull { p.containsKey(it) }?.let { k ->
            val enum = (p[k].asObj()?.get("enum") as? List<*>)?.map { it.toString() }
            val label = plan.aspect.label
            val word = when { plan.aspect.w > plan.aspect.h -> "landscape"; plan.aspect.w < plan.aspect.h -> "portrait"; else -> "square" }
            out[k] = when {
                enum == null -> label
                label in enum -> label
                else -> enum.firstOrNull { it.contains(word, true) } ?: enum.first()
            }
        }
        return out
    }
}
