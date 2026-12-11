package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AccentPalette
import com.example.model.AlarmSoundPreference
import com.example.model.AppSettings
import com.example.model.AppStartJingle
import com.example.model.AppThemeMode
import com.example.model.BackdropMode
import com.example.model.FontScalePreset
import com.example.model.FontStylePreset
import com.example.model.MemoriesLayoutMode
import com.example.model.MusicTrack
import com.example.model.SearchEngineOption
import com.example.model.YouTubePlaybackMode
import com.example.model.YouTubeStarBehavior
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.maginSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "magin_settings"
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val BACKDROP_MODE = stringPreferencesKey("backdrop_mode")
        /** One-time switch of existing installs to the Nexus pink look (theme + accent + wallpaper). */
        val NEXUS_STYLE_V1 = booleanPreferencesKey("nexus_style_v1")
        /** Absolution v-2:0: one-time switch of every install to the Deluxe Edition theme (still changeable after). */
        val DELUXE_V2 = booleanPreferencesKey("deluxe_v2")
        /** One-time switch of existing installs to the CapCut Sky default wallpaper. */
        val CAPCUT_SKY_DEFAULT_V1 = booleanPreferencesKey("capcut_sky_default_v1")
        /**
         * Deluxe Glow became its own wallpaper choice. Before, the Deluxe theme silently drew its glow in place
         * of CapCut Sky / Clean Studio, so picking those did nothing. Until this flag is saved, that old
         * look is kept (Deluxe + sky/clean = Deluxe Glow); after it, the stored wallpaper is always honoured.
         */
        val DELUXE_GLOW_V1 = booleanPreferencesKey("deluxe_glow_backdrop_v1")
        val CUSTOM_BACKDROP_URI = stringPreferencesKey("custom_backdrop_uri")
        val BACKDROP_BLUR_DP = floatPreferencesKey("backdrop_blur_dp")
        val BACKDROP_DIM_ALPHA = floatPreferencesKey("backdrop_dim_alpha")
        val CARD_OPACITY = floatPreferencesKey("card_opacity")
        val WATERMARK_ENABLED = booleanPreferencesKey("watermark_enabled")
        val WATERMARK_TEXT = stringPreferencesKey("watermark_text")
        val WATERMARK_OPACITY = floatPreferencesKey("watermark_opacity")
        val FONT_SCALE_PRESET = stringPreferencesKey("font_scale_preset")
        val FONT_STYLE_PRESET = stringPreferencesKey("font_style_preset")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val HAS_SEEN_MANIFESTO = booleanPreferencesKey("has_seen_manifesto")
        val SHOW_WELCOME_ON_LAUNCH = booleanPreferencesKey("show_welcome_on_launch")
        val SHOW_WELCOME_BANNER = booleanPreferencesKey("show_welcome_banner")
        val GUEST_MODE_ENABLED = booleanPreferencesKey("guest_mode_enabled")
        val GUEST_DISPLAY_NAME = stringPreferencesKey("guest_display_name")
        val GUEST_AVATAR_URI = stringPreferencesKey("guest_avatar_uri")
        val MEMORIES_LAYOUT = stringPreferencesKey("memories_layout")
        val AI_AUTO_ORGANIZE = booleanPreferencesKey("ai_auto_organize")
        val AI_TRENDING_SUGGESTIONS = booleanPreferencesKey("ai_trending_suggestions")
        val AI_PROACTIVE_REMINDERS = booleanPreferencesKey("ai_proactive_reminders")
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val YOUTUBE_PLAYBACK_MODE = stringPreferencesKey("youtube_playback_mode")
        val YOUTUBE_STAR_BEHAVIOR = stringPreferencesKey("youtube_star_behavior")
        val ALARM_SOUND = stringPreferencesKey("alarm_sound")
        val HUD_DURATION_SECONDS = androidx.datastore.preferences.core.intPreferencesKey("hud_duration_seconds")
        val MINOR_HUD_DURATION_SECONDS = androidx.datastore.preferences.core.intPreferencesKey("minor_hud_duration_seconds")
        val MINOR_HUD_DISMISSABLE = booleanPreferencesKey("minor_hud_dismissable")
        val MANIFESTO_SEEN_UIDS = stringSetPreferencesKey("manifesto_seen_uids")
        val HAS_SEEN_WALKTHROUGH = booleanPreferencesKey("has_seen_walkthrough")
        val WALKTHROUGH_SEEN_UIDS = stringSetPreferencesKey("walkthrough_seen_uids")
        val SELECTED_MUSIC_TRACK = stringPreferencesKey("selected_music_track")
        val APP_START_JINGLE = stringPreferencesKey("app_start_jingle")
        val AUTO_PLAY_MUSIC_ON_START = booleanPreferencesKey("auto_play_music_on_start")
        val MUSIC_VOLUME = floatPreferencesKey("music_volume")
        val BACK_BUTTON_OFFSET_X = floatPreferencesKey("back_button_offset_x")
        val BACK_BUTTON_OFFSET_Y = floatPreferencesKey("back_button_offset_y")
        val HAS_SEEDED_DEMO_PINS = booleanPreferencesKey("has_seeded_demo_pins")
        val SHADOW_VAULT_PIN = stringPreferencesKey("shadow_vault_pin")
        val AMBIENT_RAIN_VOLUME = floatPreferencesKey("ambient_rain_volume")
        val AMBIENT_VINYL_VOLUME = floatPreferencesKey("ambient_vinyl_volume")
        val AMBIENT_CYBER_VOLUME = floatPreferencesKey("ambient_cyber_volume")
        val MINI_PLAYER_OFFSET_X = floatPreferencesKey("mini_player_offset_x")
        val MINI_PLAYER_OFFSET_Y = floatPreferencesKey("mini_player_offset_y")
        val SHINOBI_HANDLE = stringPreferencesKey("shinobi_handle")
        val ABS_UID = stringPreferencesKey("abs_uid")
    }

    val settingsFlow: Flow<AppSettings> = context.maginSettingsDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
            AppSettings(
                themeMode = effectiveThemeMode(prefs),
                accentPalette = effectiveAccent(prefs),
                backdropMode = effectiveBackdrop(prefs),
                customBackdropUri = prefs[Keys.CUSTOM_BACKDROP_URI]?.takeIf { it.isNotBlank() },
                backdropBlurDp = (prefs[Keys.BACKDROP_BLUR_DP] ?: 0f).coerceIn(0f, 24f),
                backdropDimAlpha = (prefs[Keys.BACKDROP_DIM_ALPHA] ?: 0.28f).coerceIn(0f, 0.85f),
                cardOpacity = (prefs[Keys.CARD_OPACITY] ?: 0.94f).coerceIn(0.55f, 1.0f),
                watermarkEnabled = prefs[Keys.WATERMARK_ENABLED] ?: true,
                watermarkText = prefs[Keys.WATERMARK_TEXT]?.ifBlank { "ABSOLUTION" } ?: "ABSOLUTION",
                watermarkOpacity = (prefs[Keys.WATERMARK_OPACITY] ?: 0.08f).coerceIn(0.02f, 0.35f),
                fontScalePreset = FontScalePreset.fromRaw(prefs[Keys.FONT_SCALE_PRESET]),
                fontStylePreset = FontStylePreset.fromRaw(prefs[Keys.FONT_STYLE_PRESET]),
                reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
                hasSeenManifesto = prefs[Keys.HAS_SEEN_MANIFESTO] ?: false,
                showWelcomeOnLaunch = prefs[Keys.SHOW_WELCOME_ON_LAUNCH] ?: true,
                showWelcomeBanner = prefs[Keys.SHOW_WELCOME_BANNER] ?: true,
                guestModeEnabled = prefs[Keys.GUEST_MODE_ENABLED] ?: false,
                guestDisplayName = prefs[Keys.GUEST_DISPLAY_NAME]?.ifBlank { "Creator" } ?: "Creator",
                guestAvatarUri = prefs[Keys.GUEST_AVATAR_URI]?.takeIf { it.isNotBlank() },
                memoriesLayout = MemoriesLayoutMode.fromRaw(prefs[Keys.MEMORIES_LAYOUT]),
                aiAutoOrganize = prefs[Keys.AI_AUTO_ORGANIZE] ?: true,
                aiTrendingSuggestions = prefs[Keys.AI_TRENDING_SUGGESTIONS] ?: true,
                aiProactiveReminders = prefs[Keys.AI_PROACTIVE_REMINDERS] ?: true,
                searchEngine = SearchEngineOption.fromRaw(prefs[Keys.SEARCH_ENGINE]),
                youtubePlaybackMode = YouTubePlaybackMode.fromRaw(prefs[Keys.YOUTUBE_PLAYBACK_MODE]),
                youtubeStarBehavior = YouTubeStarBehavior.fromRaw(prefs[Keys.YOUTUBE_STAR_BEHAVIOR]),
                alarmSound = AlarmSoundPreference.fromRaw(prefs[Keys.ALARM_SOUND]),
                hudDurationSeconds = (prefs[Keys.HUD_DURATION_SECONDS] ?: 5).coerceIn(1, 10),
                minorHudDurationSeconds = (prefs[Keys.MINOR_HUD_DURATION_SECONDS] ?: 5).coerceIn(1, 10),
                minorHudDismissable = prefs[Keys.MINOR_HUD_DISMISSABLE] ?: false,
                manifestoSeenUids = prefs[Keys.MANIFESTO_SEEN_UIDS] ?: emptySet(),
                hasSeenWalkthrough = prefs[Keys.HAS_SEEN_WALKTHROUGH] ?: false,
                walkthroughSeenUids = prefs[Keys.WALKTHROUGH_SEEN_UIDS] ?: emptySet(),
                selectedMusicTrack = MusicTrack.fromRaw(prefs[Keys.SELECTED_MUSIC_TRACK]),
                appStartJingle = AppStartJingle.fromRaw(prefs[Keys.APP_START_JINGLE]),
                autoPlayMusicOnStart = prefs[Keys.AUTO_PLAY_MUSIC_ON_START] ?: false,
                musicVolume = (prefs[Keys.MUSIC_VOLUME] ?: 0.45f).coerceIn(0f, 1f),
                backButtonOffsetX = prefs[Keys.BACK_BUTTON_OFFSET_X] ?: 0f,
                backButtonOffsetY = prefs[Keys.BACK_BUTTON_OFFSET_Y] ?: 0f,
                hasSeededDemoPins = prefs[Keys.HAS_SEEDED_DEMO_PINS] ?: false,
                shadowVaultPin = prefs[Keys.SHADOW_VAULT_PIN]?.takeIf { it.length == 4 } ?: "0000",
                ambientRainVolume = (prefs[Keys.AMBIENT_RAIN_VOLUME] ?: 0f).coerceIn(0f, 1f),
                ambientVinylVolume = (prefs[Keys.AMBIENT_VINYL_VOLUME] ?: 0f).coerceIn(0f, 1f),
                ambientCyberVolume = (prefs[Keys.AMBIENT_CYBER_VOLUME] ?: 0f).coerceIn(0f, 1f),
                miniPlayerOffsetX = prefs[Keys.MINI_PLAYER_OFFSET_X] ?: 0f,
                miniPlayerOffsetY = prefs[Keys.MINI_PLAYER_OFFSET_Y] ?: 0f,
                shinobiHandle = prefs[Keys.SHINOBI_HANDLE]?.ifBlank { "Shadow_01" } ?: "Shadow_01",
                absUid = prefs[Keys.ABS_UID].orEmpty()
            )
        }

    // Until the user touches any look setting after the Nexus update, the Nexus defaults win over
    // whatever was stored before (the old cyan/indigo look). The first edit persists them.
    private fun nexusApplied(prefs: Preferences) = prefs[Keys.NEXUS_STYLE_V1] == true

    private fun deluxeApplied(prefs: Preferences) = prefs[Keys.DELUXE_V2] == true

    // Deluxe is the default for everyone: until the one-time switch is saved, it wins over the stored theme.
    private fun effectiveThemeMode(prefs: Preferences): AppThemeMode =
        if (deluxeApplied(prefs)) AppThemeMode.fromRaw(prefs[Keys.THEME_MODE]) else AppThemeMode.DELUXE

    private fun effectiveAccent(prefs: Preferences): AccentPalette =
        if (nexusApplied(prefs)) AccentPalette.fromRaw(prefs[Keys.ACCENT_PALETTE]) else AccentPalette.NEXUS_PINK

    // CapCut Sky is the default wallpaper: until the user picks a wallpaper after this update, it wins
    // over whatever was stored (a custom photo the user chose is always kept).
    private fun effectiveBackdrop(prefs: Preferences): BackdropMode {
        val stored = BackdropMode.fromRaw(prefs[Keys.BACKDROP_MODE])
        if (prefs[Keys.DELUXE_GLOW_V1] == true) return stored
        if (stored == BackdropMode.CUSTOM_PHOTO) return stored
        val legacy = if (prefs[Keys.CAPCUT_SKY_DEFAULT_V1] == true) stored else BackdropMode.CAPCUT_SKY
        val wasGlow = effectiveThemeMode(prefs) == AppThemeMode.DELUXE &&
            (legacy == BackdropMode.CAPCUT_SKY || legacy == BackdropMode.CLEAN_SURFACE)
        return if (wasGlow) BackdropMode.DELUXE_GLOW else legacy
    }

    private fun persistNexusDefaults(prefs: androidx.datastore.preferences.core.MutablePreferences) {
        if (prefs[Keys.DELUXE_GLOW_V1] != true) {
            // Freeze what the user sees today before any change is applied.
            prefs[Keys.BACKDROP_MODE] = effectiveBackdrop(prefs).name
            prefs[Keys.CAPCUT_SKY_DEFAULT_V1] = true
            prefs[Keys.DELUXE_GLOW_V1] = true
        }
        if (prefs[Keys.CAPCUT_SKY_DEFAULT_V1] != true) {
            prefs[Keys.BACKDROP_MODE] = effectiveBackdrop(prefs).name
            prefs[Keys.CAPCUT_SKY_DEFAULT_V1] = true
        }
        if (!deluxeApplied(prefs)) {
            prefs[Keys.THEME_MODE] = AppThemeMode.DELUXE.name
            prefs[Keys.DELUXE_V2] = true
        }
        if (nexusApplied(prefs)) return
        prefs[Keys.THEME_MODE] = effectiveThemeMode(prefs).name
        prefs[Keys.ACCENT_PALETTE] = effectiveAccent(prefs).name
        prefs[Keys.BACKDROP_MODE] = effectiveBackdrop(prefs).name
        prefs[Keys.NEXUS_STYLE_V1] = true
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.maginSettingsDataStore.edit { prefs ->
            persistNexusDefaults(prefs)
            prefs[Keys.THEME_MODE] = mode.name
            prefs[Keys.BACKDROP_MODE] = backdropForTheme(mode, BackdropMode.fromRaw(prefs[Keys.BACKDROP_MODE])).name
            if (mode == AppThemeMode.ICHIGO_NEON && prefs[Keys.BACKDROP_MODE] == BackdropMode.CLEAN_SURFACE.name) {
                prefs[Keys.BACKDROP_MODE] = BackdropMode.ICHIGO_ARTWORK.name
            }
        }
    }

    suspend fun setAccentPalette(palette: AccentPalette) {
        context.maginSettingsDataStore.edit { persistNexusDefaults(it); it[Keys.ACCENT_PALETTE] = palette.name }
    }

    suspend fun setBackdropMode(mode: BackdropMode) {
        context.maginSettingsDataStore.edit { prefs ->
            persistNexusDefaults(prefs)
            prefs[Keys.BACKDROP_MODE] = mode.name
            val theme = AppThemeMode.fromRaw(prefs[Keys.THEME_MODE])
            themeForBackdrop(mode, theme)?.let { prefs[Keys.THEME_MODE] = it.name }
        }
    }

    suspend fun setCustomBackdropUri(uri: String?) {
        context.maginSettingsDataStore.edit { prefs ->
            persistNexusDefaults(prefs)
            if (uri.isNullOrBlank()) {
                prefs.remove(Keys.CUSTOM_BACKDROP_URI)
            } else {
                prefs[Keys.CUSTOM_BACKDROP_URI] = uri
                prefs[Keys.BACKDROP_MODE] = BackdropMode.CUSTOM_PHOTO.name
            }
        }
    }

    suspend fun setBackdropBlurDp(blurDp: Float) {
        context.maginSettingsDataStore.edit { it[Keys.BACKDROP_BLUR_DP] = blurDp.coerceIn(0f, 24f) }
    }

    suspend fun setBackdropDimAlpha(dimAlpha: Float) {
        context.maginSettingsDataStore.edit { it[Keys.BACKDROP_DIM_ALPHA] = dimAlpha.coerceIn(0f, 0.85f) }
    }

    suspend fun setCardOpacity(opacity: Float) {
        context.maginSettingsDataStore.edit { it[Keys.CARD_OPACITY] = opacity.coerceIn(0.55f, 1.0f) }
    }

    suspend fun setWatermarkEnabled(enabled: Boolean) {
        context.maginSettingsDataStore.edit { it[Keys.WATERMARK_ENABLED] = enabled }
    }

    suspend fun setWatermarkText(text: String) {
        context.maginSettingsDataStore.edit {
            it[Keys.WATERMARK_TEXT] = text.trim().ifBlank { "ABSOLUTION" }.take(28)
        }
    }

    suspend fun setWatermarkOpacity(opacity: Float) {
        context.maginSettingsDataStore.edit { it[Keys.WATERMARK_OPACITY] = opacity.coerceIn(0.02f, 0.35f) }
    }

    suspend fun setFontScalePreset(preset: FontScalePreset) {
        context.maginSettingsDataStore.edit { it[Keys.FONT_SCALE_PRESET] = preset.name }
    }

    suspend fun setFontStylePreset(preset: FontStylePreset) {
        context.maginSettingsDataStore.edit { it[Keys.FONT_STYLE_PRESET] = preset.name }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.maginSettingsDataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    suspend fun setHasSeenManifesto(seen: Boolean) {
        context.maginSettingsDataStore.edit { it[Keys.HAS_SEEN_MANIFESTO] = seen }
    }

    suspend fun setShowWelcomeOnLaunch(show: Boolean) {
        context.maginSettingsDataStore.edit { it[Keys.SHOW_WELCOME_ON_LAUNCH] = show }
    }

    suspend fun setShowWelcomeBanner(show: Boolean) {
        context.maginSettingsDataStore.edit { it[Keys.SHOW_WELCOME_BANNER] = show }
    }

    suspend fun enterGuestMode(displayName: String, avatarUri: String?) {
        context.maginSettingsDataStore.edit { prefs ->
            prefs[Keys.GUEST_MODE_ENABLED] = true
            prefs[Keys.GUEST_DISPLAY_NAME] = displayName.trim().ifBlank { "Creator" }.take(80)
            if (avatarUri.isNullOrBlank()) {
                prefs.remove(Keys.GUEST_AVATAR_URI)
            } else {
                prefs[Keys.GUEST_AVATAR_URI] = avatarUri
            }
        }
    }

    suspend fun setGuestModeEnabled(enabled: Boolean) {
        context.maginSettingsDataStore.edit { it[Keys.GUEST_MODE_ENABLED] = enabled }
    }

    suspend fun updateGuestProfile(displayName: String? = null, avatarUri: String? = null) {
        context.maginSettingsDataStore.edit { prefs ->
            displayName?.trim()?.takeIf { it.isNotBlank() }?.let {
                prefs[Keys.GUEST_DISPLAY_NAME] = it.take(80)
            }
            avatarUri?.trim()?.takeIf { it.isNotBlank() }?.let {
                prefs[Keys.GUEST_AVATAR_URI] = it.take(2000)
            }
        }
    }

    suspend fun setMemoriesLayout(layout: MemoriesLayoutMode) {
        context.maginSettingsDataStore.edit { it[Keys.MEMORIES_LAYOUT] = layout.name }
    }

    suspend fun setAiAutoOrganize(enabled: Boolean) {
        context.maginSettingsDataStore.edit { it[Keys.AI_AUTO_ORGANIZE] = enabled }
    }

    suspend fun setAiTrendingSuggestions(enabled: Boolean) {
        context.maginSettingsDataStore.edit { it[Keys.AI_TRENDING_SUGGESTIONS] = enabled }
    }

    suspend fun setAiProactiveReminders(enabled: Boolean) {
        context.maginSettingsDataStore.edit { it[Keys.AI_PROACTIVE_REMINDERS] = enabled }
    }

    suspend fun setSearchEngine(engine: SearchEngineOption) {
        context.maginSettingsDataStore.edit { it[Keys.SEARCH_ENGINE] = engine.name }
    }

    suspend fun setYouTubePlaybackMode(mode: YouTubePlaybackMode) {
        context.maginSettingsDataStore.edit { it[Keys.YOUTUBE_PLAYBACK_MODE] = mode.name }
    }

    suspend fun setYouTubeStarBehavior(behavior: YouTubeStarBehavior) {
        context.maginSettingsDataStore.edit { it[Keys.YOUTUBE_STAR_BEHAVIOR] = behavior.name }
    }

    suspend fun setAlarmSound(sound: AlarmSoundPreference) {
        context.maginSettingsDataStore.edit { it[Keys.ALARM_SOUND] = sound.name }
    }

    suspend fun setHudDurationSeconds(seconds: Int) {
        context.maginSettingsDataStore.edit { it[Keys.HUD_DURATION_SECONDS] = seconds.coerceIn(1, 10) }
    }

    suspend fun setMinorHudDurationSeconds(seconds: Int) {
        context.maginSettingsDataStore.edit { it[Keys.MINOR_HUD_DURATION_SECONDS] = seconds.coerceIn(1, 10) }
    }

    suspend fun setMinorHudDismissable(dismissable: Boolean) {
        context.maginSettingsDataStore.edit { it[Keys.MINOR_HUD_DISMISSABLE] = dismissable }
    }

    suspend fun markManifestoSeenFor(uid: String) {
        if (uid.isBlank()) return
        context.maginSettingsDataStore.edit { prefs ->
            val current = prefs[Keys.MANIFESTO_SEEN_UIDS] ?: emptySet()
            prefs[Keys.MANIFESTO_SEEN_UIDS] = current + uid
            prefs[Keys.HAS_SEEN_MANIFESTO] = true
        }
    }

    suspend fun resetManifestoFor(uid: String) {
        context.maginSettingsDataStore.edit { prefs ->
            val current = prefs[Keys.MANIFESTO_SEEN_UIDS] ?: emptySet()
            prefs[Keys.MANIFESTO_SEEN_UIDS] = if (uid.isBlank()) current else current - uid
            prefs[Keys.HAS_SEEN_MANIFESTO] = false
        }
    }

    suspend fun markWalkthroughSeenFor(uid: String) {
        if (uid.isBlank()) return
        context.maginSettingsDataStore.edit { prefs ->
            val current = prefs[Keys.WALKTHROUGH_SEEN_UIDS] ?: emptySet()
            prefs[Keys.WALKTHROUGH_SEEN_UIDS] = current + uid
            prefs[Keys.HAS_SEEN_WALKTHROUGH] = true
        }
    }

    suspend fun resetWalkthroughFor(uid: String) {
        context.maginSettingsDataStore.edit { prefs ->
            val current = prefs[Keys.WALKTHROUGH_SEEN_UIDS] ?: emptySet()
            prefs[Keys.WALKTHROUGH_SEEN_UIDS] = if (uid.isBlank()) current else current - uid
            prefs[Keys.HAS_SEEN_WALKTHROUGH] = false
        }
    }

    suspend fun setSelectedMusicTrack(track: MusicTrack) {
        context.maginSettingsDataStore.edit { it[Keys.SELECTED_MUSIC_TRACK] = track.name }
    }

    suspend fun setAppStartJingle(jingle: AppStartJingle) {
        context.maginSettingsDataStore.edit { it[Keys.APP_START_JINGLE] = jingle.name }
    }

    suspend fun setAutoPlayMusicOnStart(enabled: Boolean) {
        context.maginSettingsDataStore.edit { it[Keys.AUTO_PLAY_MUSIC_ON_START] = enabled }
    }

    suspend fun setMusicVolume(volume: Float) {
        context.maginSettingsDataStore.edit { it[Keys.MUSIC_VOLUME] = volume.coerceIn(0f, 1f) }
    }

    suspend fun setBackButtonOffset(x: Float, y: Float) {
        context.maginSettingsDataStore.edit { prefs ->
            prefs[Keys.BACK_BUTTON_OFFSET_X] = x
            prefs[Keys.BACK_BUTTON_OFFSET_Y] = y
        }
    }

    suspend fun markDemoPinsSeeded() {
        context.maginSettingsDataStore.edit { it[Keys.HAS_SEEDED_DEMO_PINS] = true }
    }

    suspend fun setShadowVaultPin(pin: String) {
        val clean = pin.filter { it.isDigit() }.take(4).padStart(4, '0')
        context.maginSettingsDataStore.edit { it[Keys.SHADOW_VAULT_PIN] = clean }
    }

    suspend fun setAmbientVolumes(rain: Float, vinyl: Float, cyber: Float) {
        context.maginSettingsDataStore.edit { prefs ->
            prefs[Keys.AMBIENT_RAIN_VOLUME] = rain.coerceIn(0f, 1f)
            prefs[Keys.AMBIENT_VINYL_VOLUME] = vinyl.coerceIn(0f, 1f)
            prefs[Keys.AMBIENT_CYBER_VOLUME] = cyber.coerceIn(0f, 1f)
        }
    }

    suspend fun setMiniPlayerOffset(x: Float, y: Float) {
        context.maginSettingsDataStore.edit { prefs ->
            prefs[Keys.MINI_PLAYER_OFFSET_X] = x
            prefs[Keys.MINI_PLAYER_OFFSET_Y] = y
        }
    }

    suspend fun setShinobiHandle(handle: String) {
        val clean = handle.trim().replace(Regex("\\s+"), "_").take(24).ifBlank { "Shadow_01" }
        context.maginSettingsDataStore.edit { it[Keys.SHINOBI_HANDLE] = clean }
    }

    suspend fun getOrCreateAbsUid(): String {
        var resolved = ""
        context.maginSettingsDataStore.edit { prefs ->
            val existing = prefs[Keys.ABS_UID]
            if (!existing.isNullOrBlank()) {
                resolved = existing
            } else {
                val created = "abs_" + java.util.UUID.randomUUID().toString().replace("-", "").take(8)
                prefs[Keys.ABS_UID] = created
                resolved = created
            }
        }
        return resolved
    }

    suspend fun setAbsUid(uid: String) {
        val clean = uid.trim().take(32)
        if (clean.isNotBlank()) {
            context.maginSettingsDataStore.edit { it[Keys.ABS_UID] = clean }
        }
    }
}

/**
 * Wallpaper ↔ theme pairing (pure, unit-tested). Picking a wallpaper always shows that wallpaper:
 * - Deluxe Glow needs the Deluxe theme (its colours come from the Deluxe palette).
 * - CapCut Sky is the white Absolution look, so a dark theme switches to Clean Light (dark text on white).
 * Returns the theme to switch to, or null to keep the current one.
 */
internal fun themeForBackdrop(backdrop: BackdropMode, theme: AppThemeMode): AppThemeMode? = when (backdrop) {
    BackdropMode.DELUXE_GLOW -> if (theme == AppThemeMode.DELUXE) null else AppThemeMode.DELUXE
    BackdropMode.CAPCUT_SKY -> if (theme == AppThemeMode.CLEAN_LIGHT || theme == AppThemeMode.SYSTEM) null else AppThemeMode.CLEAN_LIGHT
    else -> null
}

/** When the theme changes, keep the wallpaper unless it no longer fits (glow without Deluxe, white sky under Deluxe). */
internal fun backdropForTheme(theme: AppThemeMode, backdrop: BackdropMode): BackdropMode = when {
    theme == AppThemeMode.DELUXE && backdrop == BackdropMode.CAPCUT_SKY -> BackdropMode.DELUXE_GLOW
    theme != AppThemeMode.DELUXE && backdrop == BackdropMode.DELUXE_GLOW ->
        if (theme == AppThemeMode.CLEAN_LIGHT || theme == AppThemeMode.SYSTEM) BackdropMode.CAPCUT_SKY else BackdropMode.CLEAN_SURFACE
    else -> backdrop
}
