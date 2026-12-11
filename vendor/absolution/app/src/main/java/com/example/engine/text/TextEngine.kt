package com.example.engine.text

import android.content.Context
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.R
import com.example.engine.Engine
import com.example.engine.EngineStat
import com.example.engine.MaginVersion

/**
 * The four Absolution type families, all bundled OFL fonts (licences in /docs/licenses):
 * - [Hero]  Archivo Black: giant slanted hero words ("ABSOLUTION", "ENGINES"), skewed by AbsHeroText.
 * - [Block] Bungee: chunky blocky story headlines ("TRANSITION STUDIO").
 * - [Hud]   Chakra Petch: HUD labels, tags, LVL chips, timecodes.
 * - [Body]  Plus Jakarta Sans: everything you read.
 */
object AbsFonts {
    val Hero = FontFamily(Font(R.font.archivo_black, FontWeight.Black))
    val Block = FontFamily(Font(R.font.bungee, FontWeight.Normal))
    val Hud = FontFamily(
        Font(R.font.chakra_petch_medium, FontWeight.Medium),
        Font(R.font.chakra_petch_semi_bold, FontWeight.SemiBold),
        Font(R.font.chakra_petch_bold, FontWeight.Bold),
    )
    val Body = FontFamily(Font(R.font.plus_jakarta_sans))
}

/**
 * **Text engine**: text and text effects. Phase 1 ships the type system; the effects library
 * (typewriter, scramble, glitch, neon flicker, liquid fill, italic slam-in…) lands in phase 4.
 */
object TextEngine : Engine {
    override val id = "text"
    override val name = "Text"
    override val role = "Type families and text effects"
    override val version = MaginVersion(1, 0)
    override val dependsOn = listOf("theme")
    override val critical = true

    override suspend fun start(ctx: Context) {
        // Fonts resolve lazily inside Compose; nothing heavy to do at boot.
    }

    override fun stats() = listOf(EngineStat("Families", "4"), EngineStat("Hero", "Archivo Black"))
}
