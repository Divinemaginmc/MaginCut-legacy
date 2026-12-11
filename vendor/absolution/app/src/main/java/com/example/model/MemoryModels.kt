package com.example.model

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.net.URLEncoder

enum class MemoryCategory(val displayName: String) {
    PHOTOS("Photos"),
    WRITINGS("Writings"),
    REMINDERS("Recalls"),
    IDEAS("Ideas"),
    YOUTUBE("Starred YT"),
    PERSONAL("Personal");

    companion object {
        fun fromRaw(raw: String?): MemoryCategory {
            val upper = raw?.trim()?.uppercase() ?: return PERSONAL
            return when (upper) {
                "PHOTOS_AND_WRITINGS" -> PHOTOS
                "WORK" -> WRITINGS
                "URGENT" -> REMINDERS
                else -> entries.firstOrNull { it.name == upper } ?: PERSONAL
            }
        }
    }
}

enum class MemoryStatus(val displayName: String) {
    ACTIVE("Saved"),
    COMPLETED("Archived"),
    SNOOZED("Snoozed Recall");

    companion object {
        fun fromRaw(raw: String?): MemoryStatus {
            return entries.firstOrNull { it.name == raw?.trim()?.uppercase() } ?: ACTIVE
        }
    }
}

enum class SpaceAccent(val displayName: String) {
    FOREST("Sky"),
    TERRACOTTA("Coral"),
    SLATE("Slate"),
    OCHRE("Amber");

    companion object {
        fun fromRaw(raw: String?): SpaceAccent {
            return entries.firstOrNull { it.name == raw } ?: FOREST
        }
    }
}

enum class SpaceCategory(val displayName: String) {
    CREATIVE("Creative & Studio"),
    PROJECTS("Memory Albums"),
    PERSONAL("Personal Archive"),
    COMMUNITY("Community & Shared");

    companion object {
        fun fromRaw(raw: String?): SpaceCategory {
            return entries.firstOrNull { it.name == raw } ?: PERSONAL
        }
    }
}

enum class ReminderFilter(val displayName: String) {
    ALL("All"),
    UPCOMING("Upcoming"),
    OVERDUE("Needs Recall"),
    HAS_REMINDER("With Recall")
}

enum class AlarmSoundPreference(val displayName: String, val description: String) {
    SILENT("No Sound (Silent)", "Gentle vibration only without audible chime"),
    ZEN_BELL("Zen Bell", "Harmonic calm resonance"),
    GENTLE_MELODY("Gentle Melody", "Warm acoustic marimba chime"),
    DIGITAL_PULSE("Digital Pulse", "Modern crisp synth pulse"),
    COSMIC_CHIME("Cosmic Chime", "Ambient electronic shimmer"),
    MARIMBA_PHONE("Phone Marimba", "Bright flagship smartphone cascade"),
    CYBER_RING("Cyber Phone Ring", "Neon synth double-pulse ringtone"),
    GLASS_RIPPLE("Glass Ripple", "Delicate crystalline phone arpeggio"),
    ANIME_BELL("Shrine Spirit Bell", "Radiant anime bell harmonics"),
    SYSTEM_DEFAULT("System Ringtone", "Device default alarm/notification");

    companion object {
        fun fromRaw(raw: String?): AlarmSoundPreference {
            return entries.firstOrNull { it.name == raw } ?: ZEN_BELL
        }
    }
}

enum class MusicTrack(
    val displayName: String,
    val mood: String,
    val bpm: Int,
    val description: String
) {
    OFF("Off (Silent)", "Silent", 0, "Keep background music muted"),
    NEON_RAIN_LOFI("Neon Rain Lo-Fi", "Chill", 82, "Warm electric keys & rainy anime night chords"),
    SOUL_SOCIETY_MIDNIGHT("Soul Society Midnight", "Atmospheric", 90, "Pentatonic spirit pluck & deep sub resonance"),
    CYBERPUNK_RECALL("Cyberpunk Recall", "Synthwave", 108, "Rolling neon bass & retro glass arpeggios"),
    ASTRAL_SANCTUARY("Astral Sanctuary", "Ambient", 72, "Floating celestial pads for peaceful journaling"),
    GETSUGA_OVERDRIVE("Getsuga Overdrive", "Energetic", 128, "Driving anime power lead & crisp battle drums"),
    SAKURA_DAWN_WALTZ("Sakura Dawn Waltz", "Acoustic", 96, "3/4 koto-harp breeze & soft chime bells"),
    OBSIDIAN_FOCUS_FLOW("Obsidian Focus Flow", "Focus", 92, "Minimalist Rhodes pulses for deep recall"),
    STARLIGHT_CASSETTE("Starlight Cassette", "Dreamy", 84, "Nostalgic detuned synth chords & warm bass"),
    PHONE_HORIZON_THEME("Phone Horizon Theme", "Flagship", 104, "Signature bright modern phone marimba groove"),
    CRIMSON_DUSK("Crimson Dusk", "Cinema", 100, "Dramatic twilight strings & mellow bell arp");

    companion object {
        fun fromRaw(raw: String?): MusicTrack {
            return entries.firstOrNull { it.name == raw } ?: OFF
        }
    }
}

enum class AppStartJingle(val displayName: String, val description: String) {
    OFF("Silent Boot", "Open silently with no start chime"),
    MAGIN_OVERTURE("Magin Overture", "Signature heroic anime shimmer chord"),
    PHONE_HORIZON("Phone Horizon Chime", "Crisp flagship smartphone startup chime"),
    ANIME_CHIME("Sakura Spirit Bell", "Bright crystalline anime crest chime"),
    CYBER_BOOT("Cyber Recall Boot", "Neon cyber pulse rising sweep"),
    CRYSTAL_BLOOM("Crystal Bloom", "Soft pearlescent welcome arpeggio");

    companion object {
        fun fromRaw(raw: String?): AppStartJingle {
            return entries.firstOrNull { it.name == raw } ?: MAGIN_OVERTURE
        }
    }
}

enum class AppThemeMode(val displayName: String) {
    /** Absolution v-2:0 Deluxe Edition: palette-driven (Hot Magenta / Neon Night / Electric Blue), the default. */
    DELUXE("Deluxe Edition"),
    CLEAN_LIGHT("Clean Light"),
    ICHIGO_NEON("Nexus Pink"),
    YOUTUBE_DARK("YouTube Dark"),
    AMOLED_BLACK("AMOLED Black"),
    SYSTEM("Follow System");

    companion object {
        fun fromRaw(raw: String?): AppThemeMode {
            return entries.firstOrNull { it.name == raw } ?: DELUXE
        }
    }
}

enum class BackdropMode(val displayName: String) {
    /** The Deluxe Edition's own glowing wallpaper (palette-driven). Default; pairs with the Deluxe theme. */
    DELUXE_GLOW("Deluxe Glow"),
    /** Airy white/sky wallpaper: the "white Absolution" look. Picking it switches dark themes to Clean Light. */
    CAPCUT_SKY("CapCut Sky"),
    CLEAN_SURFACE("Clean Studio"),
    ICHIGO_ARTWORK("Nexus Wallpaper"),
    CUSTOM_PHOTO("Custom Photo");

    companion object {
        fun fromRaw(raw: String?): BackdropMode {
            return entries.firstOrNull { it.name == raw } ?: DELUXE_GLOW
        }
    }
}

enum class AccentPalette(val displayName: String) {
    NEXUS_PINK("Nexus Pink"),
    SKY_BLUE("CapCut Sky"),
    NEON_CYAN("Neon Cyan"),
    YOUTUBE_RED("YouTube Red"),
    AMBER_GOLD("Hollow Gold"),
    VIOLET_PULSE("Spirit Violet");

    companion object {
        fun fromRaw(raw: String?): AccentPalette {
            return entries.firstOrNull { it.name == raw } ?: NEXUS_PINK
        }
    }
}

enum class ElementMood(
    val displayName: String,
    val tagKey: String,
    val accentHex: Long
) {
    FIRE("Fire", "element:fire", 0xFFEF4444),
    WATER("Water", "element:water", 0xFF00E5FF),
    SHADOW("Shadow", "element:shadow", 0xFFA855F7),
    LIGHTNING("Lightning", "element:lightning", 0xFFF59E0B);

    companion object {
        fun fromTag(tag: String): ElementMood? {
            val clean = tag.trim().lowercase()
            return entries.firstOrNull { clean == it.tagKey || clean == it.name.lowercase() }
        }
    }
}

enum class FontScalePreset(val displayName: String, val scaleFactor: Float) {
    COMPACT("Compact", 0.92f),
    STANDARD("Standard", 1.0f),
    LARGE("Large", 1.12f);

    companion object {
        fun fromRaw(raw: String?): FontScalePreset {
            return entries.firstOrNull { it.name == raw } ?: STANDARD
        }
    }
}

enum class FontStylePreset(val displayName: String, val badge: String) {
    MODERN("Jakarta Sans", "Aa"),
    EDITORIAL("Playfair Serif", "Aa"),
    HANDWRITTEN("Caveat Ink", "Aa"),
    MONO("JetBrains Mono", "Aa");

    fun next(): FontStylePreset {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        fun fromRaw(raw: String?): FontStylePreset {
            return entries.firstOrNull { it.name == raw } ?: MODERN
        }
    }
}

enum class GoogleSearchMode {
    IMAGE_SEARCH,
    WEB_SEARCH
}

@Immutable
data class CodexEntryHighlight(
    val chapterRoman: String,
    val chapterTitle: String,
    val subsectionTitle: String,
    val summary: String
)

enum class HudTone {
    DEFAULT,
    YOUTUBE_RED,
    MEMORIES_PURPLE,
    PLUS_WHITE
}

@Immutable
data class ActionPulseEvent(
    val id: Long,
    val titleAbove: String,
    val messageBelow: String,
    val isMajorTransition: Boolean = true,
    val codexEntries: List<CodexEntryHighlight> = emptyList(),
    val tone: HudTone = HudTone.DEFAULT,
    val holdUntilReady: Boolean = false
)

enum class MemoriesLayoutMode(val displayName: String) {
    GRID("Photo Grid"),
    FEED("Feed");

    companion object {
        fun fromRaw(raw: String?): MemoriesLayoutMode {
            return entries.firstOrNull { it.name == raw } ?: GRID
        }
    }
}

enum class SearchEngineOption(val displayName: String) {
    GOOGLE("Google & Google Images"),
    DUCKDUCKGO("DuckDuckGo"),
    WIKIPEDIA("Wikipedia Fact Check");

    companion object {
        fun fromRaw(raw: String?): SearchEngineOption {
            return entries.firstOrNull { it.name == raw } ?: GOOGLE
        }
    }
}

enum class YouTubePlaybackMode(val displayName: String) {
    IN_APP("In-App Browser"),
    EXTERNAL_APP("YouTube App");

    companion object {
        fun fromRaw(raw: String?): YouTubePlaybackMode {
            return entries.firstOrNull { it.name == raw } ?: IN_APP
        }
    }
}

enum class YouTubeStarBehavior(val displayName: String, val description: String) {
    SAVE_MEMORY_AND_FAVORITES(
        "Memories + Favorites",
        "Save to Memories vault and your Starred YouTube Favorites"
    ),
    SAVE_IMMEDIATELY(
        "Save Immediately",
        "One-tap instant save straight into Memories"
    ),
    ASK_NOTE_FIRST(
        "Ask Note First",
        "Prompt for a short memory note before saving"
    );

    companion object {
        fun fromRaw(raw: String?): YouTubeStarBehavior {
            return entries.firstOrNull { it.name == raw } ?: SAVE_MEMORY_AND_FAVORITES
        }
    }
}

@Immutable
data class TrendingSuggestion(
    val id: String,
    val badge: String,
    val title: String,
    val body: String,
    val suggestedTag: String,
    val suggestedCategory: MemoryCategory,
    val imageQuery: String
)

@Immutable
data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.DELUXE,
    val accentPalette: AccentPalette = AccentPalette.NEXUS_PINK,
    val backdropMode: BackdropMode = BackdropMode.DELUXE_GLOW,
    val customBackdropUri: String? = null,
    val backdropBlurDp: Float = 0f,
    val backdropDimAlpha: Float = 0.28f,
    val cardOpacity: Float = 0.94f,
    val watermarkEnabled: Boolean = true,
    val watermarkText: String = "ABSOLUTION",
    val watermarkOpacity: Float = 0.08f,
    val fontScalePreset: FontScalePreset = FontScalePreset.STANDARD,
    val fontStylePreset: FontStylePreset = FontStylePreset.MODERN,
    val reducedMotion: Boolean = false,
    val hasSeenManifesto: Boolean = false,
    val showWelcomeOnLaunch: Boolean = true,
    val showWelcomeBanner: Boolean = true,
    val guestModeEnabled: Boolean = false,
    val guestDisplayName: String = "Creator",
    val guestAvatarUri: String? = null,
    val memoriesLayout: MemoriesLayoutMode = MemoriesLayoutMode.GRID,
    val aiAutoOrganize: Boolean = true,
    val aiTrendingSuggestions: Boolean = true,
    val aiProactiveReminders: Boolean = true,
    val searchEngine: SearchEngineOption = SearchEngineOption.GOOGLE,
    val youtubePlaybackMode: YouTubePlaybackMode = YouTubePlaybackMode.IN_APP,
    val youtubeStarBehavior: YouTubeStarBehavior = YouTubeStarBehavior.SAVE_MEMORY_AND_FAVORITES,
    val alarmSound: AlarmSoundPreference = AlarmSoundPreference.ZEN_BELL,
    val hudDurationSeconds: Int = 5,
    val minorHudDurationSeconds: Int = 5,
    val minorHudDismissable: Boolean = false,
    val manifestoSeenUids: Set<String> = emptySet(),
    val hasSeenWalkthrough: Boolean = false,
    val walkthroughSeenUids: Set<String> = emptySet(),
    val selectedMusicTrack: MusicTrack = MusicTrack.OFF,
    val appStartJingle: AppStartJingle = AppStartJingle.MAGIN_OVERTURE,
    val autoPlayMusicOnStart: Boolean = false,
    val musicVolume: Float = 0.45f,
    val backButtonOffsetX: Float = 0f,
    val backButtonOffsetY: Float = 0f,
    val hasSeededDemoPins: Boolean = false,
    val shadowVaultPin: String = "0000",
    val ambientRainVolume: Float = 0f,
    val ambientVinylVolume: Float = 0f,
    val ambientCyberVolume: Float = 0f,
    val miniPlayerOffsetX: Float = 0f,
    val miniPlayerOffsetY: Float = 0f,
    val shinobiHandle: String = "Shadow_01",
    val absUid: String = ""
) {
    fun hasSeenManifestoFor(uid: String): Boolean {
        return manifestoSeenUids.contains(uid) || ((uid == "local_guest" || uid == "guest_local") && hasSeenManifesto)
    }

    fun hasSeenWalkthroughFor(uid: String): Boolean {
        return walkthroughSeenUids.contains(uid) || ((uid == "local_guest" || uid == "guest_local") && hasSeenWalkthrough)
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class TaskTimerState(
    val taskId: String? = null,
    val taskTitle: String = "Memory Recall",
    val totalDurationSeconds: Int = 25 * 60,
    val remainingSeconds: Int = 25 * 60,
    val isRunning: Boolean = false,
    val isRinging: Boolean = false,
    val soundPreference: AlarmSoundPreference = AlarmSoundPreference.ZEN_BELL
) {
    val progress: Float
        get() = if (totalDurationSeconds > 0) {
            (totalDurationSeconds - remainingSeconds).toFloat() / totalDurationSeconds.toFloat()
        } else 0f

    val formattedRemaining: String
        get() {
            val minutes = remainingSeconds / 60
            val seconds = remainingSeconds % 60
            return "%02d:%02d".format(minutes, seconds)
        }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class MemoryItem(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val content: String = "",
    val category: String = MemoryCategory.PERSONAL.name,
    val status: String = MemoryStatus.ACTIVE.name,
    val actionableTask: Boolean = false,
    val tags: List<String> = emptyList(),
    val subtasks: List<String> = emptyList(),
    val completedSubtasks: List<String> = emptyList(),
    val sharedListId: String? = null,
    val sharedListName: String = "Personal",
    val reminderAtMillis: Long? = null,
    val snoozedUntilMillis: Long? = null,
    val photoUri: String? = null,
    val videoUri: String? = null,
    val youtubeUrl: String? = null,
    val aiOrganized: Boolean = false,
    val aiNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    @get:Exclude
    val categoryEnum: MemoryCategory
        get() = MemoryCategory.fromRaw(category)

    @get:Exclude
    val statusEnum: MemoryStatus
        get() = MemoryStatus.fromRaw(status)

    @get:Exclude
    val isShared: Boolean
        get() = memberUids.size > 1

    @get:Exclude
    val elementMoods: List<ElementMood>
        get() = tags.mapNotNull { ElementMood.fromTag(it) }.distinct()

    @get:Exclude
    val primaryElementMood: ElementMood?
        get() = elementMoods.firstOrNull()

    @get:Exclude
    val isShadowVault: Boolean
        get() = tags.any { it.equals("vault:shadow", ignoreCase = true) }

    @get:Exclude
    val displayTags: List<String>
        get() = tags.filterNot {
            it.startsWith("element:", ignoreCase = true) || it.equals("vault:shadow", ignoreCase = true)
        }

    fun isOverdue(nowMillis: Long): Boolean {
        return statusEnum == MemoryStatus.ACTIVE &&
            reminderAtMillis != null &&
            reminderAtMillis < nowMillis
    }

    fun isUpcoming(nowMillis: Long): Boolean {
        return statusEnum == MemoryStatus.ACTIVE &&
            reminderAtMillis != null &&
            reminderAtMillis >= nowMillis
    }
}

const val SHADOW_VAULT_TAG = "vault:shadow"

fun List<String>.withElementMood(mood: ElementMood?): List<String> {
    val stripped = filterNot { it.startsWith("element:", ignoreCase = true) }
    return if (mood == null) stripped else (stripped + mood.tagKey).distinct()
}

fun List<String>.withShadowVault(enabled: Boolean): List<String> {
    val stripped = filterNot { it.equals(SHADOW_VAULT_TAG, ignoreCase = true) }
    return if (enabled) (stripped + SHADOW_VAULT_TAG).distinct() else stripped
}

@Immutable
@Keep
@IgnoreExtraProperties
data class SharedList(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val description: String = "",
    val accentKey: String = SpaceAccent.FOREST.name,
    val category: String = SpaceCategory.PERSONAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    @get:Exclude
    val accentEnum: SpaceAccent
        get() = SpaceAccent.fromRaw(accentKey)

    @get:Exclude
    val categoryEnum: SpaceCategory
        get() = SpaceCategory.fromRaw(category)

    @get:Exclude
    val isShared: Boolean
        get() = memberUids.size > 1
}

@Immutable
@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val avatarUri: String? = null,
    val youtubeChannel: String? = null,
    val savedVideos: List<String> = emptyList(),
    val savedVideosCount: Int = 0,
    val statusText: String = "",
    val samplesSeeded: Boolean = false,
    val aiAutoOrganize: Boolean = true,
    val alarmSound: String = AlarmSoundPreference.ZEN_BELL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Immutable
data class AiOrganizedResult(
    val title: String,
    val category: MemoryCategory,
    val actionableTask: Boolean,
    val tags: List<String>,
    val subtasks: List<String>,
    val suggestedReminderMillis: Long?,
    val suggestedReminderLabel: String?,
    val aiNote: String
)

@Immutable
data class AssistantMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val suggestedQuery: String? = null,
    val imageThumbnails: List<String> = emptyList(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val autoSavedMemoryId: String? = null,
    val autoSavedTitle: String? = null,
    val autoSavedReminderLabel: String? = null,
    val autoSaveUndone: Boolean = false,
    /** MAGIN-X: core that answered ("⚡ ONLINE CORE" / "📴 LOCAL CORE") and the engine label. */
    val coreTag: String? = null,
    val engineLabel: String? = null,
    /** MAGIN-X `[ACTION:IMAGE:<q>]`: search query, resolved image url and loading flag. */
    val maginImageQuery: String? = null,
    val maginImageUrl: String? = null,
    val maginImageLoading: Boolean = false,
    /** Short chips describing actions MAGIN-X executed ("🎨 Sculk theme", "🐉 Dragon"…). */
    val actionChips: List<String> = emptyList(),
    /** v-2:5 MAGIN-X threads: 1 = 👍, -1 = 👎, 0 = none. */
    val feedback: Int = 0
)

object YouTubeUtils {
    private val RAW_ID_REGEX = Regex("^[a-zA-Z0-9_-]{11}$")
    private val YOUTUBE_PATH_REGEX = Regex(
        "(?:https?://)?(?:www\\.|m\\.|music\\.)?(?:youtube\\.com/(?:watch\\?(?:.*&)?v=|shorts/|embed/|live/|v/)|youtu\\.be/)([a-zA-Z0-9_-]{11})"
    )
    private val CHANNEL_REGEX = Regex(
        "(?:https?://)?(?:www\\.|m\\.)?youtube\\.com/(?:@[a-zA-Z0-9_.-]+|channel/[a-zA-Z0-9_-]+|c/[a-zA-Z0-9_.-]+|user/[a-zA-Z0-9_.-]+).*",
        RegexOption.IGNORE_CASE
    )

    fun extractVideoId(input: String?): String? {
        if (input.isNullOrBlank()) return null
        val trimmed = input.trim()
        if (RAW_ID_REGEX.matches(trimmed)) return trimmed
        val match = YOUTUBE_PATH_REGEX.find(trimmed) ?: return null
        return match.groupValues.getOrNull(1)
    }

    fun isYouTubeChannelUrl(input: String?): Boolean {
        if (input.isNullOrBlank()) return false
        val trimmed = input.trim()
        return trimmed.startsWith("@") || (CHANNEL_REGEX.matches(trimmed) && extractVideoId(trimmed) == null)
    }

    fun extractChannelDisplayLabel(input: String?): String? {
        if (input.isNullOrBlank()) return null
        val trimmed = input.trim()
        val atMatch = Regex("/(@[a-zA-Z0-9_.-]+)").find(trimmed)
        if (atMatch != null) return atMatch.groupValues[1]
        val cMatch = Regex("/(?:channel|c|user)/([a-zA-Z0-9_.-]+)").find(trimmed)
        if (cMatch != null) return cMatch.groupValues[1]
        return if (trimmed.startsWith("@")) trimmed else null
    }

    fun normalizeVideoUrl(input: String?): String? {
        if (input.isNullOrBlank()) return null
        val trimmed = input.trim()
        val videoId = extractVideoId(trimmed)
        if (videoId != null) {
            return "https://www.youtube.com/watch?v=$videoId"
        }
        return if (trimmed.contains("youtube.com", ignoreCase = true) || trimmed.contains("youtu.be", ignoreCase = true)) {
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
        } else {
            null
        }
    }

    fun normalizeStarTarget(input: String?): String? {
        if (input.isNullOrBlank()) return null
        val trimmed = input.trim()
        val videoId = extractVideoId(trimmed)
        if (videoId != null) {
            return "https://www.youtube.com/watch?v=$videoId"
        }
        if (trimmed.startsWith("@")) {
            return "https://www.youtube.com/$trimmed"
        }
        if (trimmed.contains("youtube.com", ignoreCase = true) || trimmed.contains("youtu.be", ignoreCase = true)) {
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed.replace("://m.youtube.com", "://www.youtube.com")
            } else {
                "https://$trimmed"
            }
        }
        return null
    }

    fun getEmbedUrl(input: String?): String? {
        val videoId = extractVideoId(input) ?: return null
        return "https://www.youtube.com/embed/$videoId?playsinline=1&rel=0"
    }

    fun getThumbnailUrl(input: String?): String? {
        val videoId = extractVideoId(input) ?: return null
        return "https://img.youtube.com/vi/$videoId/hqdefault.jpg"
    }

    fun normalizeChannelUrl(channelInput: String?): String? {
        val raw = channelInput?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return when {
            raw.startsWith("https://", ignoreCase = true) -> raw
            raw.startsWith("http://", ignoreCase = true) -> "https://" + raw.removePrefix("http://")
            raw.contains("youtube.com/", ignoreCase = true) -> "https://$raw"
            raw.startsWith("@") -> "https://www.youtube.com/$raw"
            else -> "https://www.youtube.com/@$raw"
        }
    }

    fun buildMobileHomeUrl(): String = "https://m.youtube.com"

    fun buildMobileWatchUrl(videoId: String): String {
        val safeId = videoId.replace(Regex("[^A-Za-z0-9_-]"), "")
        return "https://m.youtube.com/watch?v=$safeId"
    }

    fun buildSearchUrl(query: String): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return "https://www.youtube.com/results?search_query=$encoded"
    }

    fun buildMobileSearchUrl(query: String): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return "https://m.youtube.com/results?search_query=$encoded"
    }

    fun findFirstYouTubeUrl(text: String): String? {
        val words = text.split("\\s+".toRegex())
        return words.firstOrNull {
            it.contains("youtube.com", ignoreCase = true) || it.contains("youtu.be", ignoreCase = true)
        }?.let { normalizeStarTarget(it) }
    }

    fun openExternalUrl(context: Context, url: String): Boolean {
        val normalized = if (url.startsWith("http://") || url.startsWith("https://")) {
            url
        } else {
            "https://$url"
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
