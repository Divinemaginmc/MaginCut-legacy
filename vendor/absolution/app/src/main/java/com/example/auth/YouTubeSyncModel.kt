package com.example.auth

/**
 * The three steps of syncing YouTube with the app's Google account (pure, unit-tested):
 *  1. ACCOUNT — signed in to Absolution with Google (Credential Manager, the main app's sign-in).
 *  2. ACCESS  — YouTube read-only access granted (native consent → playlists via the YouTube API).
 *  3. PLAYER  — the in-app YouTube player is signed in too (web session cookies).
 */
enum class YouTubeSyncStep(val title: String, val detail: String) {
    ACCOUNT("Google account", "Sign in to Absolution with Google"),
    ACCESS("YouTube access", "Read-only: playlists and library"),
    PLAYER("YouTube player", "Stay signed in while you watch"),
    DONE("All synced", "Absolution and YouTube use one account");

    companion object {
        fun of(appSignedIn: Boolean, accessGranted: Boolean, playerSignedIn: Boolean): YouTubeSyncStep = when {
            !appSignedIn && !accessGranted -> ACCOUNT
            !accessGranted -> ACCESS
            !playerSignedIn -> PLAYER
            else -> DONE
        }

        /** Steps shown in the stepper (DONE isn't a step of its own). */
        val steps = listOf(ACCOUNT, ACCESS, PLAYER)

        /** First name-ish label for "Continue as …" from an email. */
        fun shortName(email: String?): String? = email?.substringBefore('@')?.takeIf { it.isNotBlank() }
            ?.split('.', '_', '-')?.firstOrNull { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }

        /** Mobile YouTube URL for a synced playlist id ("" ids rejected). */
        fun playlistUrl(id: String): String? = id.trim().takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c == '_' || c == '-' } }
            ?.let { "https://m.youtube.com/playlist?list=$it" }
    }
}
