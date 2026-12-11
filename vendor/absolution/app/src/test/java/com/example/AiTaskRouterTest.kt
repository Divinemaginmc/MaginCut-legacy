package com.example

import com.example.ai.AiComplexity
import com.example.ai.AiTaskRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTaskRouterTest {

    @Test
    fun `small talk and short lookups stay on the normal AI`() {
        listOf(
            "hi",
            "thanks!",
            "what time is it",
            "who won the world cup in 2018?",
            "suggest something to eat tonight",
            "what is the capital of Kenya"
        ).forEach { q ->
            assertEquals(q, AiComplexity.SIMPLE, AiTaskRouter.classify(q).complexity)
        }
    }

    @Test
    fun `code, analysis, long prompts and images go to the keyed model`() {
        val code = "Why does this crash?\n```kotlin\nval x: String = null!!\n```"
        assertEquals(AiComplexity.COMPLEX, AiTaskRouter.classify(code).complexity)

        val plan = "Write me a detailed step by step business plan for a small bakery in Nairobi with a budget"
        assertEquals(AiComplexity.COMPLEX, AiTaskRouter.classify(plan).complexity)

        val multi = "1. Compare React and Flutter\n2. Which is faster?\n3. Which should I learn first?"
        assertEquals(AiComplexity.COMPLEX, AiTaskRouter.classify(multi).complexity)

        assertEquals(AiComplexity.COMPLEX, AiTaskRouter.classify("what is this?", hasImage = true).complexity)
    }

    @Test
    fun `instant local answers handle greetings, time and maths`() {
        assertNotNull(AiTaskRouter.quickLocalAnswer("hello"))
        assertNotNull(AiTaskRouter.quickLocalAnswer("What time is it?"))
        assertTrue(AiTaskRouter.quickLocalAnswer("12*7")!!.endsWith("= 84"))
        assertTrue(AiTaskRouter.quickLocalAnswer("what is 15% of 80")!!.endsWith("= 12"))
        assertTrue(AiTaskRouter.quickLocalAnswer("calculate (3+4)/2")!!.endsWith("= 3.5"))
        assertNull(AiTaskRouter.quickLocalAnswer("explain quantum entanglement"))
        assertNull(AiTaskRouter.quickLocalAnswer("2026-11-29"))
    }

    @Test
    fun `generic local template is detected`() {
        assertTrue(AiTaskRouter.isGenericLocalAnswer("Here are a few creative sparks for \"x\":\n• ..."))
        assertTrue(!AiTaskRouter.isGenericLocalAnswer("From your saved memories:\n• Pasta"))
    }
}
