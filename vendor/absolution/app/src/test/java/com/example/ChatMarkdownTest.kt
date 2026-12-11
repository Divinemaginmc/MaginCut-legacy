package com.example

import com.example.ui.chat.ChatMarkdownParser
import com.example.ui.chat.ChatMarkdownParser.Style
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatMarkdownTest {
    private fun flat(s: String) = ChatMarkdownParser.parse(s).joinToString("|") { "${it.style}:${it.text}" }

    @Test
    fun `bold numbers lose their asterisks`() {
        assertEquals("PLAIN:HP |BOLD:490 → 470|PLAIN: now", flat("HP **490 → 470** now"))
        assertEquals("BOLD:boom", flat("__boom__"))
    }

    @Test
    fun `italic and code`() {
        assertEquals("PLAIN:so |ITALIC:dramatic", flat("so *dramatic*"))
        assertEquals("PLAIN:run |CODE:/help", flat("run `/help`"))
    }

    @Test
    fun `plain math and identifiers stay untouched`() {
        assertEquals("PLAIN:snake_case_name", flat("snake_case_name"))
        assertEquals("PLAIN:2 * 3 * 4", flat("2 * 3 * 4"))
        assertEquals("PLAIN:** lonely", flat("** lonely"))
        assertEquals(Style.PLAIN, ChatMarkdownParser.parse("hello").single().style)
    }
}
