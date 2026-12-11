package com.absolute.maginx.ui

/**
 * Links in chat: short readable labels instead of long glued URLs, and where a link should open. Pure (unit-tested).
 *  - youtube.com/watch?v=…&t=41s → "▶ YouTube 0:41", youtube.com/shorts/… → "▶ Short"
 *  - reddit.com/r/sub/comments/… → "👥 r/sub"
 *  - en.wikipedia.org/wiki/Dark_triad → "📖 Wikipedia · Dark triad"
 *  - anything else → "🔗 site.com › last-part"
 */
object Links {
    /** A bare link inside text (stops before spaces, quotes, brackets and closing punctuation). */
    val bare = Regex("https?://[^\\s<>\"'`\\[\\]{}|\\\\^]+")

    /** Trailing punctuation that belongs to the sentence, not the link: "see https://x.com." → "https://x.com". */
    fun trimUrl(raw: String): String {
        var u = raw
        while (u.isNotEmpty() && u.last() in ".,;:!?*_~") u = u.dropLast(1)
        // A closing ")" belongs to the link only if it opened one: (https://en.wikipedia.org/wiki/Foo_(bar)).
        while (u.endsWith(")") && u.count { it == ')' } > u.count { it == '(' }) u = u.dropLast(1)
        return u
    }

    fun host(url: String): String =
        runCatching { java.net.URI(url).host }.getOrNull().orEmpty().lowercase().removePrefix("www.").removePrefix("m.").removePrefix("mobile.")

    private fun decode(s: String): String = runCatching { java.net.URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    private fun clock(sec: Int): String = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec % 3600 / 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)

    /** "41s", "1m5s", "1h2m3s" or "65" → seconds; -1 if none. */
    fun seconds(t: String?): Int {
        if (t.isNullOrBlank()) return -1
        t.toIntOrNull()?.let { return it }
        val m = Regex("^(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s)?$").find(t) ?: return -1
        val (h, mi, s) = m.destructured
        if (h.isEmpty() && mi.isEmpty() && s.isEmpty()) return -1
        return (h.toIntOrNull() ?: 0) * 3600 + (mi.toIntOrNull() ?: 0) * 60 + (s.toIntOrNull() ?: 0)
    }

    private fun query(url: String, key: String): String? =
        Regex("[?&#]" + Regex.escape(key) + "=([^&#]*)").find(url)?.groupValues?.get(1)

    /** The short label for a link. Pure. */
    fun short(url: String): String {
        val h = host(url)
        if (h.isEmpty()) return url.take(40)
        val path = runCatching { java.net.URI(url).rawPath }.getOrNull().orEmpty()
        if (h == "youtube.com" || h == "youtu.be" || h == "music.youtube.com") {
            val t = seconds(query(url, "t") ?: query(url, "start"))
            return when {
                path.startsWith("/shorts/") -> "▶ Short"
                path.startsWith("/@") -> "▶ " + decode(path.removePrefix("/").substringBefore('/'))
                path.startsWith("/results") -> "▶ YouTube search"
                t > 0 -> "▶ YouTube " + clock(t)
                else -> "▶ YouTube"
            }
        }
        if (h.endsWith("reddit.com") || h == "redd.it") {
            val sub = Regex("^/r/([A-Za-z0-9_]+)").find(path)?.groupValues?.get(1)
            return if (sub != null) "👥 r/$sub" else "👥 Reddit"
        }
        if (h.endsWith("wikipedia.org")) {
            val title = decode(path.substringAfter("/wiki/", "")).replace('_', ' ').take(36)
            return if (title.isNotBlank()) "📖 Wikipedia · $title" else "📖 Wikipedia"
        }
        if (h == "github.com") {
            val parts = path.trim('/').split('/').filter { it.isNotBlank() }
            return "🐙 " + (if (parts.size >= 2) "${parts[0]}/${parts[1]}" else "GitHub")
        }
        if (h == "google.com" && path.startsWith("/search")) return "🔎 Google · " + decode(query(url, "q").orEmpty()).replace('+', ' ').take(30)
        if (h == "maps.google.com" || (h == "google.com" && path.startsWith("/maps"))) return "📍 Maps"
        val last = path.trim('/').split('/').lastOrNull { it.isNotBlank() && !it.matches(Regex("\\d+")) }
            ?.let { decode(it).substringBeforeLast('.').replace(Regex("[-_+]+"), " ").trim() }
            ?.takeIf { it.length in 3..40 && it.any { c -> c.isLetter() } }
        return "🔗 " + h + (if (last != null) " › $last" else "")
    }

    /** A markdown label that is just the URL (or empty) gets the short label instead. Pure. */
    fun label(label: String, url: String): String {
        val l = label.trim()
        return if (l.isEmpty() || l == url || l.startsWith("http://") || l.startsWith("https://") || l.startsWith("www.")) short(url) else l
    }

    /** Labels drawn as small chips (citations from research, shortened bare links). */
    fun isChip(label: String): Boolean = label.startsWith("▶") || label.startsWith("👥") || label.startsWith("🌐") ||
        label.startsWith("🔗") || label.startsWith("📖") || label.startsWith("🐙") || label.startsWith("🔎") || label.startsWith("📍")

    /** Links that must leave the app (sign-in pages Google blocks in WebViews, app stores, mail, phone). Pure. */
    fun external(url: String): Boolean {
        val u = url.lowercase()
        if (!u.startsWith("http://") && !u.startsWith("https://")) return true
        val h = host(u)
        return h == "accounts.google.com" || h == "play.google.com" || h.endsWith(".apple.com") || h == "apps.apple.com" ||
            u.endsWith(".apk") || h == "wa.me" || h == "api.whatsapp.com" || h == "t.me"
    }

    /** The YouTube video id in a link (watch, shorts, embed, youtu.be), or null. Pure. */
    fun youtubeId(url: String): String? =
        Regex("(?:[?&]v=|youtu\\.be/|/shorts/|/embed/|/live/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])").find(url)?.groupValues?.get(1)

    /** What the in-app browser loads first: links with no scheme get https, Google searches for plain words. Pure. */
    fun resolve(input: String): String {
        val t = input.trim()
        if (t.startsWith("http://") || t.startsWith("https://")) return t
        if (!t.contains(' ') && Regex("^[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+(/.*)?$").matches(t)) return "https://$t"
        return "https://www.google.com/search?q=" + java.net.URLEncoder.encode(t, "UTF-8")
    }
}
