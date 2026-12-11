package com.absolute.maginx.ai

import com.absolute.maginx.data.ChatThread
import com.absolute.maginx.data.SavedPrompt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Quick command or reusable prompt surfaced when the user types `/` in the chat composer or opens Prompts. */
data class SlashCommand(
    val trigger: String,
    val title: String,
    val subtitle: String,
    val emoji: String,
    val action: Action
) {
    sealed class Action {
        object ToggleWeb : Action()
        object ToggleThink : Action()
        object ToggleImage : Action()
        object OpenVoice : Action()
        object NewChat : Action()
        data class InsertPrompt(val prompt: String) : Action()
        data class SwitchPersona(val personaId: String, val prefill: String = "") : Action()
    }
}

object SlashCommands {

    val builtInPrompts: List<SavedPrompt> = listOf(
        SavedPrompt("bp_summarize", "5-Bullet Executive Summary", "Summarize this clearly in 5 punchy bullets with the single key takeaway at the bottom:\n\n", "Study"),
        SavedPrompt("bp_code_review", "Senior Code Review", "Review this code for bugs, race conditions, security flaws, and performance bottlenecks. Show exact fixes:\n\n```\n\n```", "Code"),
        SavedPrompt("bp_eli12", "Explain Like I'm 12", "Explain this simply using one vivid everyday analogy and zero jargon: ", "Study"),
        SavedPrompt("bp_decision", "Pros, Cons & Verdict Table", "Compare these options in a Markdown table (Option | Best For | Biggest Risk | Cost), then give a clear recommendation:\n\n", "Work"),
        SavedPrompt("bp_email", "Sharp Professional Email", "Write a concise, polite, ready-to-send email with a clear subject line for this situation:\n\n", "Work"),
        SavedPrompt("bp_roast_me", "Clean Roast Battle", "Give me 5 creative, funny roast lines I can fire back with, plus a one-line finisher, based on:\n\n", "Fun"),
        SavedPrompt("bp_flashcards", "Active Recall Quiz", "Turn these notes into 5 active-recall flashcards (Question -> Hidden Answer at the bottom):\n\n", "Study"),
        SavedPrompt("bp_web_game", "Single-File HTML5 Mini-Game", "Build a complete, responsive, dark-mode playable HTML5 game in one ```html block with touch controls, score tracking, and smooth animations about: ", "Code")
    )

    val commands: List<SlashCommand> = listOf(
        SlashCommand("/web", "Web search", "Search the live web for your next message", "🌐", SlashCommand.Action.ToggleWeb),
        SlashCommand("/think", "Think longer", "Use deeper reasoning models", "💡", SlashCommand.Action.ToggleThink),
        SlashCommand("/image", "Create image", "Turn words into an AI image", "🎨", SlashCommand.Action.ToggleImage),
        SlashCommand("/voice", "Voice mode", "Talk hands-free with MAGIN X", "🎙️", SlashCommand.Action.OpenVoice),
        SlashCommand("/new", "New chat", "Start a fresh conversation", "✨", SlashCommand.Action.NewChat),
        SlashCommand("/coder", "Coder mode", "Switch to senior engineer mode", "💻", SlashCommand.Action.SwitchPersona("coder")),
        SlashCommand("/roast", "Roast Master", "Switch to roast coach mode", "🔥", SlashCommand.Action.SwitchPersona("roast")),
        SlashCommand("/psych", "Psychology", "Switch to serious psychology expert", "🧠", SlashCommand.Action.SwitchPersona("psychology")),
        SlashCommand("/creative", "Creative Director", "Plan films, brands, UI or games", "🎬", SlashCommand.Action.SwitchPersona("creative")),
        SlashCommand("/summarize", "Summarize", "Summarize text into 5 key bullets", "📝", SlashCommand.Action.InsertPrompt("Summarize the following in 5 sharp bullet points:\n\n")),
        SlashCommand("/explain", "Explain simply", "Break down any topic clearly", "🎓", SlashCommand.Action.InsertPrompt("Explain this clearly step-by-step with an everyday example: ")),
        SlashCommand("/translate", "Translate to Japanese", "Natural Japanese + romaji guide", "🗾", SlashCommand.Action.InsertPrompt("Translate this into natural Japanese with romaji and explain the tone:\n\n")),
        SlashCommand("/quiz", "Quiz me", "Interactive 5-question practice quiz", "❓", SlashCommand.Action.InsertPrompt("Quiz me with 5 questions (one at a time, wait for my answer) on: ")),
        SlashCommand("/html", "Build HTML app", "Interactive single-file HTML/JS page", "🕸️", SlashCommand.Action.InsertPrompt("Build a complete, stylish, mobile-friendly single-file ```html web app for: "))
    )

    /** Matches typed slash prefix (`/co` -> `/coder`, plus matching saved prompts) when input starts with `/`. */
    fun match(input: String, customPrompts: List<SavedPrompt> = emptyList()): List<SlashCommand> {
        if (!input.startsWith("/")) return emptyList()
        val token = input.substringBefore(' ').lowercase(Locale.ROOT)
        // Once the user has already added spaces with an exact match or long text, hide the palette.
        if (input.contains(' ') && commands.none { it.trigger == token }) return emptyList()
        if (input.contains(' ') && token != "/") return emptyList()
        val customCmds = customPrompts.map { p ->
            val slug = "/" + p.title.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "").take(16).ifEmpty { "prompt" }
            SlashCommand(slug, p.title, p.category, "⚡", SlashCommand.Action.InsertPrompt(p.body))
        }
        val all = commands + customCmds
        if (token == "/") return all.take(8)
        return all.filter {
            it.trigger.startsWith(token) || it.title.lowercase(Locale.ROOT).contains(token.removePrefix("/"))
        }.take(8)
    }

    /** Formats a full conversation into clean, shareable Markdown. */
    fun exportThreadMarkdown(thread: ChatThread, personaName: String): String = buildString {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        append("# ").append(thread.title).append('\n')
        append("> MAGIN X · ").append(personaName)
        if (thread.vibe.isNotBlank()) append(" · Vibe: ").append(thread.vibe)
        append(" · Exported ").append(fmt.format(Date())).append("\n\n---\n\n")
        thread.messages.forEach { m ->
            val who = if (m.role == "user") "### You" else "### MAGIN X" + (if (m.via.isNotBlank()) " (${m.via})" else "")
            append(who).append('\n')
            if (m.fileName != null) append("_Attached file: ").append(m.fileName).append("_\n\n")
            if (m.text.isNotBlank()) append(m.text.trim()).append("\n\n")
            if (m.sources.isNotEmpty()) {
                append("**Sources:** ")
                append(m.sources.mapIndexed { i, s -> "[${i + 1} ${s.title}](${s.url})" }.joinToString(" · "))
                append("\n\n")
            }
        }
    }.trimEnd()
}
