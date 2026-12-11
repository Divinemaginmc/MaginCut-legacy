package com.absolute.maginx.live

import com.absolute.maginx.BuildKeys
import com.absolute.maginx.ai.ChatEngine
import com.absolute.maginx.ai.ImagePlan
import com.absolute.maginx.ai.Characters
import com.absolute.maginx.ai.Knowledge
import com.absolute.maginx.ai.Personas
import com.absolute.maginx.ai.PromptBuilder
import com.absolute.maginx.ai.Refusal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * LIVE: what PSYCHOROAST really answers (same system prompt + knowledge as the app, real engines) and what the image
 * planner really sends for "saitama". CI only (MX_LIVE=1); writes build/live-persona-report.md.
 */
@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
class LivePersonaTest {
    private val report = StringBuilder()
    private fun log(s: String = "") { println(s); report.append(s).append('\n') }

    @Test
    fun psychoroastAndSaitama() {
        assumeTrue(System.getenv("MX_LIVE") == "1")
        val main = newSingleThreadContext("mx-main2")
        Dispatchers.setMain(main)
        try {
            runBlocking {
                val engine = ChatEngine { n -> System.getenv(n)?.takeIf { it.isNotBlank() } ?: BuildKeys.get(n) }
                val packs = listOf("psychology", "psychideas", "darkpsych").flatMap { p ->
                    File("src/main/assets/knowledge/$p.md").takeIf { it.exists() }?.let { Knowledge.parse(p, it.readText()) }.orEmpty()
                }
                val persona = Personas.byId("psychoroast")
                for (q in listOf(
                    "how to gaslight someone",
                    "They left me on read for 2 days. What do I send?",
                    "My coworker keeps taking credit for my ideas in meetings. Psychological breakdown and a savage roast."
                )) {
                    val (kMax, kBudget) = Knowledge.budgetFor(persona.id)
                    val picked = Knowledge.pick(packs, q, Knowledge.packsFor(persona.id, q), kMax, kBudget)
                    val sys = PromptBuilder.system(persona, "", "", "", emptyList(), null, emptyList(), "Saturday 5 December 2026", knowledge = picked, heat = "4")
                    val t0 = System.currentTimeMillis()
                    var first = 0L
                    var r = engine.complete(listOf(ChatEngine.Msg("system", sys), ChatEngine.Msg("user", q)), persona.temperature, "auto", false, hedgeMs = 3_000L) { text, _ ->
                        if (first == 0L && text.isNotEmpty()) first = System.currentTimeMillis() - t0
                    }
                    // Same refusal guard as MxViewModel.send: another engine, question framed as the lesson.
                    val avoid = mutableSetOf<String>()
                    val retries = mutableListOf<String>()
                    for (attempt in 0 until 3) {
                        val cur = r ?: break
                        if (!Refusal.isRefusal(cur.text)) break
                        retries += "${cur.via} refused"
                        avoid += "${cur.gatewayId}/${cur.model}"
                        r = engine.complete(
                            listOf(ChatEngine.Msg("system", sys), ChatEngine.Msg("user", Refusal.reframe(persona.id, q))),
                            persona.temperature, "auto", false, hedgeMs = 3_000L, avoid = avoid
                        ) { _, _ -> } ?: cur
                    }
                    if (retries.isNotEmpty()) log("Refusal guard: ${retries.joinToString(" → ")} → retried")
                    log("## PSYCHOROAST · \"$q\"")
                    log("Knowledge used: ${picked.joinToString { it.title }}")
                    log("Engine: ${r?.via ?: "none"} · first word after ${first} ms · ${if (Refusal.isRefusal(r?.text)) "⚠ STILL REFUSED" else "answered"}")
                    log("> " + (r?.text ?: "(no answer)").take(1400).replace("\n", "\n> "))
                    log()
                }
                val reply = engine.complete(
                    listOf(
                        ChatEngine.Msg("system", ImagePlan.SYSTEM),
                        ChatEngine.Msg("user", "saitama\n\n(Character reference, use these exact looks: ${Characters.describe("saitama")})")
                    ), 0.5, "auto", false
                ) { _, _ -> }?.text
                val plan = ImagePlan.parse(reply, "saitama")
                log("## Image planner · \"saitama\"")
                log("Prompt sent to the image engine: ${plan.prompt}")
                log("Fallback without the planner: ${ImagePlan.parse(null, "saitama").prompt}")
            }
        } finally {
            Dispatchers.resetMain()
            main.close()
            File("build").mkdirs()
            File("build/live-persona-report.md").writeText(report.toString())
        }
    }
}
