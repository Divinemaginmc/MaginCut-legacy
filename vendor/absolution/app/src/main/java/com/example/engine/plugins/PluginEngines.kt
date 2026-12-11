package com.example.engine.plugins

import android.content.Context
import com.example.engine.Engine
import com.example.engine.EngineStat
import com.example.engine.MaginVersion
import com.example.voice.GroqTts

/**
 * The first two plug-in engines: proof of the upgrade slot. They wrap systems that already exist
 * (Groq voices, cutscenes) so they show up, report and can be supervised like any core branch.
 */
object VoiceEngine : Engine {
    override val id = "voice"
    override val name = "Voice"
    override val role = "Groq voices, voice cast, queue and lip-sync"
    override val version = MaginVersion(1, 0)
    override val dependsOn = listOf("maginx")
    override val plugin = true

    override suspend fun start(ctx: Context) {
        // GroqTts.attach(ctx) already runs in MainActivity.onCreate.
    }

    override fun stats(): List<EngineStat> {
        val s = GroqTts.status.value
        return listOf(EngineStat("Groq today", "${s.remaining} left"), EngineStat("State", s.message.take(28)))
    }
}

object CinemaEngine : Engine {
    override val id = "cinema"
    override val name = "Cinema"
    override val role = "The ABSOLUTION film"
    override val version = MaginVersion(1, 0)
    override val dependsOn = listOf("animation", "voice")
    override val plugin = true

    @Volatile private var app: Context? = null

    override suspend fun start(ctx: Context) { app = ctx.applicationContext }

    override fun stats(): List<EngineStat> {
        if (app == null) return emptyList()
        return listOf(EngineStat("Film", "ABSOLUTION"))
    }
}
