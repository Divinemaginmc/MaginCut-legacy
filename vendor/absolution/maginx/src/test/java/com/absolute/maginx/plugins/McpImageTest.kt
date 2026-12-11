package com.absolute.maginx.plugins

import com.absolute.maginx.ai.PluginAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pictures from MCP tools reach the chat. Shapes copied from real servers: AICreate's create_sticker (probed 5 Dec)
 * answers with an "image" content block (base64 PNG) plus text that says "the image is shown in the AICreate widget".
 */
class McpImageTest {
    private val png = "iVBORw0KGgoAAAANSUhEUgAAAwAAAAMACAIAAAAc45fZ" + "A".repeat(400)

    @Test
    fun aicreateStickerImageIsKept() {
        val r = McpClient.toolResult(
            mapOf(
                "content" to listOf(
                    mapOf("type" to "image", "data" to png, "mimeType" to "image/png"),
                    mapOf("type" to "text", "text" to "Done — the image is shown in the AICreate widget, where the user can download it.")
                ),
                "structuredContent" to mapOf("tool" to "create_sticker", "siteUrl" to "https://aicreate.com/sticker-generator/", "imageId" to "33be40ff")
            )
        )
        assertEquals(1, r.images.size)
        assertEquals("image/png", r.images[0].mime)
        assertEquals(png, r.images[0].data)
        assertTrue(r.text, r.text.contains("[image 1 (image/png)]"))
        assertFalse(r.text.contains(png))
        assertFalse(r.isError)
    }

    @Test
    fun linksBlobsAndStructuredUrls() {
        val r = McpClient.toolResult(
            mapOf(
                "content" to listOf(
                    mapOf("type" to "resource_link", "uri" to "https://cdn.example.com/a.png", "name" to "a"),
                    mapOf("type" to "resource", "resource" to mapOf("uri" to "file:///b.jpg", "mimeType" to "image/jpeg", "blob" to png)),
                    mapOf("type" to "resource_link", "uri" to "https://example.com/report.pdf", "name" to "report"),
                    mapOf("type" to "resource", "resource" to mapOf("uri" to "ui://x/w.html", "mimeType" to "image/svg+xml", "blob" to png))
                )
            )
        )
        assertEquals(2, r.images.size)
        assertEquals("https://cdn.example.com/a.png", r.images[0].url)
        assertEquals("image/jpeg", r.images[1].mime)
        assertTrue(r.text, r.text.contains("[report](https://example.com/report.pdf)"))

        val s = McpClient.toolResult(mapOf("content" to listOf(mapOf("type" to "text", "text" to "ok")),
            "structuredContent" to mapOf("result" to mapOf("imageUrl" to "https://img.example.com/x?id=1", "page" to "https://example.com/"),
                "gallery" to listOf("https://img.example.com/y.webp"))))
        assertEquals(listOf("https://img.example.com/x?id=1", "https://img.example.com/y.webp"), s.images.map { it.url })

        val none = McpClient.toolResult(mapOf("content" to listOf(mapOf("type" to "text", "text" to "plain answer"))))
        assertTrue(none.images.isEmpty())
        assertEquals("plain answer", none.text)
    }

    @Test
    fun modelIsToldTheTruth() {
        assertEquals("", PluginAgent.imageNote(0, 0))
        assertTrue(PluginAgent.imageNote(1, 1).contains("now shown to the user"))
        assertTrue(PluginAgent.imageNote(2, 1).contains("1 more couldn't be loaded"))
        assertTrue(PluginAgent.imageNote(1, 0).contains("can NOT see it"))
        assertTrue(PluginHost.WIDGET_NOTE.contains("cannot display"))
    }

    @Test
    fun widgetFlagSurvivesSaving() {
        val p = PluginDef("aicreate", "AICreate", "", kind = "mcp", url = "https://aicreate.com/api/mcp",
            tools = listOf(ToolDef("merge_pdfs", "Combine PDFs", widget = true), ToolDef("create_sticker", "Sticker")))
        val back = Manifest.fromMap(Manifest.toMap(p))!!
        assertEquals(listOf(true, false), back.tools.map { it.widget })
    }
}
