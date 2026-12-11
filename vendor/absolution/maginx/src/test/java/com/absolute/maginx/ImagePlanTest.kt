package com.absolute.maginx

import com.absolute.maginx.ai.ImagePlan
import com.absolute.maginx.ai.PromptBuilder
import com.absolute.maginx.plugins.ExposedTool
import com.absolute.maginx.plugins.PluginDef
import com.absolute.maginx.plugins.ToolDef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Image requests: planner reply parsing, choosing the plugin image tool, filling its arguments (AICreate schemas, 5 Dec). */
class ImagePlanTest {
    private fun str(max: Int) = mapOf("type" to "string", "maxLength" to max)
    private val aicreate = PluginDef("aicreate-media-studio", "AICreate Media Studio", "", kind = "mcp", url = "https://aicreate.com/api/mcp")
    private fun tool(name: String, desc: String, props: Map<String, Any?>, req: List<String> = emptyList()) =
        ExposedTool("aicreate__$name", aicreate, ToolDef(name, desc, mapOf("type" to "object", "properties" to props, "required" to req)))

    private val tools = listOf(
        tool("render_html_ad", "Build an offline HTML ad from an ad template ID.", mapOf("templateId" to str(100)), listOf("templateId")),
        tool("edit_photo", "Edit a photo by describing the change.", mapOf("image_id" to str(40), "instruction" to str(1000))),
        tool("compress_image", "Compress a batch of images as JPEG or WebP.", mapOf("image_id" to str(40))),
        tool("create_sticker", "Generate a die-cut sticker from a description.", mapOf("prompt" to str(500)), listOf("prompt")),
        tool("generate_image", "Generate an image from a text description with the FLUX model.",
            mapOf("prompt" to str(2000), "width" to mapOf("type" to "integer", "minimum" to 256, "maximum" to 1536),
                "height" to mapOf("type" to "integer", "minimum" to 256, "maximum" to 1536)), listOf("prompt"))
    )

    @Test
    fun picksTheRightTool() {
        assertEquals("generate_image", ImagePlan.pickTool(tools, sticker = false)?.tool?.name)
        assertEquals("create_sticker", ImagePlan.pickTool(tools, sticker = true)?.tool?.name)
        assertNull(ImagePlan.pickTool(tools.take(3), sticker = false))
    }

    @Test
    fun argumentsKeepShapeAndLimits() {
        val plan = ImagePlan.parse("""Sure! {"prompt": "Son Goku punches Saitama from One Punch Man, completely bald head, yellow jumpsuit, white cape", "aspect": "16:9", "caption": "🔥 Boom! ⚡"}""", "goku punching saitama")
        assertEquals("16:9", plan.aspect.label)
        assertEquals("🔥 Boom! ⚡", plan.caption)
        val a = ImagePlan.args(tools[4], plan)
        assertTrue(a["prompt"].toString().contains("bald"))
        assertEquals(1536, a["width"])
        assertEquals(896, a["height"])
        val sticker = ImagePlan.parse(null, "make an emoji of goku with sunglasses")
        assertTrue(sticker.sticker)
        assertEquals("1:1", sticker.aspect.label)
        assertTrue(sticker.prompt.startsWith("make an emoji of goku with sunglasses"))
        assertTrue(sticker.prompt.contains("spiky black hair"))
        assertEquals(setOf("prompt"), ImagePlan.args(tools[3], sticker).keys)
    }

    @Test
    fun famousCharactersAreDrawnByTheirLooks() {
        // 5 Dec 2026: "saitama" alone gave a random blond fighter. Now the looks always go in.
        val bare = ImagePlan.parse(null, "saitama")
        assertTrue(bare.prompt, bare.prompt.contains("completely bald") && bare.prompt.contains("yellow") && bare.prompt.contains("red gloves"))
        val vague = ImagePlan.parse("""{"prompt": "A powerful anime hero standing in a ruined city at sunset, dramatic lighting", "aspect": "9:16"}""", "saitama")
        assertTrue(vague.prompt, vague.prompt.contains("completely bald"))
        assertTrue(com.absolute.maginx.ai.Characters.describe("Goku vs Vegeta").let { it.contains("orange gi") && it.contains("Vegeta") })
        assertEquals("", com.absolute.maginx.ai.Characters.describe("a red fox in the snow"))
        assertEquals("", com.absolute.maginx.ai.Characters.describe("a hulking robot"))
        assertEquals("a red fox", com.absolute.maginx.ai.Characters.enrich("a red fox"))
    }

    @Test
    fun fallbackShapes() {
        assertEquals("16:9", ImagePlan.guessAspect("goku punching saitama").label)
        assertEquals("9:16", ImagePlan.guessAspect("phone wallpaper of a neon city").label)
        assertEquals("1:1", ImagePlan.guessAspect("a logo for my bakery").label)
        assertEquals("1:1", ImagePlan.parse("not json", "a red fox").aspect.label)
    }

    @Test
    fun imageRequestsAreRecognised() {
        assertEquals("goku punching saitama the best", PromptBuilder.imagePrompt("make an image of goku punching saitama the best"))
        assertEquals("goku with sunglasses", PromptBuilder.imagePrompt("make an emoji of goku with sunglasses"))
        assertEquals("a cat on a skateboard", PromptBuilder.imagePrompt("draw a cat on a skateboard"))
        assertNull(PromptBuilder.imagePrompt("How do I draw better?"))
    }
}
