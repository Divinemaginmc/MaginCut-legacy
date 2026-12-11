package com.absolute.magincut.timeline

import com.absolute.magincut.data.ClipEntity
import kotlin.math.roundToLong

/** Half-open source interval [inUs, outUs); all authoritative times are microseconds. */
data class SourceRange(val inUs: Long, val outUs: Long) {
    init {
        require(inUs >= 0 && outUs > inUs) { "Invalid SourceRange [$inUs, $outUs)" }
    }

    val durationUs: Long get() = outUs - inUs

    fun trimStart(newInUs: Long): SourceRange {
        require(newInUs >= 0 && newInUs < outUs) { "Invalid trimStart $newInUs for outUs=$outUs" }
        return copy(inUs = newInUs)
    }

    fun trimEnd(newOutUs: Long): SourceRange {
        require(newOutUs > inUs) { "Invalid trimEnd $newOutUs for inUs=$inUs" }
        return copy(outUs = newOutUs)
    }

    fun splitAt(offsetUs: Long): Pair<SourceRange, SourceRange> {
        require(offsetUs > 0 && offsetUs < durationUs) { "Split offset $offsetUs out of range (0, $durationUs)" }
        val cut = inUs + offsetUs
        return SourceRange(inUs, cut) to SourceRange(cut, outUs)
    }
}

/** Speed-adjusted playback duration of a clip in microseconds. */
fun ClipEntity.effectiveDurationUs(): Long {
    val raw = (outUs - inUs).coerceAtLeast(1_000L)
    val safeSpeed = speed.coerceIn(0.25f, 4.0f)
    return (raw / safeSpeed.toDouble()).roundToLong().coerceAtLeast(1_000L)
}

data class ClipTimelineSpan(
    val clip: ClipEntity,
    val startUs: Long,
    val endUs: Long
) {
    val durationUs: Long get() = endUs - startUs
}

/** Sequential project timeline positions with overflow checks. */
fun startTimes(durationsUs: List<Long>): List<Long> {
    var cursor = 0L
    return durationsUs.map { duration ->
        require(duration > 0) { "Duration must be positive: $duration" }
        val start = cursor
        cursor = Math.addExact(cursor, duration)
        start
    }
}

fun buildTimelineSpans(clips: List<ClipEntity>): List<ClipTimelineSpan> {
    if (clips.isEmpty()) return emptyList()
    val durations = clips.map { it.effectiveDurationUs() }
    val starts = startTimes(durations)
    return clips.indices.map { i ->
        ClipTimelineSpan(clips[i], starts[i], starts[i] + durations[i])
    }
}

fun totalTimelineDurationUs(clips: List<ClipEntity>): Long =
    clips.fold(0L) { acc, clip -> Math.addExact(acc, clip.effectiveDurationUs()) }

/** Maps a global project playhead position (in microseconds) to the clip & source offset under it. */
data class PlayheadHit(
    val clip: ClipEntity,
    val span: ClipTimelineSpan,
    val timelineOffsetInClipUs: Long,
    val sourceOffsetUs: Long
)

fun hitAtTimelineUs(spans: List<ClipTimelineSpan>, playheadUs: Long): PlayheadHit? {
    if (spans.isEmpty()) return null
    val clamped = playheadUs.coerceIn(0L, (spans.last().endUs - 1L).coerceAtLeast(0L))
    val span = spans.firstOrNull { clamped >= it.startUs && clamped < it.endUs } ?: spans.last()
    val localUs = (clamped - span.startUs).coerceIn(0L, span.durationUs)
    val sourceDelta = (localUs * span.clip.speed.coerceIn(0.25f, 4.0f).toDouble()).roundToLong()
    val maxDelta = (span.clip.outUs - span.clip.inUs).coerceAtLeast(0L)
    return PlayheadHit(
        clip = span.clip,
        span = span,
        timelineOffsetInClipUs = localUs,
        sourceOffsetUs = sourceDelta.coerceIn(0L, maxDelta)
    )
}

enum class AspectRatioPreset(
    val id: String,
    val label: String,
    val widthRatio: Int,
    val heightRatio: Int
) {
    ORIGINAL("ORIGINAL", "Fit", 0, 0),
    RATIO_9_16("RATIO_9_16", "9:16", 9, 16),
    RATIO_16_9("RATIO_16_9", "16:9", 16, 9),
    RATIO_1_1("RATIO_1_1", "1:1", 1, 1),
    RATIO_4_5("RATIO_4_5", "4:5", 4, 5),
    RATIO_3_4("RATIO_3_4", "3:4", 3, 4);

    val aspectFloat: Float?
        get() = if (widthRatio > 0 && heightRatio > 0) widthRatio.toFloat() / heightRatio.toFloat() else null

    fun targetSize(shortEdgePx: Int): Pair<Int, Int>? {
        val wRatio = widthRatio
        val hRatio = heightRatio
        if (wRatio <= 0 || hRatio <= 0) return null
        return if (wRatio <= hRatio) {
            val w = evenPx(shortEdgePx)
            val h = evenPx((shortEdgePx.toFloat() * hRatio / wRatio).roundToLong().toInt())
            w to h
        } else {
            val h = evenPx(shortEdgePx)
            val w = evenPx((shortEdgePx.toFloat() * wRatio / hRatio).roundToLong().toInt())
            w to h
        }
    }

    private fun evenPx(v: Int): Int = ((v.coerceAtLeast(2) + 1) / 2) * 2

    companion object {
        fun fromId(id: String?): AspectRatioPreset =
            entries.firstOrNull { it.id == id } ?: RATIO_9_16
    }
}

enum class FilterPreset(
    val id: String,
    val label: String,
    val red: Float = 1f,
    val green: Float = 1f,
    val blue: Float = 1f,
    val contrast: Float = 0f,
    val brightness: Float = 0f,
    val saturationDelta: Float = 0f,
    val grayscale: Boolean = false,
    val swatchHex: Long
) {
    NONE("NONE", "Original", swatchHex = 0xFF3A3F47),
    VIVID("VIVID", "Vivid", contrast = 0.16f, brightness = 0.04f, saturationDelta = 0.35f, swatchHex = 0xFF00CAE0),
    CINEMA("CINEMA", "Cinema", red = 0.96f, green = 1.0f, blue = 1.08f, contrast = 0.22f, brightness = -0.04f, saturationDelta = -0.10f, swatchHex = 0xFF3B82F6),
    BW("BW", "Noir", contrast = 0.28f, brightness = -0.03f, grayscale = true, swatchHex = 0xFF6B7280),
    WARM("WARM", "Golden", red = 1.12f, green = 1.03f, blue = 0.86f, contrast = 0.08f, saturationDelta = 0.14f, swatchHex = 0xFFF59E0B),
    COOL("COOL", "Arctic", red = 0.88f, green = 1.0f, blue = 1.16f, contrast = 0.06f, saturationDelta = 0.08f, swatchHex = 0xFF38BDF8),
    VINTAGE("VINTAGE", "Retro", red = 1.08f, green = 0.98f, blue = 0.82f, contrast = -0.08f, brightness = 0.05f, saturationDelta = -0.25f, swatchHex = 0xFFD97706),
    TEAL_ORANGE("TEAL_ORANGE", "Teal+", red = 1.10f, green = 0.96f, blue = 1.06f, contrast = 0.20f, saturationDelta = 0.24f, swatchHex = 0xFF14B8A6),
    MOODY("MOODY", "Moody", red = 0.94f, green = 0.95f, blue = 1.04f, contrast = 0.24f, brightness = -0.10f, saturationDelta = -0.18f, swatchHex = 0xFF6366F1);

    companion object {
        fun fromId(id: String?): FilterPreset =
            entries.firstOrNull { it.id == id } ?: NONE
    }
}

enum class TransitionPreset(val id: String, val label: String) {
    NONE("NONE", "None"),
    CROSSFADE("CROSSFADE", "Fade Mix"),
    DIP_BLACK("DIP_BLACK", "Dip Black"),
    FLASH_WHITE("FLASH_WHITE", "Flash"),
    ZOOM_IN("ZOOM_IN", "Zoom Cut");

    companion object {
        fun fromId(id: String?): TransitionPreset =
            entries.firstOrNull { it.id == id } ?: NONE
    }
}

enum class StickerPreset(
    val id: String,
    val label: String,
    val badgeText: String,
    val accentHex: Long,
    val bgHex: Long
) {
    REC_4K("REC_4K", "REC 4K", "● REC 4K", 0xFFEF4444, 0xCC111318),
    NEW_DROP("NEW_DROP", "NEW", "NEW DROP", 0xFF061317, 0xFF00CAE0),
    VLOG_LIVE("VLOG_LIVE", "DAILY VLOG", "DAILY VLOG", 0xFFFFFFFF, 0xCC2563EB),
    SUBSCRIBE("SUBSCRIBE", "SUBSCRIBE", "▶ SUBSCRIBE", 0xFFFFFFFF, 0xFFDC2626),
    TOP_PICK("TOP_PICK", "TOP PICK", "★ TOP PICK", 0xFF111318, 0xFFFACC15),
    BEHIND_SCENES("BEHIND_SCENES", "BTS", "BEHIND THE SCENES", 0xFFF4F4F5, 0xCC1F2937),
    FLASH_TAG("FLASH_TAG", "POV", "POV //", 0xFFCCFF73, 0xCC0F172A),
    CHAPTER_ONE("CHAPTER_ONE", "PART 01", "PART 01", 0xFFFFFFFF, 0xCC7C3AED);

    companion object {
        fun fromId(id: String?): StickerPreset? = entries.firstOrNull { it.id == id }
    }
}

data class StudioTemplate(
    val id: String,
    val title: String,
    val category: String,
    val subtitle: String,
    val clipHint: String,
    val aspectRatio: AspectRatioPreset,
    val filter: FilterPreset,
    val transition: TransitionPreset,
    val defaultSpeed: Float,
    val introTitle: String,
    val introPreset: String,
    val accentHex: Long
)

object StudioTemplates {
    val all: List<StudioTemplate> = listOf(
        StudioTemplate(
            id = "vlog_9_16",
            title = "Daily Vlog Beat",
            category = "Vlog",
            subtitle = "Crisp 9:16 vertical reel with Vivid grade & Rise intro title",
            clipHint = "Best with 2–5 short clips",
            aspectRatio = AspectRatioPreset.RATIO_9_16,
            filter = FilterPreset.VIVID,
            transition = TransitionPreset.DIP_BLACK,
            defaultSpeed = 1.0f,
            introTitle = "DAILY LOG",
            introPreset = "RISE",
            accentHex = 0xFF00CAE0
        ),
        StudioTemplate(
            id = "cinema_16_9",
            title = "Cinema Scope",
            category = "Cinematic",
            subtitle = "16:9 widescreen, moody cinema color, smooth Fade Mix cuts",
            clipHint = "Ideal for travel & landscapes",
            aspectRatio = AspectRatioPreset.RATIO_16_9,
            filter = FilterPreset.CINEMA,
            transition = TransitionPreset.CROSSFADE,
            defaultSpeed = 0.9f,
            introTitle = "CHAPTER I",
            introPreset = "FADE",
            accentHex = 0xFF3B82F6
        ),
        StudioTemplate(
            id = "speed_punch",
            title = "Turbo Montage",
            category = "Sports",
            subtitle = "High-energy 1.35x tempo with Flash transitions & Pop title",
            clipHint = "Action, gaming, highlights",
            aspectRatio = AspectRatioPreset.RATIO_9_16,
            filter = FilterPreset.TEAL_ORANGE,
            transition = TransitionPreset.FLASH_WHITE,
            defaultSpeed = 1.35f,
            introTitle = "HIGHLIGHTS",
            introPreset = "POP",
            accentHex = 0xFFEF4444
        ),
        StudioTemplate(
            id = "square_retro",
            title = "Retro Feed 1:1",
            category = "Minimal",
            subtitle = "Square Instagram cut with Vintage warm fade & Typewriter caption",
            clipHint = "Photos or throwback clips",
            aspectRatio = AspectRatioPreset.RATIO_1_1,
            filter = FilterPreset.VINTAGE,
            transition = TransitionPreset.DIP_BLACK,
            defaultSpeed = 1.0f,
            introTitle = "MEMORIES",
            introPreset = "TYPEWRITER",
            accentHex = 0xFFF59E0B
        ),
        StudioTemplate(
            id = "noir_drama",
            title = "Noir Monochrome",
            category = "Cinematic",
            subtitle = "High-contrast B&W look with dramatic Zoom Cut transitions",
            clipHint = "Street & portrait shots",
            aspectRatio = AspectRatioPreset.RATIO_4_5,
            filter = FilterPreset.BW,
            transition = TransitionPreset.ZOOM_IN,
            defaultSpeed = 1.0f,
            introTitle = "SILHOUETTE",
            introPreset = "FADE",
            accentHex = 0xFF9CA3AF
        ),
        StudioTemplate(
            id = "golden_hour",
            title = "Golden Hour",
            category = "Reels 9:16",
            subtitle = "Sunlit warm grade with gentle Slide captions for lifestyle cuts",
            clipHint = "Sunset, food, friends",
            aspectRatio = AspectRatioPreset.RATIO_9_16,
            filter = FilterPreset.WARM,
            transition = TransitionPreset.CROSSFADE,
            defaultSpeed = 1.0f,
            introTitle = "GOLDEN HOUR",
            introPreset = "SLIDE_LEFT",
            accentHex = 0xFFFBBF24
        )
    )
}
