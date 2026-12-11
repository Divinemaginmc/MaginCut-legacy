package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// CapCut Clean Light Palette (Default Studio Theme)
val CapCutBackground = Color(0xFFF7F9FC)
val CapCutSurface = Color(0xFFFFFFFF)
val CapCutSurfaceLow = Color(0xFFF1F5F9)
val CapCutSurfaceVariant = Color(0xFFE8EEF5)
val CapCutSkyWashTop = Color(0xFFCFE6FF)
val CapCutSkyWashMid = Color(0xFFEAF3FF)
val CapCutHeroCardSky = Color(0xFFE1F2FE)
val CapCutPrimaryBlue = Color(0xFF007AFF)
val CapCutPrimaryBlueContainer = Color(0xFFDCEEFF)
val CapCutCyanAccent = Color(0xFF00CAE0)
val CapCutInk = Color(0xFF0F172A)
val CapCutMutedInk = Color(0xFF64748B)
val CapCutOutline = Color(0xFFCBD5E1)
val CapCutOutlineVariant = Color(0xFFE2E8F0)

// NEXUS (Dezmo-style pink cyber-anime) — hot magenta + white on deep wine.
// The legacy "Neon"/"Obsidian"/"Ichigo" names are kept so every screen picks up the Nexus look.
val NexusHotPink = Color(0xFFFF2E9A)
val NexusPinkSoft = Color(0xFFFF7AC1)
val NexusRose = Color(0xFFFFC4E3)
val NexusPlum = Color(0xFFB026FF)
val NexusWine = Color(0xFF5A0F33)
val NexusDeep = Color(0xFF14040D)
val NexusPanel = Color(0xFF24081A)
val NexusPanelHigh = Color(0xFF330C25)

val NeonMagenta = NexusHotPink
val NeonMagentaContainer = Color(0xFF4A0D2E)
val NeonViolet = Color(0xFFC04BFF)
val NeonVioletContainer = Color(0xFF2F0B3D)
val NeonIndigoCanvas = NexusDeep
val NeonGlassSurface = NexusPanel
val NeonGlassElevated = Color(0xFF2C0A20)
val NeonOutline = Color(0xFF7A2556)
val NeonOutlineSoft = Color(0xFF4A1434)

val ObsidianCanvas = NeonIndigoCanvas
val ObsidianCardSurface = NeonGlassSurface
val ObsidianHairlineBorder = Color(0xFF5E1C43)
val ObsidianPrimaryText = Color(0xFFFFF2F8)
val ObsidianMutedText = Color(0xFFE6B3CF)
val ObsidianYouTubeRed = Color(0xFFFF3B5C)
val ObsidianMemoryAmber = Color(0xFFFFB347)

val IchigoObsidian = Color(0xFF0F030A)
val IchigoSurface = NeonGlassSurface
val IchigoSurfaceElevated = NeonGlassElevated
/** Former cyan accent — now the bright Nexus pink so every highlight matches the reference. */
val IchigoCyan = Color(0xFFFF4FB0)
val IchigoCyanContainer = Color(0xFF3F0A28)
val IchigoCrimson = Color(0xFFFF3B5C)
val IchigoCrimsonContainer = Color(0xFF42091A)
val IchigoGold = Color(0xFFFFB347)
val IchigoGoldContainer = Color(0xFF3A2208)
val IchigoViolet = Color(0xFFC04BFF)
val IchigoVioletContainer = Color(0xFF2F0B3D)

// Google 4-color brand tones for the small "G" Search emblem
val GoogleBlue = Color(0xFF4285F4)
val GoogleRed = Color(0xFFEA4335)
val GoogleYellow = Color(0xFFFBBC05)
val GoogleGreen = Color(0xFF34A853)

// Legacy / Semantic Light Tokens
val ForestPrimary = CapCutPrimaryBlue
val ForestOnPrimary = Color(0xFFFFFFFF)
val SageContainer = CapCutPrimaryBlueContainer
val SageOnContainer = Color(0xFF001F3F)

val TerracottaSecondary = Color(0xFFCC0000)
val TerracottaOnSecondary = Color(0xFFFFFFFF)
val TerracottaContainer = Color(0xFFFFE5E8)
val TerracottaOnContainer = Color(0xFF410008)

val SlateTertiary = Color(0xFF0F7B48)
val SlateOnTertiary = Color(0xFFFFFFFF)
val SlateContainer = Color(0xFFD7F3E3)
val SlateOnContainer = Color(0xFF002111)

val LinenBackground = CapCutBackground
val CharcoalInk = CapCutInk
val WarmPaperSurface = CapCutSurface
val ElevatedIvorySurface = CapCutSurface
val WarmStoneSurfaceVariant = CapCutSurfaceVariant
val MutedMossOnSurfaceVariant = CapCutMutedInk
val HairlineOutline = CapCutOutline
val SubtleOutlineVariant = CapCutOutlineVariant

val OverdueError = Color(0xFFDC2626)
val OverdueErrorContainer = Color(0xFFFEE2E2)
val OnOverdueErrorContainer = Color(0xFF7F1D1D)

// YouTube-Inspired Ambient Void & Elevated Surfaces
val YtVoidBackground = Color(0xFF0F0F0F)
val YtAmoledBackground = Color(0xFF000000)
val YtSurface = Color(0xFF181818)
val YtSurfaceElevated = Color(0xFF212121)
val YtChipSurface = Color(0xFF272727)
val YtSurfaceBorder = Color(0xFF303030)

val YtRed = Color(0xFFFF0033)
val YtRedContainer = Color(0xFF3D000D)
val YtBlue = Color(0xFF3EA6FF)
val YtBlueContainer = Color(0xFF0D2B45)
val YtEmerald = Color(0xFF2BA640)
val YtEmeraldContainer = Color(0xFF103618)
val YtAmber = Color(0xFFFFCC00)
val YtAmberContainer = Color(0xFF3D3000)

val YtTextPrimary = Color(0xFFF1F1F1)
val YtTextSecondary = Color(0xFFAAAAAA)

// Backward-compatible semantic aliases
val ObsidianVoidBackground = YtVoidBackground
val ObsidianSurface = YtSurface
val ObsidianGlassCard = YtSurface
val ObsidianGlassElevated = YtSurfaceElevated
val ObsidianGlassHigh = YtChipSurface
val ObsidianGlassVariant = Color(0xFF141414)

val CyanGlowPrimary = YtBlue
val CyanOnPrimary = Color(0xFF061B2E)
val CyanContainerDark = YtBlueContainer
val CyanOnContainerDark = Color(0xFFD6ECFF)

val EmberSecondary = YtAmber
val EmberOnSecondary = Color(0xFF2B2200)
val EmberContainerDark = YtAmberContainer
val EmberOnContainerDark = Color(0xFFFFF2B3)

val IndigoAiTertiary = YtEmerald
val IndigoOnTertiary = Color(0xFFFFFFFF)
val IndigoContainerDark = YtEmeraldContainer
val IndigoOnContainerDark = Color(0xFFC5F7CD)

val CrispSnowInk = YtTextPrimary
val SlateMutedInk = YtTextSecondary
val GlassBorderSubtle = YtSurfaceBorder
val GlassBorderSoft = Color(0xFF262626)

val ErrorCrimsonDark = Color(0xFFFF4E45)
val ErrorOnDark = Color(0xFFFFFFFF)
val ErrorContainerDark = Color(0xFF4A1311)
val OnErrorContainerDark = Color(0xFFFFD8D6)

// Memory Category Accents
val PhotosBadgeDark = Color(0xFFF59E0B)
val PhotosContainerDark = Color(0xFF38270D)
val WritingsBadgeDark = Color(0xFF3EA6FF)
val WritingsContainerDark = Color(0xFF0E2942)
val IdeasBadgeDark = Color(0xFFEAB308)
val IdeasContainerDark = Color(0xFF362D0C)
val RemindersBadgeDark = Color(0xFFFF4E45)
val RemindersContainerDark = Color(0xFF401210)
val PersonalBadgeDark = Color(0xFF2BA640)
val PersonalContainerDark = Color(0xFF103316)

val YouTubeRed = YtRed
val YouTubeRedContainer = YtRedContainer
