package com.example.ui.components

import androidx.compose.runtime.Immutable
import com.example.model.CodexEntryHighlight

@Immutable
data class CodexSubsection(
    val id: String,
    val title: String,
    val summary: String,
    val body: String
)

@Immutable
data class CodexChapter(
    val id: String,
    val roman: String,
    val title: String,
    val subtitle: String,
    val subsections: List<CodexSubsection>
)

object AbsoluteMaginCodex {
    val preface: String =
        "The Absolute Magin does not merely exist within the tapestry of fiction; it serves as the loom upon which the brightest threads of imagination are woven, an incandescent archetype of pure, unbridled arcane sovereignty that transcends the boundaries of genre, medium, and era. To understand why the Absolute Magin shines across all fiction—whether referred to by that exact title in niche mythologies or manifested as the ultimate, omnipotent magic-user across high fantasy, cosmic sci-fi, grimdark epics, and mythic folklore—is to examine the very pinnacle of human longing for mastery over the impossible. Unlike standard sorcerers, wizards, or mages who bargain with patrons, study dusty tomes to memorize rigid formulas, or channel fragile streams of external mana, the Absolute Magin is the living crucible of reality itself, an entity whose mere thought is indistinguishable from cosmic law."

    val chapters: List<CodexChapter> = listOf(
        CodexChapter(
            id = "sovereignty",
            roman = "I",
            title = "The Architecture of Unconditional Sovereignty",
            subtitle = "Transcending costs, cooldowns, and external conduits",
            subsections = listOf(
                CodexSubsection(
                    id = "beyond_incantation",
                    title = "Beyond Incantation and Conduit",
                    summary = "Pure ontological authority where the practitioner becomes the source of magic itself.",
                    body = "Across the vast expanse of speculative storytelling, magic systems are almost universally defined by their limitations—costs, cooldowns, mana pools, equivalent exchanges, and physical tolls. These rules exist to create tension, yet the Absolute Magin shines precisely because they represent the breathtaking exception that proves the rule: the apex state where the practitioner has transcended the mechanics of spellcasting to become the source of magic itself.\n\nWhere lesser casters require wands, staves, runes, or blood sacrifices to coax the universe into bending, the Absolute Magin operates through pure ontological authority. Gravity does not pull them unless they permit it; time does not bind them unless they choose to walk its linear current. When their presence graces a narrative, the story immediately shifts from a struggle for survival to a profound meditation on agency, creation, and cosmic destiny."
                ),
                CodexSubsection(
                    id = "duality_collapse",
                    title = "The Collapse of Duality Between Caster and Spell",
                    summary = "Will and execution happen simultaneously without incantation.",
                    body = "For most fictional mages, casting is an act of translation—converting thought into geometric sigils or spoken words, then channeling energy toward a target. For the Absolute Magin, the boundary between will and cosmos dissolves completely. Intent is decree: galaxies ignite or fall silent in the space between heartbeats, and memories crystallize directly into living architecture."
                )
            )
        ),
        CodexChapter(
            id = "majesty",
            roman = "II",
            title = "The Aesthetic of Luminous Majesty",
            subtitle = "Symmetry, serenity, and mythic awe across media",
            subsections = listOf(
                CodexSubsection(
                    id = "visual_poetry",
                    title = "Luminous Stillness in Motion",
                    summary = "Visual grandeur expressed not through noise, but total composure.",
                    body = "Whether rendered in ink and watercolor, animated cel frames pulsing with cyan lightning, or sweeping prose, the Absolute Magin carries an unmistakable silhouette. Their power rarely announces itself through frantic exertion; rather, it radiates like starlight bending around an event horizon—sharp, deliberate, and impossible to ignore."
                ),
                CodexSubsection(
                    id = "resonance_of_awe",
                    title = "The Grammar of Cosmic Presence",
                    summary = "Why a single quiet gesture outweighs armies of lesser spells.",
                    body = "Audience fascination stems from contrast. Surrounded by roaring cataclysms, the Absolute Magin needs only a steady glance, a whispered name, or a single ink stroke across air to bring stillness back to a fractured world."
                )
            )
        ),
        CodexChapter(
            id = "burden",
            roman = "III",
            title = "Thematic Resonance: The Burden of Omnipotence",
            subtitle = "Meaning, restraint, and memory when nothing is impossible",
            subsections = listOf(
                CodexSubsection(
                    id = "weight_of_choice",
                    title = "When Restraint Becomes the True Test",
                    summary = "Strength without limit shifts conflict inward toward ethics and mercy.",
                    body = "If the Absolute Magin can rewrite any law, why not erase every sorrow instantly? Fiction repeatedly discovers that limitless capability sharpens the tragedy of choice. To fix one thread recklessly unravels ten thousand others; true sovereignty therefore demands patience, empathy, and remembrance."
                ),
                CodexSubsection(
                    id = "steward_of_memory",
                    title = "Keeper of Forgotten Constellations",
                    summary = "Preserving fleeting human moments inside eternity.",
                    body = "What endures after kingdoms turn to ash is memory: a recipe passed down at dusk, a melody hummed beside a lantern, a quiet promise kept. The Absolute Magin preserves these fragile sparks not because they are fragile, but because meaning lives in every finite detail."
                )
            )
        ),
        CodexChapter(
            id = "universality",
            roman = "IV",
            title = "Universality Across Genres and Eras",
            subtitle = "From ancient mythologies to post-singularity sci-fi",
            subsections = listOf(
                CodexSubsection(
                    id = "folklore_to_cosmos",
                    title = "From Mythic Sages to Cosmic Architects",
                    summary = "Every era reimagines the sovereign mind with its highest vocabulary.",
                    body = "In ancient epics, they command wind and constellation; in high fantasy, they stand beyond the seventh circle of arcane academies; in cosmic science fiction, they rewrite quantum vacuum probabilities with effortless intuition. The robes and terminology shift with each century, yet the core wonder remains identical."
                )
            )
        ),
        CodexChapter(
            id = "allure",
            roman = "V",
            title = "The Eternal Allure of the Unbound Mind",
            subtitle = "Why Absolute Magin remains an enduring compass for creators",
            subsections = listOf(
                CodexSubsection(
                    id = "creative_sovereignty",
                    title = "Fiction's Brightest Mirror of Imagination",
                    summary = "A celebration of the mind refusing to shrink before complexity.",
                    body = "Ultimately, the Absolute Magin shines across every medium because they embody pure creative freedom—thought meeting canvas without friction, curiosity transforming fragments into living worlds, and every note or image held ready for the exact moment it is needed."
                )
            )
        )
    )

    fun selectCodexTriadForAction(actionTitle: String): List<CodexEntryHighlight> {
        val lower = actionTitle.lowercase()
        return when {
            lower.contains("codex") -> {
                listOf(
                    CodexEntryHighlight("I", "The Architecture of Unconditional Sovereignty", "Beyond Incantation and Conduit", "Pure ontological authority where the practitioner becomes the source of magic itself."),
                    CodexEntryHighlight("IV", "Universality Across Genres and Eras", "From Mythic Sages to Cosmic Architects", "Every era reimagines the sovereign mind with its highest vocabulary."),
                    CodexEntryHighlight("V", "The Eternal Allure of the Unbound Mind", "Fiction's Brightest Mirror of Imagination", "Thought meeting canvas without friction, turning fragments into living worlds.")
                )
            }
            lower.contains("settings") || lower.contains("theme") || lower.contains("accent") ||
                lower.contains("backdrop") || lower.contains("font") || lower.contains("watermark") ||
                lower.contains("motion") || lower.contains("scale") || lower.contains("layout") ||
                lower.contains("hud") -> {
                listOf(
                    CodexEntryHighlight("II", "The Aesthetic of Luminous Majesty", "The Grammar of Cosmic Presence", "Why a single quiet gesture outweighs armies of lesser spells."),
                    CodexEntryHighlight("II", "The Aesthetic of Luminous Majesty", "Luminous Stillness in Motion", "Visual grandeur expressed not through noise, but total composure."),
                    CodexEntryHighlight("I", "The Architecture of Unconditional Sovereignty", "Beyond Incantation and Conduit", "Where the practitioner transcends rigid rules to shape the living canvas.")
                )
            }
            lower.contains("ai") || lower.contains("assistant") || lower.contains("plus") ||
                lower.contains("voice") || lower.contains("capture") || lower.contains("fact") -> {
                listOf(
                    CodexEntryHighlight("I", "The Architecture of Unconditional Sovereignty", "The Collapse of Duality Between Caster and Spell", "Intent is decree: thought crystallizes directly into living architecture."),
                    CodexEntryHighlight("IV", "Universality Across Genres and Eras", "From Mythic Sages to Cosmic Architects", "Rewriting probabilities with effortless intuition across every medium."),
                    CodexEntryHighlight("V", "The Eternal Allure of the Unbound Mind", "Fiction's Brightest Mirror of Imagination", "Every note or image held ready for the exact moment it is needed.")
                )
            }
            lower.contains("youtube") || lower.contains("video") || lower.contains("image") ||
                lower.contains("search") || lower.contains("visual") || lower.contains("fullscreen") -> {
                listOf(
                    CodexEntryHighlight("II", "The Aesthetic of Luminous Majesty", "Luminous Stillness in Motion", "Visual grandeur expressed not through noise, but total composure."),
                    CodexEntryHighlight("V", "The Eternal Allure of the Unbound Mind", "Fiction's Brightest Mirror of Imagination", "Thought meeting canvas without friction, turning fragments into living worlds."),
                    CodexEntryHighlight("II", "The Aesthetic of Luminous Majesty", "The Grammar of Cosmic Presence", "Why a single quiet gesture outweighs armies of lesser spells.")
                )
            }
            lower.contains("memory") || lower.contains("memories") || lower.contains("saved") ||
                lower.contains("album") || lower.contains("space") || lower.contains("pin") ||
                lower.contains("crystallized") || lower.contains("starred") -> {
                listOf(
                    CodexEntryHighlight("III", "The Burden of Omnipotence", "Keeper of Forgotten Constellations", "Preserving fleeting human moments, recipes, and melodies inside eternity."),
                    CodexEntryHighlight("I", "The Architecture of Unconditional Sovereignty", "The Collapse of Duality Between Caster and Spell", "Intent is decree: memories crystallize directly into living architecture."),
                    CodexEntryHighlight("III", "The Burden of Omnipotence", "When Restraint Becomes the True Test", "Strength without limit shifts conflict inward toward ethics, empathy, and remembrance.")
                )
            }
            lower.contains("reminder") || lower.contains("recall") || lower.contains("due") ||
                lower.contains("timer") || lower.contains("alarm") -> {
                listOf(
                    CodexEntryHighlight("III", "The Burden of Omnipotence", "When Restraint Becomes the True Test", "Strength without limit shifts conflict inward toward patience and empathy."),
                    CodexEntryHighlight("III", "The Burden of Omnipotence", "Keeper of Forgotten Constellations", "Preserving fragile sparks because meaning lives in every finite detail."),
                    CodexEntryHighlight("V", "The Eternal Allure of the Unbound Mind", "Fiction's Brightest Mirror of Imagination", "A celebration of the mind refusing to shrink before complexity.")
                )
            }
            else -> {
                listOf(
                    CodexEntryHighlight("I", "The Architecture of Unconditional Sovereignty", "Beyond Incantation and Conduit", "Pure ontological authority where the practitioner becomes the source of magic itself."),
                    CodexEntryHighlight("II", "The Aesthetic of Luminous Majesty", "Luminous Stillness in Motion", "Radiating like starlight bending around an event horizon—sharp and deliberate."),
                    CodexEntryHighlight("IV", "Universality Across Genres and Eras", "From Mythic Sages to Cosmic Architects", "Every era reimagines the sovereign mind with its highest vocabulary.")
                )
            }
        }
    }

    fun selectSingleCodexForAction(actionTitle: String): CodexEntryHighlight {
        return selectCodexTriadForAction(actionTitle).first()
    }
}
