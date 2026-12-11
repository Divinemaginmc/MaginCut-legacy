package com.absolute.maginx

import com.absolute.maginx.ai.Mind
import com.absolute.maginx.ai.stitchAnswer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MindTest {
    @Test
    fun parsesAnalysisEvenInsideAFence() {
        val reply = "Sure!\n```json\n{\"add\":[\"Is building an Android timer app\",\"x\"],\"forget\":[],\"profile\":{\"summary\":\"A direct student developer.\"," +
            "\"traits\":[\"direct\",\"curious\"],\"style\":\"Short answers with code\",\"interests\":[\"Kotlin\"],\"goals\":[\"Ship the app\"],\"avoid\":[\"long intros\"]}}\n```"
        val up = Mind.parse(reply, Mind.Profile(basedOn = 4), 1000L, 3)
        assertNotNull(up)
        up!!
        assertEquals(listOf("Is building an Android timer app"), up.add) // "x" is too short to be a fact
        val p = up.profile!!
        assertEquals("A direct student developer.", p.summary)
        assertEquals(listOf("direct", "curious"), p.traits)
        assertEquals(7, p.basedOn)
        assertEquals(1000L, p.updated)
    }

    @Test
    fun keepsOldProfileFieldsWhenTheEngineLeavesThemEmpty() {
        val old = Mind.Profile(summary = "Old summary", traits = listOf("calm"), style = "Detailed")
        val up = Mind.parse("{\"add\":[],\"forget\":[],\"profile\":{\"summary\":\"\",\"traits\":[],\"style\":\"\"}}", old, 5L, 1)!!
        assertEquals("Old summary", up.profile!!.summary)
        assertEquals(listOf("calm"), up.profile!!.traits)
        assertEquals("Detailed", up.profile!!.style)
    }

    @Test
    fun garbageIsIgnored() {
        assertNull(Mind.parse("I can't do that", Mind.Profile(), 1L, 1))
        assertNull(Mind.parse(null, Mind.Profile(), 1L, 1))
    }

    @Test
    fun profileRoundTripsAndFeedsThePrompt() {
        val p = Mind.Profile("Medical student in Nairobi.", listOf("driven"), "Bullet points", listOf("anatomy"), listOf("pass exams"), listOf("lectures"), 9L, 12)
        val back = Mind.fromJson(p.toJson().toString())
        assertEquals(p, back)
        val block = Mind.promptBlock(p)
        assertTrue(block.contains("Medical student in Nairobi."))
        assertTrue(block.contains("Bullet points"))
        assertEquals("", Mind.promptBlock(Mind.Profile()))
    }

    @Test
    fun personalMessagesTriggerLearning() {
        assertTrue(Mind.worthLearning("I'm a nurse and I work night shifts"))
        assertTrue(Mind.worthLearning("my exams start in March"))
        assertFalse(Mind.worthLearning("what is 2+2"))
        assertFalse(Mind.worthLearning("hi"))
    }

    @Test
    fun cutAnswerIsStitchedWithoutRepeating() {
        val base = "Here is the plan for your timer app. First, create a new project in Android Studio and"
        // The continuation repeats the last words before going on: the overlap is dropped.
        assertEquals(
            "$base choose Empty Activity.",
            stitchAnswer(base, "create a new project in Android Studio and choose Empty Activity.")
        )
        // A clean continuation (mid-word) is appended as is.
        assertEquals("**Hello** world", stitchAnswer("**H", "ello** world"))
        assertEquals(base, stitchAnswer(base, ""))
    }
}
