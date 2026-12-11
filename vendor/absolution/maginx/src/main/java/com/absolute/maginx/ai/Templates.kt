package com.absolute.maginx.ai

/**
 * Image templates for the Images screen. Previews are pre-rendered by CI into assets/tpl/<id>.jpg
 * (see .github/workflows/build-apk.yml, step "MAGIN X - template previews"); the phone fills any gaps
 * itself, one at a time, and every tile has a gradient + emoji fallback so nothing is ever blank.
 *
 * Keep one template per line in exactly this format — the CI script parses it:
 *   T(<id>, <name>, <emoji>, Cat.<X>, <prompt>), each value in double quotes
 * Photo templates (they restyle the user's own photo) use
 *   P(<id>, <name>, <emoji>, <edit instruction>, <preview prompt>)
 * and CI renders their preview from the preview prompt.
 */
enum class Cat(val label: String) { TRENDING("Trending"), PHOTO("Your photo"), TEMPLATES("Templates"), STYLES("Styles") }

/** [edit] != null means "choose or take a photo, then apply this instruction to it". */
data class Template(
    val id: String, val name: String, val emoji: String, val cat: Cat, val prompt: String, val edit: String? = null,
    /** https preview for templates added from the Owner Console (built-in ones use assets/tpl/<id>.jpg). */
    val image: String? = null
) {
    /** Stable gradient for the fallback tile. */
    val colors: Pair<Long, Long>
        get() {
            val palette = listOf(
                0xFF3A1C71 to 0xFFD76D77, 0xFF0F2027 to 0xFF2C5364, 0xFF42275A to 0xFF734B6D, 0xFF134E5E to 0xFF71B280,
                0xFF1F1C2C to 0xFF928DAB, 0xFF4B1248 to 0xFFF0C27B, 0xFF0B486B to 0xFFF56217, 0xFF200122 to 0xFF6F0000,
                0xFF16222A to 0xFF3A6073, 0xFF5A3F37 to 0xFF2C7744, 0xFF1A2980 to 0xFF26D0CE, 0xFF614385 to 0xFF516395
            )
            return palette[(id.hashCode() and 0x7fffffff) % palette.size]
        }
    val seed: Int get() = (id.hashCode() and 0x7fff) + 11
}

private fun T(id: String, name: String, emoji: String, cat: Cat, prompt: String) = Template(id, name, emoji, cat, prompt)

private fun P(id: String, name: String, emoji: String, edit: String, preview: String) =
    Template(id, name, emoji, Cat.PHOTO, preview, edit = "$edit Keep the person's face, identity, expression and pose recognisable. High quality, no text, no watermark.")

object Templates {
    val all: List<Template> = listOf(
        // ------------------------------------------------------------ Your photo (edits the user's own picture)
        P("p_anime", "Anime", "🌸", "Redraw this photo as a high-quality Japanese anime illustration: clean line art, cel shading, big expressive eyes, vibrant colours, soft cinematic light, detailed anime background.", "anime illustration of a young man in a hoodie on a tokyo street at sunset, cel shading, clean line art, vibrant colours"),
        P("p_shadow", "Shadow Monarch", "🗡️", "Transform the person in this photo into a dark fantasy hunter with a black long coat, glowing purple eyes, swirling shadow aura and an army of shadow soldiers behind them, manhwa style, dramatic lighting.", "manhwa style dark fantasy hunter in a black coat with glowing purple eyes and swirling shadow aura, shadow soldiers behind, dramatic lighting"),
        P("p_caricature", "Caricature", "🤪", "Turn the person in this photo into a funny, friendly caricature with a big head, exaggerated but flattering features, small body, colourful digital painting, plain light background.", "funny friendly caricature of a smiling man with a big head and small body, colourful digital painting, plain background"),
        P("p_sketch", "Sketch", "✏️", "Turn this photo into a detailed graphite pencil sketch on textured white paper, fine cross-hatching, realistic shading, artist signature-free.", "detailed graphite pencil sketch portrait of a young woman on textured paper, cross-hatching, realistic shading"),
        P("p_sticker", "Stickers", "🏷️", "Turn the person in this photo into a cute chibi sticker with a thick white die-cut border, glossy vector style, bright colours, on a plain light grey background.", "cute chibi sticker of a smiling girl with a thick white die-cut border, glossy vector style, plain grey background"),
        P("p_booth", "Photo booth", "📸", "Turn this photo into a vintage black-and-white photo booth strip with four frames of the same person making different fun poses and expressions, film grain.", "vintage black and white photo booth strip with four frames of a friend making funny faces, film grain"),
        P("p_y2k", "Y2K digicam", "📷", "Make this photo look like it was taken in 2003 on a cheap digital camera with harsh on-camera flash, slight overexposure, low-res digital noise, an orange date stamp in the corner, Y2K party vibe.", "early 2000s digital camera photo with harsh flash of friends at a party, orange date stamp, y2k vibe, low-res noise"),
        P("p_80s", "'80s flashback", "📼", "Restyle this photo as a 1980s school yearbook portrait: laser backdrop, big feathered hair, retro clothing, soft focus, warm film colours.", "1980s yearbook portrait with laser background, big feathered hair, retro clothes, soft focus, warm film colours"),
        P("p_figure", "Collector figure", "🧸", "Turn the person in this photo into a collectible action figure inside a retail blister package with their name on the box, matching accessories in the plastic slots, studio product photo.", "collectible action figure of a young man in a retail blister package with accessories, studio product photo"),
        P("p_ukiyoe", "Ukiyo-e", "🗾", "Restyle this photo as a traditional Japanese ukiyo-e woodblock print with flat colours, bold outlines, washi paper texture, waves and Mount Fuji in the background.", "japanese ukiyo-e woodblock print portrait of a person, mount fuji and great wave behind, washi paper texture"),
        P("p_cyber", "Cyber Tokyo", "🌃", "Put the person from this photo on a rainy neon street in Tokyo at night, cyberpunk outfit, glowing signs reflecting on wet ground, cinematic photo.", "cyberpunk portrait of a person on a rainy neon tokyo street at night, glowing signs, cinematic"),
        P("p_3d", "3D cartoon", "🎬", "Turn the person in this photo into a charming 3D animated movie character with soft lighting, big expressive eyes, detailed hair and a colourful background.", "charming 3d animated movie character of a smiling boy, soft lighting, big expressive eyes, colourful background"),
        P("p_clay", "Claymation", "🧱", "Turn this photo into a claymation stop-motion scene: the person made of plasticine with visible fingerprints, handmade miniature set, warm studio light.", "claymation stop motion character made of plasticine with fingerprints, handmade miniature set, warm light"),
        P("p_headshot", "Pro headshot", "💼", "Turn this into a professional studio headshot for LinkedIn: smart business outfit, soft key light, neutral grey backdrop, sharp focus, natural skin.", "professional linkedin studio headshot of a confident woman in a blazer, neutral grey backdrop, soft light"),
        P("p_comic", "Comic book", "💥", "Redraw this photo as a bold American comic book panel with ink outlines, halftone dots, dynamic action pose and a dramatic city background.", "american comic book panel of a hero in a dynamic pose, ink outlines, halftone dots, city background"),
        P("p_watercolor", "Watercolour", "🎨", "Repaint this photo as a soft watercolour painting with loose brush strokes, paint bleeds, gentle pastel colours on cold-press paper.", "soft watercolour portrait painting of a woman, loose brush strokes, pastel colours, paper texture"),
        // ------------------------------------------------------------ Trending
        T("anime_hunter", "Anime hunter", "🗡️", Cat.TRENDING, "anime portrait of a dark-haired hunter with glowing violet eyes and a black shadow aura, korean manhwa style, dramatic lighting, detailed"),
        T("cyber_tokyo", "Cyberpunk Tokyo", "🌃", Cat.TRENDING, "cyberpunk Tokyo at night, Shibuya crossing in the rain, neon kanji signs, flying cars, reflections, cinematic"),
        T("clay_figure", "Clay figure", "🧸", Cat.TRENDING, "cute claymation figure of a smiling robot, pastel background, soft studio light, 3d render"),
        T("action_figure", "Action figure box", "🦸", Cat.TRENDING, "collectible action figure of a gamer in a toy blister box with accessories, product photo"),
        T("pixar_style", "3D cartoon", "🎬", Cat.TRENDING, "3d animated movie style character, a curious kid explorer, big expressive eyes, vibrant colors"),
        T("lego_scene", "Brick world", "🧱", Cat.TRENDING, "toy brick diorama of a busy Akihabara street in Tokyo, colorful plastic bricks, tilt-shift photo"),
        T("pet_royal", "Royal pet portrait", "👑", Cat.TRENDING, "renaissance oil portrait of a dog dressed as a king with crown and velvet cape, museum lighting"),
        T("future_self", "Future me", "🚀", Cat.TRENDING, "astronaut portrait in a futuristic space station window, earth behind, cinematic rim light"),
        T("mini_world", "Tiny world", "🔍", Cat.TRENDING, "miniature tiny people building a city on a desk keyboard, macro photography, shallow depth of field"),
        T("neon_samurai", "Neon samurai", "⚔️", Cat.TRENDING, "samurai warrior in a neon-lit alley, rain, glowing katana, synthwave colors, dramatic"),
        T("fantasy_hero", "Fantasy hero", "🐉", Cat.TRENDING, "epic fantasy hero standing on a cliff facing a dragon at sunset, painterly, highly detailed"),
        T("cozy_room", "Cozy game room", "🎮", Cat.TRENDING, "cozy gamer bedroom at night, rgb lights, rain on window, plants, isometric 3d illustration"),
        T("sakura_fuji", "Sakura dream", "🌸", Cat.TRENDING, "surreal Mount Fuji under a giant glowing moon, cherry blossom petals floating over a red torii gate, dreamy colors"),
        T("glass_logo", "Liquid glass", "💎", Cat.TRENDING, "abstract liquid glass shapes floating, iridescent, deep blue and purple, ultra smooth 3d render"),
        T("comic_panel", "Comic hero", "💥", Cat.TRENDING, "comic book panel of a superhero landing in a city street, bold ink lines, halftone dots, action"),
        T("vaporwave", "Vaporwave", "🌴", Cat.TRENDING, "vaporwave sunset with palm trees, greek statue, grid floor, pink and teal, retro aesthetic"),
        T("steampunk", "Steampunk city", "⚙️", Cat.TRENDING, "steampunk flying city with brass gears and airships, golden hour, intricate detail"),
        T("underwater", "Underwater kingdom", "🐠", Cat.TRENDING, "underwater coral kingdom with glowing jellyfish and a sunken palace, light rays, fantasy"),
        T("space_cat", "Space cat", "🐱", Cat.TRENDING, "cute cat astronaut floating among planets and stars, digital painting, whimsical"),
        T("chibi", "Chibi sticker", "🍡", Cat.TRENDING, "chibi character of a happy student with headphones, kawaii sticker style, white outline"),

        // ------------------------------------------------------------ Templates (practical)
        T("profile_pic", "Profile picture", "🙂", Cat.TEMPLATES, "stylish profile picture avatar of a confident young person, smooth gradient background, soft light"),
        T("logo_mark", "Logo", "🔷", Cat.TEMPLATES, "minimal modern logo mark for a tech brand, flat vector, centered, white background"),
        T("wallpaper", "Phone wallpaper", "📱", Cat.TEMPLATES, "abstract flowing waves phone wallpaper, deep blue and violet, glossy, minimal"),
        T("birthday_card", "Birthday card", "🎂", Cat.TEMPLATES, "colourful birthday card illustration with balloons, cake and confetti, joyful"),
        T("yt_thumb", "YouTube thumbnail", "▶️", Cat.TEMPLATES, "bold youtube thumbnail background, explosive colors, dramatic lighting, high contrast"),
        T("event_poster", "Event poster", "🎤", Cat.TEMPLATES, "retro concert poster with a singer silhouette, bold shapes, grain texture, space for text"),
        T("tattoo", "Tattoo design", "🖋️", Cat.TEMPLATES, "fine line tattoo design of a lion and roses, black ink on white paper"),
        T("interior", "Room makeover", "🛋️", Cat.TEMPLATES, "cozy modern living room interior, warm lights, plants, wooden floor, magazine photo"),
        T("product_shot", "Product shot", "📦", Cat.TEMPLATES, "premium product photo of a perfume bottle on a stone pedestal, studio light, reflections"),
        T("ramen_photo", "Food photo", "🍜", Cat.TEMPLATES, "steaming bowl of tonkotsu ramen with chashu, soft egg and nori, food photography, warm light"),
        T("book_cover", "Book cover", "📚", Cat.TEMPLATES, "mysterious fantasy book cover with a lone traveler and a glowing forest, epic, space for title"),
        T("album_cover", "Album cover", "💿", Cat.TEMPLATES, "moody album cover art, silhouette under a red streetlight, film grain, artistic"),
        T("game_icon", "App icon", "🕹️", Cat.TEMPLATES, "glossy mobile game app icon of a fire sword, rounded square, vibrant 3d"),
        T("emoji_pack", "Custom emoji", "😎", Cat.TEMPLATES, "custom 3d emoji of a cool face with sunglasses, glossy, white background"),
        T("business_card", "Business card", "💼", Cat.TEMPLATES, "elegant business card design mockup, dark marble and gold, minimal luxury"),
        T("infographic", "Infographic", "📊", Cat.TEMPLATES, "clean flat infographic illustration about saving money, icons and charts, pastel colors"),
        T("coloring_page", "Colouring page", "🖍️", Cat.TEMPLATES, "kids colouring page of an elephant in a jungle, clean black outlines, white background"),
        T("meme_bg", "Meme template", "🤣", Cat.TEMPLATES, "funny surprised cat looking at camera, meme style photo, bright"),
        T("banner", "Channel banner", "🖼️", Cat.TEMPLATES, "wide gaming channel banner background, neon purple and cyan, abstract tech shapes"),
        T("character_sheet", "Character design", "🧝", Cat.TEMPLATES, "character design sheet of a futuristic samurai warrior, front and side view, concept art"),

        // ------------------------------------------------------------ Styles
        T("st_watercolor", "Watercolor", "🎨", Cat.STYLES, "a lighthouse by the sea, loose watercolor illustration, paper texture, soft washes"),
        T("st_oil", "Oil painting", "🖌️", Cat.STYLES, "a market woman selling mangoes, classical oil painting, dramatic chiaroscuro lighting"),
        T("st_pixel", "Pixel art", "👾", Cat.STYLES, "a knight in a forest, 16-bit pixel art, vibrant colours, retro game scene"),
        T("st_sketch", "Pencil sketch", "✏️", Cat.STYLES, "an old man smiling, detailed graphite pencil sketch, cross hatching, paper"),
        T("st_ukiyoe", "Ukiyo-e", "🌊", Cat.STYLES, "a great wave crashing near a fishing boat, ukiyo-e japanese woodblock print"),
        T("st_lowpoly", "Low poly", "🔺", Cat.STYLES, "a fox in a meadow, low poly 3d art, geometric facets, soft pastel lighting"),
        T("st_neon", "Neon line", "💡", Cat.STYLES, "a tiger head made of glowing neon lines on a dark brick wall"),
        T("st_papercut", "Paper cut", "✂️", Cat.STYLES, "a mountain landscape with layered paper cut art, depth, soft shadows, pastel"),
        T("st_graffiti", "Graffiti", "🖍", Cat.STYLES, "the word HYPE as colorful street graffiti on a concrete wall, spray paint drips"),
        T("st_cinematic", "Cinematic", "🎥", Cat.STYLES, "a lone rider crossing a desert, cinematic film still, anamorphic lens, golden hour"),
        T("st_noir", "Film noir", "🕵️", Cat.STYLES, "a detective under a streetlight in the rain, black and white film noir, high contrast"),
        T("st_isometric", "Isometric", "🏙️", Cat.STYLES, "a tiny coffee shop, isometric 3d illustration, cute, soft colors"),
        T("st_sumie", "Sumi-e ink", "🖌️", Cat.STYLES, "a lone crane flying over misty mountains and a pagoda, japanese sumi-e ink wash painting, minimal"),
        T("st_stained", "Stained glass", "⛪", Cat.STYLES, "a phoenix rising, stained glass window art, glowing colors, lead lines"),
        T("st_vector", "Flat vector", "🟦", Cat.STYLES, "a cyclist in the city, flat vector illustration, bold simple shapes, limited palette"),
        T("st_chalk", "Chalkboard", "🧑‍🏫", Cat.STYLES, "a rocket launching, chalk drawing on a blackboard, hand drawn"),
        T("st_origami", "Origami", "🦢", Cat.STYLES, "an origami crane flock flying over paper mountains, folded paper art, studio light"),
        T("st_mosaic", "Mosaic", "🧩", Cat.STYLES, "a sunflower, ancient roman mosaic tiles, rich colors"),
        T("st_glitch", "Glitch art", "📺", Cat.STYLES, "a portrait dissolving into digital glitch art, rgb split, scanlines"),
        T("st_baroque", "Baroque", "🏛️", Cat.STYLES, "an angel among clouds, baroque painting, gold light, dramatic composition")
    )

    /** Trending also leads with a few "Your photo" styles, like the big apps do. */
    /** Templates published from the Owner Console (see MxViewModel.syncRemote); shown first in their tab. */
    @Volatile var remote: List<Template> = emptyList()

    fun of(cat: Cat): List<Template> {
        val r = remote.filter { it.cat == cat }
        val builtIn = if (cat == Cat.TRENDING) all.filter { it.cat == Cat.PHOTO }.take(4) + all.filter { it.cat == Cat.TRENDING }
        else all.filter { it.cat == cat }
        return r + builtIn.filter { b -> r.none { it.id == b.id } }
    }
}
