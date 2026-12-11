package com.example.engine.maginx

import android.content.Context
import com.example.ai.magin.MaginX
import com.example.engine.Engine
import com.example.engine.EngineStat
import com.example.engine.MaginVersion
import com.example.voice.GroqTts

/**
 * **MAGIN-X**: the AI engine that runs every AI task.
 * Phase 1 adopts the existing MAGIN-X stack (cores, chat agent, mob brains, budgets) under the engine tree and
 * reports it live. The single `run(task)` front door and priority queue (chat > cutscene lines > banter >
 * background) arrive in phase 5, together with the liquid-glass MAGIN-X panel.
 */
object MaginXEngine : Engine {
    override val id = "maginx"
    override val name = "MAGIN-X"
    override val role = "AI engine: every AI task"
    override val version = MaginVersion(1, 0)
    override val dependsOn = listOf("storage")

    override suspend fun start(ctx: Context) {
        // MaginX.init(ctx) already runs in MainActivity.onCreate (keys, cores). Nothing to repeat here.
    }

    override fun stats(): List<EngineStat> = buildList {
        add(EngineStat("Core", MaginX.lastEngine.value.ifBlank { "MAGIN-X" }))
        val busy = MaginX.inFlight.value
        add(EngineStat("Tasks", if (busy > 0) "$busy running" else "idle"))
        add(EngineStat("Groq left", "${GroqTts.remaining()}"))
    }
}
