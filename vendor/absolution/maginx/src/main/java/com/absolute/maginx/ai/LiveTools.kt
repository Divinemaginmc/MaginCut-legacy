package com.absolute.maginx.ai

import android.util.Log
import com.absolute.maginx.data.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Live-data plugins. All free and keyless, so they work for every user without sign-up:
 * Open-Meteo (weather), ExchangeRate-API open endpoint (currency), CoinGecko (crypto),
 * Free Dictionary API, Jikan / MyAnimeList (anime), Open Library (books), plus the app plugins
 * (page reader, GitHub, PageSpeed audit, RDAP domains, App Store, Iconify, is.gd, status pages,
 * mcsrvstat.us, TheSportsDB, Hugging Face trending). See docs/MAGINX_APPS.md.
 *
 * [detect] is pure (unit-tested); [run] fetches and returns the data as [Source]s, which the prompt builder
 * hands to the model as numbered sources, so answers cite real, current numbers.
 */
object LiveTools {

    data class Plug(val id: String, val name: String, val by: String, val desc: String, val emoji: String, val example: String, val category: String)

    /** Every plugin: the first wave below plus the keyless wave 2 in [MoreTools]. */
    val plugs: List<Plug> get() = basePlugs + MoreTools.plugs

    private val basePlugs = listOf(
        Plug("weather", "Weather", "Open-Meteo", "Live weather and a 3-day forecast for any city in the world.", "🌦️", "Weather in Tokyo", "Live data"),
        Plug("currency", "Currency converter", "ExchangeRate-API", "Live exchange rates for 160 currencies, yen, shillings, dollars and more.", "💱", "100 USD to JPY", "Live data"),
        Plug("crypto", "Crypto prices", "CoinGecko", "Live Bitcoin, Ethereum, Solana and other coin prices with 24 h change.", "🪙", "Bitcoin price", "Live data"),
        Plug("dictionary", "Dictionary", "Free Dictionary API", "Definitions, examples, synonyms and pronunciation.", "📖", "Define serendipity", "Knowledge"),
        Plug("anime", "Anime", "Jikan · MyAnimeList", "Scores, episodes, status and synopsis of any anime.", "🎌", "Anime Solo Leveling", "Knowledge"),
        Plug("books", "Books", "Open Library", "Find books by title or author with first-publish years.", "📚", "Books by Haruki Murakami", "Knowledge"),
        Plug("reader", "Page reader", "MAGIN X · Jina Reader", "Paste any link and ask about it: MAGIN X reads the real page (articles, docs, API references).", "📄", "Summarize https://en.wikipedia.org/wiki/Psychology", "Knowledge"),
        Plug("github", "GitHub repos", "GitHub API", "Stars, languages, latest release and the file structure of any public repo, for reviews and architecture diagrams.", "🐙", "Explain github.com/facebook/react with a diagram", "Developer tools"),
        Plug("siteaudit", "Website audit", "Google PageSpeed", "Speed, accessibility, SEO and best-practice scores for any site, plus the top fixes (takes up to a minute).", "⚡", "Audit absolution-app.vercel.app", "Developer tools"),
        Plug("domain", "Domain lookup", "RDAP registry", "Who registered a domain, when it expires, its registrar, or whether it looks free to buy.", "🌐", "Is maginx.ai available?", "Developer tools"),
        Plug("appstore", "App Store lookup", "Apple App Store", "Rating, number of reviews, price, size and latest version of any iPhone app.", "📱", "Rating of the Duolingo app", "Developer tools"),
        Plug("icons", "Icon finder", "Iconify", "Fluent, Material, Lucide and 150+ open icon sets, with SVG links and ready-to-paste code.", "🎨", "Fluent settings icon", "Developer tools"),
        Plug("shortlink", "Short links", "is.gd", "Turn a long link into a short one you can share.", "🔗", "Shorten https://absolution-app.vercel.app/admin", "Developer tools"),
        Plug("status", "Is it down?", "Official status pages", "Live status of ChatGPT, Claude, Discord, GitHub, Reddit, Fortnite and more.", "🚦", "Is Discord down?", "Live data"),
        Plug("minecraft", "Minecraft servers", "mcsrvstat.us", "Is a Java or Bedrock server online, players, version and MOTD.", "⛏️", "Is mc.hypixel.net online?", "Live data"),
        Plug("sports", "Sports", "TheSportsDB", "Team info, recent results and upcoming matches.", "⚽", "Arsenal next match", "Live data"),
        Plug("models", "Trending AI models", "Hugging Face Hub", "The open-source AI models trending right now.", "🤗", "Trending AI models", "Knowledge")
    )

    sealed class Ask(val plug: String) {
        data class Weather(val place: String) : Ask("weather")
        data class Currency(val amount: Double, val from: String, val to: String) : Ask("currency")
        data class Crypto(val coin: String) : Ask("crypto")
        data class Define(val word: String) : Ask("dictionary")
        data class Anime(val title: String) : Ask("anime")
        data class Books(val query: String, val byAuthor: Boolean) : Ask("books")
        data class Read(val url: String) : Ask("reader")
        data class Repo(val owner: String, val repo: String) : Ask("github")
        data class Audit(val url: String) : Ask("siteaudit")
        data class Domain(val domain: String) : Ask("domain")
        data class AppStore(val name: String) : Ask("appstore")
        data class Icons(val query: String, val prefix: String) : Ask("icons")
        data class Shorten(val url: String) : Ask("shortlink")
        data class Status(val service: String, val base: String) : Ask("status")
        data class Mc(val host: String, val bedrock: Boolean) : Ask("minecraft")
        data class Sports(val team: String) : Ask("sports")
        data class Models(val image: Boolean) : Ask("models")
        /** A wave-2 plugin from [MoreTools]; [id] is the plugin id, the args depend on the plugin. */
        data class Extra(val id: String, val arg: String = "", val arg2: String = "") : Ask(id)
    }

    // ------------------------------------------------------------------ detection (pure)

    private val currencyNames: Map<String, String> = mapOf(
        "usd" to "USD", "dollar" to "USD", "dollars" to "USD", "$" to "USD", "bucks" to "USD",
        "kes" to "KES", "ksh" to "KES", "kshs" to "KES", "shilling" to "KES", "shillings" to "KES",
        "jpy" to "JPY", "yen" to "JPY", "¥" to "JPY",
        "eur" to "EUR", "euro" to "EUR", "euros" to "EUR", "€" to "EUR",
        "gbp" to "GBP", "pound" to "GBP", "pounds" to "GBP", "£" to "GBP", "quid" to "GBP",
        "inr" to "INR", "rupee" to "INR", "rupees" to "INR",
        "cny" to "CNY", "yuan" to "CNY", "rmb" to "CNY",
        "krw" to "KRW", "won" to "KRW", "ngn" to "NGN", "naira" to "NGN",
        "zar" to "ZAR", "rand" to "ZAR", "aed" to "AED", "dirham" to "AED", "dirhams" to "AED",
        "sar" to "SAR", "riyal" to "SAR", "ugx" to "UGX", "tzs" to "TZS", "rwf" to "RWF", "etb" to "ETB",
        "cad" to "CAD", "aud" to "AUD", "nzd" to "NZD", "chf" to "CHF", "franc" to "CHF", "francs" to "CHF",
        "sek" to "SEK", "nok" to "NOK", "dkk" to "DKK", "pln" to "PLN", "try" to "TRY", "lira" to "TRY",
        "brl" to "BRL", "real" to "BRL", "reais" to "BRL", "mxn" to "MXN", "peso" to "MXN", "pesos" to "MXN",
        "rub" to "RUB", "ruble" to "RUB", "rubles" to "RUB", "hkd" to "HKD", "sgd" to "SGD", "thb" to "THB", "baht" to "THB",
        "php" to "PHP", "idr" to "IDR", "rupiah" to "IDR", "myr" to "MYR", "ringgit" to "MYR", "egp" to "EGP", "ghs" to "GHS", "cedi" to "GHS"
    )

    private val coins: Map<String, String> = mapOf(
        "bitcoin" to "bitcoin", "btc" to "bitcoin", "ethereum" to "ethereum", "eth" to "ethereum",
        "solana" to "solana", "dogecoin" to "dogecoin", "doge" to "dogecoin", "xrp" to "ripple", "ripple" to "ripple",
        "cardano" to "cardano", "bnb" to "binancecoin", "litecoin" to "litecoin", "ltc" to "litecoin",
        "toncoin" to "the-open-network", "tether" to "tether", "usdt" to "tether", "pepe" to "pepe", "shiba" to "shiba-inu"
    )

    private val weatherRx = Regex("\\b(weather|forecast|temperature|raining|rain|snowing|snow|humidity|humid|sunny|hot outside|cold outside)\\b", RegexOption.IGNORE_CASE)
    private val placeRx = Regex("\\b(?:in|at|for|around)\\s+([\\p{L}][\\p{L} .'-]{1,40})", RegexOption.IGNORE_CASE)
    private val timeTail = Regex("\\s+(today|tomorrow|tonight|now|right now|this week|this weekend|next week|currently|like|please|pls)\\b.*$", RegexOption.IGNORE_CASE)
    private val amountRx = Regex("([$€£¥]?)\\s?(\\d[\\d,]*(?:\\.\\d+)?)\\s*([a-z$€£¥]{1,9})?\\s+(?:to|in|into|=|->)\\s+([a-z$€£¥]{1,9})\\b", RegexOption.IGNORE_CASE)
    private val pairRx = Regex("\\b([a-z]{3,9})\\s+(?:to|vs|in|into|against)\\s+([a-z]{3,9})\\b", RegexOption.IGNORE_CASE)
    private val rateWords = Regex("\\b(rate|rates|exchange|convert|conversion|worth)\\b", RegexOption.IGNORE_CASE)
    private val priceWords = Regex("\\b(price|prices|worth|value|cost|how much|trading|market|chart|today)\\b", RegexOption.IGNORE_CASE)
    private val defineRx = Regex(
        "^(?:please\\s+)?(?:define|definition of|meaning of|what(?:'s| is) the meaning of|what does)\\s+[\"'“]?([\\p{L}][\\p{L}'-]{1,30}(?:\\s[\\p{L}'-]{1,20})?)[\"'”]?(?:\\s+mean)?\\s*[?.!]*$",
        RegexOption.IGNORE_CASE
    )
    private val animeA = Regex("\\banime\\s+(?:called\\s+|named\\s+|series\\s+)?[\"“]?([\\p{L}\\d][^?\"”!.,]{1,60})", RegexOption.IGNORE_CASE)
    private val animeB = Regex("\\b(?:about|is|watch|rate|review|of)\\s+(?:the\\s+)?([\\p{L}\\d][^?\"”!.,]{1,50}?)\\s+anime\\b", RegexOption.IGNORE_CASE)
    private val animeStop = Regex("^(recommend|recommendations|like|to |for |that |with |shows|series|movies|is |are |was |and |or |i |you |me |girl|boy|style|art|character|characters|fan|fans|good|best|top|new|old)", RegexOption.IGNORE_CASE)
    private val booksBy = Regex("\\bbooks?\\s+(?:by|from|written by)\\s+([\\p{L}][\\p{L} .'-]{1,50})", RegexOption.IGNORE_CASE)
    private val bookTitled = Regex("\\bbook\\s+(?:called|named|titled)\\s+[\"“]?([\\p{L}\\d][^?\"”!.]{1,60})", RegexOption.IGNORE_CASE)

    private fun cur(token: String?): String? = token?.lowercase(Locale.ROOT)?.trim()?.let { currencyNames[it] }

    private fun cleanPlace(raw: String): String = raw.replace(timeTail, "").trim().trimEnd('?', '.', '!', ',').trim()

    /** What live data the message asks for. Empty when it asks for none. */
    fun detect(text: String): List<Ask> {
        val more = MoreTools.detect(text)
        // Grammar and translation take the whole message: nothing else should run on the pasted text.
        if (more.any { it.plug == "grammar" || it.plug == "translate" }) return more
        var base = detectBasic(text) + detectApps(text)
        // A QR code or a video link is the job; reading the linked page as well only wastes time.
        if (more.any { it.plug == "qr" || it.plug == "video" }) base = base.filter { it !is Ask.Read && it !is Ask.Shorten }
        // "anime trivia", "anime this season": the quiz / season chart is the answer, not a title lookup.
        if (more.any { it.plug == "anilist" || it.plug == "trivia" }) base = base.filter { it !is Ask.Anime }
        // Free e-book requests go to Project Gutenberg rather than the paid-book search.
        if (more.any { it.plug == "ebooks" }) base = base.filter { it !is Ask.Books }
        return (base + more).distinctBy { it.plug }
    }

    private fun detectBasic(text: String): List<Ask> {
        val t = text.trim()
        if (t.isEmpty() || t.length > 400) return emptyList()
        val out = mutableListOf<Ask>()

        if (weatherRx.containsMatchIn(t)) {
            val after = t.substring(weatherRx.find(t)!!.range.first)
            val m = placeRx.find(after) ?: placeRx.find(t)
            val place = m?.let { cleanPlace(it.groupValues[1]) }.orEmpty()
            if (place.length >= 2 && place.lowercase(Locale.ROOT) !in setOf("the", "my area", "here", "general")) out += Ask.Weather(place)
        }

        amountRx.find(t)?.let { m ->
            val amount = m.groupValues[2].replace(",", "").toDoubleOrNull()
            val from = cur(m.groupValues[3].ifBlank { m.groupValues[1] })
            val to = cur(m.groupValues[4])
            if (amount != null && from != null && to != null && from != to) out += Ask.Currency(amount, from, to)
        }
        if (out.none { it is Ask.Currency } && rateWords.containsMatchIn(t)) {
            pairRx.findAll(t).firstNotNullOfOrNull { m ->
                val a = cur(m.groupValues[1]); val b = cur(m.groupValues[2])
                if (a != null && b != null && a != b) Ask.Currency(1.0, a, b) else null
            }?.let { out += it }
        }

        if (priceWords.containsMatchIn(t)) {
            Regex("\\b[\\p{L}]+\\b").findAll(t.lowercase(Locale.ROOT)).map { it.value }
                .firstNotNullOfOrNull { coins[it] }?.let { out += Ask.Crypto(it) }
        }

        defineRx.find(t)?.let { m ->
            val w = m.groupValues[1].trim().removeSuffix(" mean").trim()
            if (w.lowercase(Locale.ROOT) !in setOf("this", "that", "it", "these", "those", "he", "she", "they", "you", "i", "life", "love")) out += Ask.Define(w)
        }

        listOfNotNull(animeA.find(t)?.groupValues?.get(1), animeB.find(t)?.groupValues?.get(1))
            .map { it.trim() }
            .firstOrNull { it.length >= 2 && !animeStop.containsMatchIn(it) }
            ?.let { out += Ask.Anime(it.take(60)) }

        booksBy.find(t)?.let { out += Ask.Books(it.groupValues[1].trim().trimEnd('?', '.', '!'), byAuthor = true) }
            ?: bookTitled.find(t)?.let { out += Ask.Books(it.groupValues[1].trim(), byAuthor = false) }

        return out.distinctBy { it.plug }
    }

    // ------------------------------------------------------------------ app plugins (pure detection)
    // Free, keyless stand-ins for the ChatGPT developer apps (QueryHost, Not Just You, aso.best, doDomain,
    // Web Performance Insights / Accessibility Repair / LovableSEO, GitDiagram, URLMe.link, Fluenticons,
    // SportsAPIs.dev, Hopper and the docs readers). Mirrored and tested in Python before shipping.

    private val urlRx = Regex("https?://[^\\s<>\"'`)\\]]+", RegexOption.IGNORE_CASE)
    private val hostRx = Regex("(?<![@\\w.-])((?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,24}|\\d{1,3}(?:\\.\\d{1,3}){3})(?::(\\d{2,5}))?(?![\\w-])", RegexOption.IGNORE_CASE)
    private val ghRx = Regex("github\\.com/([A-Za-z0-9-]{1,39})/([A-Za-z0-9._-]{1,100})", RegexOption.IGNORE_CASE)
    private val repoRx = Regex("\\b(?:repo|repository)\\s+([A-Za-z0-9-]{1,39})/([A-Za-z0-9._-]{1,100})", RegexOption.IGNORE_CASE)
    private val shortW = Regex("\\b(shorten|shortener|short link|short url|shorter link|tiny ?url|make (?:it|this|the link) short(?:er)?)\\b", RegexOption.IGNORE_CASE)
    private val auditW = Regex("\\b(audit|pagespeed|page speed|lighthouse|speed test|speed score|seo|accessibility|a11y|wcag|core web vitals|load(?:ing)? (?:time|speed)|how fast|performance)\\b", RegexOption.IGNORE_CASE)
    private val domainW = Regex("\\b(whois|who owns|who registered|registrar|domain|expir(?:e|es|y|ation)|(?:taken|available|registered)\\s*\\??\\s*\$)", RegexOption.IGNORE_CASE)
    private val mcW = Regex("\\b(minecraft|mc|bedrock|smp)\\b", RegexOption.IGNORE_CASE)
    private val mcS = Regex("\\b(server|ip|online|players|status|up|down|motd)\\b", RegexOption.IGNORE_CASE)
    private val statusW = Regex("\\b(down|outage|outages|status|not working|offline|broken|having (?:issues|problems)|is it up|up right now|server issues|crashing)\\b", RegexOption.IGNORE_CASE)
    private val appA = Regex("\\b(?:rating|ratings|reviews|stars|size|price|version|downloads)\\s+(?:of|for|on)\\s+(?:the\\s+)?([\\p{L}\\d][\\p{L}\\d &'.+:-]{1,40}?)\\s+app\\b", RegexOption.IGNORE_CASE)
    private val appB = Regex("\\b(?:app ?store|ios app|iphone app)\\s+(?:rating|ratings|reviews|info|listing|page|lookup|details)?\\s*(?:of|for)?\\s*(?:the\\s+)?([\\p{L}\\d][\\p{L}\\d &'.+:-]{1,40}?)(?:\\s+app)?\\s*[?.!]*\$", RegexOption.IGNORE_CASE)
    private val appC = Regex("^(?:what(?:'s| is)\\s+)?(?:the\\s+)?([\\p{L}\\d][\\p{L}\\d&'.+:-]{1,30}(?:\\s[\\p{L}\\d&'.+:-]{1,20}){0,2}?)\\s+app\\s+(?:rating|ratings|reviews|size|price|version)\\b", RegexOption.IGNORE_CASE)
    private val spA = Regex("\\b([\\p{L}][\\p{L}.'-]{1,20}(?:\\s[\\p{L}.'-]{1,20}){0,3}?)(?:'s|’s)?\\s+(?:next|last|latest|upcoming|previous)\\s+(?:match|game|fixture|fixtures|result|results|score)\\b", RegexOption.IGNORE_CASE)
    private val spB = Regex("\\b(?:next|last|latest|upcoming|previous)\\s+(?:match|game|fixture|fixtures|result|results|score)\\s+(?:of|for)\\s+([\\p{L}][\\p{L}.'-]{1,20}(?:\\s[\\p{L}.'-]{1,20}){0,2})", RegexOption.IGNORE_CASE)
    private val spC = Regex("\\b(?:did|will|when do|when does)\\s+([\\p{L}][\\p{L}.'-]{1,20}(?:\\s[\\p{L}.'-]{1,20}){0,2}?)\\s+(?:win|lose|draw|play next|play)\\b", RegexOption.IGNORE_CASE)
    private val spD = Regex("^([\\p{L}][\\p{L}.'-]{1,20}(?:\\s[\\p{L}.'-]{1,20}){0,2}?)\\s+(?:score|scores|fixtures|results|standings)\\s*(?:today|tonight|yesterday|this week)?\\s*[?.!]*\$", RegexOption.IGNORE_CASE)
    private val modelsRx = Regex("\\b(?:trending|latest|newest|new|top|best|popular)\\s+(?:(?:open[- ]?source|open[- ]weights?|ai|llms?|hugging ?face|text|image|chat|coding)\\s+)*(?:models|llms)\\b", RegexOption.IGNORE_CASE)
    private val iconA = Regex("\\b(?:icons?|svg)\\s+(?:for|of)\\s+(?:an?\\s+|the\\s+)?([\\p{L}][\\p{L}-]{1,20}(?:\\s[\\p{L}-]{1,15})?)", RegexOption.IGNORE_CASE)
    private val iconB = Regex("\\b(fluent|material|lucide|tabler|phosphor|heroicons?|feather|bootstrap)\\s+([\\p{L}][\\p{L}-]{1,20}(?:\\s[\\p{L}-]{1,15})?)\\s+icons?\\b", RegexOption.IGNORE_CASE)
    private val iconC = Regex("\\b([\\p{L}][\\p{L}-]{1,20})\\s+icons?\\s+(?:for|in)\\s+(?:my\\s+)?(?:app|code|website|ui|react|compose|flutter|html)\\b", RegexOption.IGNORE_CASE)
    private val mediaRx = Regex("(youtube\\.com|youtu\\.be|tiktok\\.com|instagram\\.com|facebook\\.com|fb\\.watch|twitter\\.com|x\\.com|\\.(?:png|jpe?g|gif|webp|mp4|mp3|pdf|zip|apk)(?:\\?|\$))", RegexOption.IGNORE_CASE)
    private val services: List<Triple<Regex, String, String>> = listOf(
        Triple(Regex("\\b(?:chat ?gpt|openai)\\b", RegexOption.IGNORE_CASE), "ChatGPT / OpenAI", "status.openai.com"),
        Triple(Regex("\\b(?:claude|anthropic)\\b", RegexOption.IGNORE_CASE), "Claude / Anthropic", "status.anthropic.com"),
        Triple(Regex("\\b(?:discord)\\b", RegexOption.IGNORE_CASE), "Discord", "discordstatus.com"),
        Triple(Regex("\\b(?:github)\\b", RegexOption.IGNORE_CASE), "GitHub", "www.githubstatus.com"),
        Triple(Regex("\\b(?:reddit)\\b", RegexOption.IGNORE_CASE), "Reddit", "www.redditstatus.com"),
        Triple(Regex("\\b(?:cloudflare)\\b", RegexOption.IGNORE_CASE), "Cloudflare", "www.cloudflarestatus.com"),
        Triple(Regex("\\b(?:vercel)\\b", RegexOption.IGNORE_CASE), "Vercel", "www.vercel-status.com"),
        Triple(Regex("\\b(?:dropbox)\\b", RegexOption.IGNORE_CASE), "Dropbox", "status.dropbox.com"),
        Triple(Regex("\\b(?:notion)\\b", RegexOption.IGNORE_CASE), "Notion", "www.notion-status.com"),
        Triple(Regex("\\b(?:zoom)\\b", RegexOption.IGNORE_CASE), "Zoom", "status.zoom.us"),
        Triple(Regex("\\b(?:figma)\\b", RegexOption.IGNORE_CASE), "Figma", "status.figma.com"),
        Triple(Regex("\\b(?:supabase)\\b", RegexOption.IGNORE_CASE), "Supabase", "status.supabase.com"),
        Triple(Regex("\\b(?:epic games|fortnite)\\b", RegexOption.IGNORE_CASE), "Epic Games / Fortnite", "status.epicgames.com"),
        Triple(Regex("\\b(?:npm)\\b", RegexOption.IGNORE_CASE), "npm", "status.npmjs.org"),
        Triple(Regex("\\b(?:digital ?ocean)\\b", RegexOption.IGNORE_CASE), "DigitalOcean", "status.digitalocean.com"),
        Triple(Regex("\\b(?:twilio)\\b", RegexOption.IGNORE_CASE), "Twilio", "status.twilio.com"),
        Triple(Regex("\\b(?:linear)\\b", RegexOption.IGNORE_CASE), "Linear", "linearstatus.com")
    )
    private val fileTld = setOf("apk", "css", "csv", "docx", "exe", "gif", "gradle", "htm", "html", "java", "jpeg", "jpg", "js", "json", "kt", "kts", "md", "mp3", "mp4", "pdf", "png", "py", "sh", "ts", "txt", "webp", "xlsx", "xml", "yaml", "yml", "zip")
    private val nameStop = setOf("a", "about", "an", "are", "check", "did", "do", "does", "for", "get", "give", "her", "his", "how", "i", "in", "is", "it", "me", "my", "of", "on", "our", "show", "tell", "that", "the", "their", "they", "this", "was", "we", "what", "what's", "whats", "when", "who", "will", "with", "you", "your")
    private val badIcon = setOf("app", "apps", "code", "game", "games", "logo", "project", "site", "ui", "website")
    private val iconPrefix = mapOf("fluent" to "fluent", "material" to "material-symbols", "lucide" to "lucide", "tabler" to "tabler", "phosphor" to "ph", "heroicon" to "heroicons", "heroicons" to "heroicons", "feather" to "feather", "bootstrap" to "bi")
    private fun trimUrl(u: String): String = u.trimEnd('.', ',', '!', '?', ';', ':')

    private fun cleanName(raw: String): String {
        val s = raw.trim().trim('?', '.', '!', ',').replace(Regex("['’]s$"), "").trim()
        val w = s.split(Regex("\\s+")).filter { it.isNotBlank() }.toMutableList()
        while (w.isNotEmpty() && w.first().lowercase(Locale.ROOT) in nameStop) w.removeAt(0)
        while (w.isNotEmpty() && w.last().lowercase(Locale.ROOT) in nameStop) w.removeAt(w.size - 1)
        return w.joinToString(" ")
    }

    /** Host names and IPs in the text (lower-case) with an optional port; file names like main.kt are skipped. */
    private fun hosts(t: String): List<Pair<String, String>> = hostRx.findAll(t).mapNotNull { m ->
        val h = m.groupValues[1].lowercase(Locale.ROOT)
        if (h.substringAfterLast('.') in fileTld) null else h to m.groupValues[2]
    }.toList()

    fun detectApps(text: String): List<Ask> {
        val t = text.trim()
        if (t.isEmpty() || t.length > 1500) return emptyList()
        val out = mutableListOf<Ask>()
        val urls = urlRx.findAll(t).map { trimUrl(it.value) }.toList()

        val gh = ghRx.find(t) ?: repoRx.find(t)
        if (gh != null) out += Ask.Repo(gh.groupValues[1], gh.groupValues[2].trimEnd('.').removeSuffix(".git"))

        val short = shortW.containsMatchIn(t) && urls.isNotEmpty()
        if (short) out += Ask.Shorten(urls[0])

        val hs = hosts(t)
        val firstName = hs.firstOrNull()?.first?.takeIf { !it.first().isDigit() }
        var audit: String? = null
        if (auditW.containsMatchIn(t)) {
            audit = urls.firstOrNull() ?: firstName?.let { "https://$it" }
            audit?.let { out += Ask.Audit(it) }
        }
        if (domainW.containsMatchIn(t) && firstName != null) out += Ask.Domain(firstName.removePrefix("www."))

        hs.firstOrNull()?.let { (h, port) ->
            val mcw = mcW.containsMatchIn(t)
            val mcs = mcS.containsMatchIn(t)
            val mcHost = h.startsWith("mc.") || h.startsWith("play.")
            if ((mcw && (mcs || mcHost)) || (mcHost && mcs) || h.contains("hypixel")) {
                out += Ask.Mc(if (port.isNotEmpty()) "$h:$port" else h, Regex("\\bbedrock\\b", RegexOption.IGNORE_CASE).containsMatchIn(t))
            }
        }

        if (statusW.containsMatchIn(t)) {
            services.firstOrNull { it.first.containsMatchIn(t) }?.let { out += Ask.Status(it.second, it.third) }
        }

        listOf(appA, appB, appC).firstNotNullOfOrNull { rx -> rx.find(t)?.let { cleanName(it.groupValues[1]) }?.takeIf { it.length >= 2 } }
            ?.let { out += Ask.AppStore(it) }

        listOf(spA, spB, spC, spD).firstNotNullOfOrNull { rx -> rx.find(t)?.let { cleanName(it.groupValues[1]) }?.takeIf { it.length >= 3 } }
            ?.let { out += Ask.Sports(it) }

        modelsRx.find(t)?.let { out += Ask.Models(it.value.lowercase(Locale.ROOT).contains("image")) }

        val ib = iconB.find(t)
        if (ib != null) {
            out += Ask.Icons(ib.groupValues[2].trim(), iconPrefix[ib.groupValues[1].lowercase(Locale.ROOT)].orEmpty())
        } else {
            val m = iconC.find(t) ?: iconA.find(t)
            val q = m?.let { cleanName(it.groupValues[1]) }.orEmpty().let { if (it.lowercase(Locale.ROOT) in badIcon) "" else it }
            if (q.length >= 2) {
                val pm = Regex("\\b(fluent|material|lucide|tabler|phosphor|heroicons?|feather|bootstrap)\\b", RegexOption.IGNORE_CASE).find(t)
                out += Ask.Icons(q, pm?.let { iconPrefix[it.groupValues[1].lowercase(Locale.ROOT)] }.orEmpty())
            }
        }

        if (urls.isNotEmpty() && !short && audit == null) {
            urls.firstOrNull { u -> !mediaRx.containsMatchIn(u) && !(gh != null && u.lowercase(Locale.ROOT).contains("github.com")) }
                ?.let { out += Ask.Read(it) }
        }
        return out.distinctBy { it.plug }
    }

    // ------------------------------------------------------------------ fetching

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String): String? = runCatching {
        http.newCall(Request.Builder().url(url).header("User-Agent", "MAGIN-X/1.3 (Android; free plugins)").build()).execute().use { r ->
            if (r.isSuccessful) r.body?.string() else null
        }
    }.onFailure { Log.d("MaginX", "live: ${it.message}") }.getOrNull()

    /** Runs every detected, enabled plugin in parallel (max ~12 s). */
    suspend fun run(text: String, enabled: (String) -> Boolean): List<Source> = withContext(Dispatchers.IO) {
        val asks = detect(text).filter { enabled(it.plug) }
        if (asks.isEmpty()) return@withContext emptyList()
        withTimeoutOrNull(if (asks.any { it is Ask.Audit }) 70_000L else 20_000L) {
            coroutineScope { asks.map { a -> async { runCatching { fetch(a) }.getOrNull() } }.awaitAll().filterNotNull() }
        } ?: emptyList()
    }

    private fun fetch(a: Ask): Source? = when (a) {
        is Ask.Weather -> weather(a.place)
        is Ask.Currency -> currency(a)
        is Ask.Crypto -> crypto(a.coin)
        is Ask.Define -> define(a.word)
        is Ask.Anime -> anime(a.title)
        is Ask.Books -> books(a)
        is Ask.Read -> read(a.url)
        is Ask.Repo -> repo(a.owner, a.repo)
        is Ask.Audit -> audit(a.url)
        is Ask.Domain -> domain(a.domain)
        is Ask.AppStore -> appStore(a.name)
        is Ask.Icons -> icons(a)
        is Ask.Shorten -> shorten(a.url)
        is Ask.Status -> status(a)
        is Ask.Mc -> minecraft(a)
        is Ask.Sports -> sports(a.team)
        is Ask.Models -> models(a.image)
        is Ask.Extra -> MoreTools.fetch(a)
    }

    private fun weatherText(code: Int): String = when (code) {
        0 -> "clear sky"; 1 -> "mainly clear"; 2 -> "partly cloudy"; 3 -> "overcast"
        45, 48 -> "fog"; 51, 53, 55 -> "drizzle"; 56, 57 -> "freezing drizzle"
        61 -> "light rain"; 63 -> "rain"; 65 -> "heavy rain"; 66, 67 -> "freezing rain"
        71 -> "light snow"; 73 -> "snow"; 75 -> "heavy snow"; 77 -> "snow grains"
        80, 81 -> "rain showers"; 82 -> "violent rain showers"; 85, 86 -> "snow showers"
        95 -> "thunderstorm"; 96, 99 -> "thunderstorm with hail"; else -> "code $code"
    }

    private fun weather(place: String): Source? {
        val geo = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=${enc(place)}") ?: return null)
            .optJSONArray("results")?.optJSONObject(0) ?: return null
        val lat = geo.optDouble("latitude"); val lon = geo.optDouble("longitude")
        val name = listOf(geo.optString("name"), geo.optString("admin1"), geo.optString("country")).filter { it.isNotBlank() }.distinct().joinToString(", ")
        val o = JSONObject(
            get(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&timezone=auto&forecast_days=3" +
                    "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,precipitation" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
            ) ?: return null
        )
        val c = o.optJSONObject("current") ?: return null
        val d = o.optJSONObject("daily")
        val text = buildString {
            append("Live weather for $name (local time ${c.optString("time").replace('T', ' ')}): ")
            append("${c.optDouble("temperature_2m")}°C, feels like ${c.optDouble("apparent_temperature")}°C, ")
            append("${weatherText(c.optInt("weather_code"))}, humidity ${c.optInt("relative_humidity_2m")}%, wind ${c.optDouble("wind_speed_10m")} km/h, ")
            append("precipitation ${c.optDouble("precipitation")} mm.")
            if (d != null) {
                val days = d.optJSONArray("time") ?: JSONArray()
                append(" Forecast:")
                for (i in 0 until minOf(3, days.length())) {
                    append(" ${days.optString(i)}: ${weatherText(d.optJSONArray("weather_code")?.optInt(i) ?: -1)}, ")
                    append("${d.optJSONArray("temperature_2m_min")?.optDouble(i)}–${d.optJSONArray("temperature_2m_max")?.optDouble(i)}°C, ")
                    append("rain chance ${d.optJSONArray("precipitation_probability_max")?.optInt(i)}%.")
                }
            }
        }
        return Source("Weather · $name (Open-Meteo)", "https://open-meteo.com/", text)
    }

    private fun currency(a: Ask.Currency): Source? {
        val o = JSONObject(get("https://open.er-api.com/v6/latest/${a.from}") ?: return null)
        if (o.optString("result") != "success") return null
        val rate = o.optJSONObject("rates")?.optDouble(a.to, Double.NaN) ?: return null
        if (rate.isNaN()) return null
        val total = a.amount * rate
        val text = "Live exchange rate (updated ${o.optString("time_last_update_utc")}): 1 ${a.from} = ${"%.4f".format(Locale.US, rate)} ${a.to}. " +
            "${"%,.2f".format(Locale.US, a.amount)} ${a.from} = ${"%,.2f".format(Locale.US, total)} ${a.to}. " +
            "Rates are mid-market; banks and M-Pesa/forex bureaus add a margin."
        return Source("Exchange rate ${a.from} → ${a.to} (ExchangeRate-API)", "https://www.exchangerate-api.com/", text)
    }

    private fun crypto(id: String): Source? {
        val o = JSONObject(
            get("https://api.coingecko.com/api/v3/simple/price?ids=$id&vs_currencies=usd,eur,jpy,kes&include_24hr_change=true&include_market_cap=true") ?: return null
        ).optJSONObject(id) ?: return null
        val text = "Live price of $id: $${"%,.4f".format(Locale.US, o.optDouble("usd"))} USD, €${"%,.2f".format(Locale.US, o.optDouble("eur"))}, " +
            "¥${"%,.0f".format(Locale.US, o.optDouble("jpy"))}, KSh ${"%,.2f".format(Locale.US, o.optDouble("kes"))}. " +
            "24 h change ${"%.2f".format(Locale.US, o.optDouble("usd_24h_change"))}%. Market cap $${"%,.0f".format(Locale.US, o.optDouble("usd_market_cap"))}. " +
            "Crypto is volatile; this is not financial advice."
        return Source("Crypto · $id (CoinGecko)", "https://www.coingecko.com/en/coins/$id", text)
    }

    private fun define(word: String): Source? {
        val arr = JSONArray(get("https://api.dictionaryapi.dev/api/v2/entries/en/${enc(word.lowercase(Locale.ROOT))}") ?: return null)
        val e = arr.optJSONObject(0) ?: return null
        val text = buildString {
            append("Dictionary entry for \"${e.optString("word")}\"")
            e.optString("phonetic").takeIf { it.isNotBlank() }?.let { append(" ($it)") }
            append(":")
            val meanings = e.optJSONArray("meanings") ?: JSONArray()
            for (i in 0 until minOf(3, meanings.length())) {
                val m = meanings.optJSONObject(i) ?: continue
                val defs = m.optJSONArray("definitions") ?: continue
                for (j in 0 until minOf(2, defs.length())) {
                    val d = defs.optJSONObject(j) ?: continue
                    append(" [${m.optString("partOfSpeech")}] ${d.optString("definition")}")
                    d.optString("example").takeIf { it.isNotBlank() }?.let { append(" Example: \"$it\".") }
                }
                val syn = m.optJSONArray("synonyms")
                if (syn != null && syn.length() > 0) append(" Synonyms: " + (0 until minOf(5, syn.length())).joinToString(", ") { syn.optString(it) } + ".")
            }
        }
        return Source("Dictionary · ${e.optString("word")}", "https://en.wiktionary.org/wiki/${enc(e.optString("word"))}", text)
    }

    private fun anime(title: String): Source? {
        val arr = JSONObject(get("https://api.jikan.moe/v4/anime?limit=2&sfw=true&q=${enc(title)}") ?: return null).optJSONArray("data") ?: return null
        if (arr.length() == 0) return null
        val text = buildString {
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                append("${a.optString("title_english").ifBlank { a.optString("title") }} (${a.optString("title_japanese")}): ")
                append("${a.optString("type")}, ${a.optString("episodes").takeIf { it != "null" } ?: "?"} episodes, ${a.optString("status")}, ")
                append("score ${a.optString("score").takeIf { it != "null" } ?: "n/a"} by ${a.optInt("scored_by")} users, rank #${a.optString("rank")}, ")
                append("aired ${a.optJSONObject("aired")?.optString("string")}. ")
                val studios = a.optJSONArray("studios")
                if (studios != null && studios.length() > 0) append("Studio: ${studios.optJSONObject(0)?.optString("name")}. ")
                append("Synopsis: ${a.optString("synopsis").take(450)} ")
            }
        }
        val url = arr.optJSONObject(0)?.optString("url").orEmpty().ifBlank { "https://myanimelist.net/" }
        return Source("Anime · ${arr.optJSONObject(0)?.optString("title")} (MyAnimeList)", url, text.trim())
    }

    private fun books(a: Ask.Books): Source? {
        val q = if (a.byAuthor) "author=${enc(a.query)}" else "title=${enc(a.query)}"
        val docs = JSONObject(get("https://openlibrary.org/search.json?$q&limit=6&fields=title,author_name,first_publish_year,key") ?: return null)
            .optJSONArray("docs") ?: return null
        if (docs.length() == 0) return null
        val text = (0 until docs.length()).mapNotNull { docs.optJSONObject(it) }.joinToString("; ") { d ->
            "${d.optString("title")} by ${d.optJSONArray("author_name")?.optString(0) ?: "unknown"} (first published ${d.optString("first_publish_year").ifBlank { "?" }})"
        }
        return Source("Books · ${a.query} (Open Library)", "https://openlibrary.org/search?${q}", "Open Library results: $text.")
    }

    // ------------------------------------------------------------------ app plugins (fetching)

    private const val BROWSER_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"

    /** PageSpeed runs Lighthouse on Google's side: 10–40 s. */
    private val slowHttp: OkHttpClient by lazy {
        http.newBuilder().readTimeout(60, TimeUnit.SECONDS).callTimeout(62, TimeUnit.SECONDS).build()
    }

    /** HTTP code + body (body capped at [cap] chars). Code -1 when the request itself failed. */
    private fun fetchRaw(url: String, headers: Map<String, String> = emptyMap(), client: OkHttpClient = http, cap: Int = 2_000_000): Pair<Int, String?> = runCatching {
        val b = Request.Builder().url(url).header("User-Agent", headers["User-Agent"] ?: "MAGIN-X/1.3 (Android; free plugins)")
        headers.forEach { (k, v) -> if (k != "User-Agent") b.header(k, v) }
        client.newCall(b.build()).execute().use { r ->
            val src = r.body?.source()
            val body = if (src == null) null else {
                src.request(cap.toLong())
                src.buffer.readUtf8(minOf(src.buffer.size, cap.toLong()))
            }
            r.code to body
        }
    }.onFailure { Log.d("MaginX", "app plugin: ${it.message}") }.getOrElse { -1 to null }

    private fun ok(url: String, headers: Map<String, String> = emptyMap()): String? =
        fetchRaw(url, headers).let { (c, b) -> if (c in 200..299) b else null }

    private fun fmtInt(n: Long): String = "%,d".format(Locale.US, n)

    private val dropRx = Regex("(?is)<(script|style|noscript|svg|template|iframe)\\b[^>]*>.*?</\\1\\s*>")
    private val blockEnd = Regex("(?i)<br\\s*/?>|</(p|h[1-6]|li|div|tr|section|article|header|footer|nav)\\s*>")
    private val anyTag = Regex("(?s)<[^>]+>")

    private fun unescape(s: String): String = s
        .replace(Regex("&#(\\d{1,6});")) { m -> m.groupValues[1].toIntOrNull()?.let { runCatching { String(Character.toChars(it)) }.getOrNull() } ?: "" }
        .replace(Regex("&#x([0-9a-fA-F]{1,6});")) { m -> m.groupValues[1].toIntOrNull(16)?.let { runCatching { String(Character.toChars(it)) }.getOrNull() } ?: "" }
        .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    /** Readable text of an HTML page (pure; unit-tested). */
    fun htmlToText(html: String): String = unescape(
        html.take(400_000).replace(dropRx, " ").replace(blockEnd, "\n").replace(anyTag, " ")
    ).replace(Regex("[ \\t\\x0B\\f\\r]+"), " ").replace(Regex(" *\\n[ \\n]*"), "\n").trim()

    private fun htmlTitle(html: String): String =
        Regex("(?is)<title[^>]*>(.*?)</title>").find(html)?.groupValues?.get(1)?.let { unescape(it).trim().replace(Regex("\\s+"), " ") }.orEmpty()

    private fun metaContent(html: String, name: String): String? =
        Regex("(?is)<meta[^>]+(?:name|property)=[\"']$name[\"'][^>]*content=[\"']([^\"']*)").find(html)?.groupValues?.get(1)
            ?: Regex("(?is)<meta[^>]+content=[\"']([^\"']*)[\"'][^>]*(?:name|property)=[\"']$name[\"']").find(html)?.groupValues?.get(1)

    /** Removes r.jina.ai's header lines (Title:, URL Source:, Published Time:, Markdown Content:, Warning:). Pure. */
    fun stripReader(j: String): String =
        j.lines().filterNot { Regex("^\\s*(Title|URL Source|Published Time|Markdown Content|Warning):").containsMatchIn(it) }.joinToString("\n").trim()

    /** Reads one page (HTML, else the free Jina reader for JavaScript pages): research mode uses it for web pages and Reddit threads. */
    fun readPage(url: String): Source? = read(url)

    private fun read(url: String): Source? {
        val (code, html) = fetchRaw(url, mapOf("User-Agent" to BROWSER_UA, "Accept" to "text/html,application/xhtml+xml,*/*"), cap = 600_000)
        var title = ""
        var text = ""
        if (code in 200..299 && html != null) {
            title = htmlTitle(html)
            text = if (html.trimStart().startsWith("<")) htmlToText(html) else html
        }
        if (text.length < 400) {
            // JavaScript-heavy page or blocked: r.jina.ai renders it and returns plain text (free, no key).
            ok("https://r.jina.ai/$url", mapOf("Accept" to "text/plain"))?.let { j ->
                if (j.length > text.length) {
                    if (title.isBlank()) title = Regex("(?m)^Title:\\s*(.+)$").find(j)?.groupValues?.get(1)?.trim().orEmpty()
                    // The reader's own header (Title / URL Source / Markdown Content) is not page text.
                    text = stripReader(j)
                }
            }
        }
        if (text.isBlank()) return null
        val host = runCatching { java.net.URI(url).host }.getOrNull().orEmpty().removePrefix("www.")
        return Source("Page · ${title.ifBlank { host }.take(80)}", url, "Text of the page the user linked (read just now):\n" + text.take(3300))
    }

    private fun audit(url: String): Source? {
        val sb = StringBuilder()
        val t0 = System.currentTimeMillis()
        val (code, html) = fetchRaw(url, mapOf("User-Agent" to BROWSER_UA), cap = 3_000_000)
        val ms = System.currentTimeMillis() - t0
        if (html != null && code in 200..399) {
            val imgs = Regex("(?is)<img\\b[^>]*>").findAll(html).map { it.value }.toList()
            val noAlt = imgs.count { !Regex("(?i)\\balt\\s*=").containsMatchIn(it) }
            val h1 = Regex("(?i)<h1\\b").findAll(html).count()
            val desc = metaContent(html, "description")
            sb.append("Basic check from the phone: HTTP $code in ${ms} ms, HTML ${html.length / 1024} KB, ")
            sb.append(if (url.startsWith("https")) "HTTPS yes. " else "HTTPS no. ")
            sb.append("Title: \"${htmlTitle(html).take(90)}\" (${htmlTitle(html).length} chars). ")
            sb.append(if (desc.isNullOrBlank()) "Meta description: missing. " else "Meta description: ${desc.length} chars. ")
            sb.append(if (Regex("(?i)<meta[^>]+name=[\"']viewport").containsMatchIn(html)) "Mobile viewport: set. " else "Mobile viewport: missing. ")
            sb.append(if (Regex("(?i)<html[^>]+\\blang=").containsMatchIn(html)) "html lang: set. " else "html lang: missing. ")
            sb.append("H1 tags: $h1. Images: ${imgs.size}, without alt text: $noAlt. ")
            sb.append(if (metaContent(html, "og:image").isNullOrBlank()) "Open Graph image: missing. " else "Open Graph image: set. ")
        } else if (code > 0) sb.append("The site answered HTTP $code. ")
        else sb.append("The site did not respond from the phone. ")

        val psi = fetchRaw(
            "https://www.googleapis.com/pagespeedonline/v5/runPagespeed?url=${enc(url)}&strategy=mobile" +
                "&category=PERFORMANCE&category=ACCESSIBILITY&category=SEO&category=BEST_PRACTICES",
            client = slowHttp, cap = 8_000_000
        ).second
        val lh = psi?.let { runCatching { JSONObject(it).optJSONObject("lighthouseResult") }.getOrNull() }
        if (lh != null) {
            val cats = lh.optJSONObject("categories")
            val audits = lh.optJSONObject("audits")
            sb.append("Google Lighthouse (mobile) scores out of 100: ")
            listOf("performance" to "Performance", "accessibility" to "Accessibility", "best-practices" to "Best practices", "seo" to "SEO").forEach { (k, n) ->
                val s = cats?.optJSONObject(k)?.optDouble("score", Double.NaN) ?: Double.NaN
                if (!s.isNaN()) sb.append("$n ${(s * 100).toInt()}, ")
            }
            sb.append("Metrics: ")
            listOf("first-contentful-paint" to "FCP", "largest-contentful-paint" to "LCP", "total-blocking-time" to "TBT", "cumulative-layout-shift" to "CLS", "speed-index" to "Speed index").forEach { (k, n) ->
                audits?.optJSONObject(k)?.optString("displayValue")?.takeIf { it.isNotBlank() }?.let { sb.append("$n $it, ") }
            }
            if (audits != null) {
                val fails = audits.keys().asSequence().mapNotNull { audits.optJSONObject(it) }
                    .filter { a -> a.optString("scoreDisplayMode") in setOf("binary", "numeric", "metricSavings") && !a.isNull("score") && a.optDouble("score", 1.0) < 0.9 }
                    .sortedBy { it.optDouble("score", 1.0) }
                    .take(10).map { a -> a.optString("title") + (a.optString("displayValue").takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") }.toList()
                if (fails.isNotEmpty()) sb.append("Top failing checks: ").append(fails.joinToString("; ")).append('.')
            }
        } else sb.append("Google PageSpeed was busy, so judge from the basic check only.")
        return Source("Website audit · ${runCatching { java.net.URI(url).host }.getOrNull() ?: url}", "https://pagespeed.web.dev/analysis?url=${enc(url)}", sb.toString())
    }

    private fun repo(owner: String, name: String): Source? {
        val h = mapOf("Accept" to "application/vnd.github+json") + com.absolute.maginx.plugins.GitHubAccess.authHeader()
        val base = "https://api.github.com/repos/$owner/$name"
        val r = JSONObject(ok(base, h) ?: return null)
        val branch = r.optString("default_branch").ifBlank { "main" }
        val sb = StringBuilder()
        sb.append("GitHub repo ${r.optString("full_name")}: ${r.optString("description").takeIf { it != "null" }.orEmpty()} ")
        sb.append("Stars ${fmtInt(r.optLong("stargazers_count"))}, forks ${fmtInt(r.optLong("forks_count"))}, open issues+PRs ${fmtInt(r.optLong("open_issues_count"))}. ")
        sb.append("Main language ${r.optString("language").takeIf { it != "null" } ?: "n/a"}, license ${r.optJSONObject("license")?.optString("spdx_id") ?: "none"}, ")
        sb.append("default branch $branch, last push ${r.optString("pushed_at").take(10)}, created ${r.optString("created_at").take(10)}")
        if (r.optBoolean("archived")) sb.append(", ARCHIVED")
        sb.append(". ")
        r.optJSONArray("topics")?.let { tp -> if (tp.length() > 0) sb.append("Topics: ").append((0 until tp.length()).joinToString(", ") { tp.optString(it) }).append(". ") }
        ok("$base/languages", h)?.let { l ->
            val o = JSONObject(l)
            val total = o.keys().asSequence().sumOf { o.optLong(it) }.coerceAtLeast(1)
            sb.append("Languages: ").append(o.keys().asSequence().take(6).joinToString(", ") { "$it ${o.optLong(it) * 100 / total}%" }).append(". ")
        }
        ok("$base/releases/latest", h)?.let { rel ->
            val o = JSONObject(rel)
            sb.append("Latest release ${o.optString("tag_name")} on ${o.optString("published_at").take(10)}. ")
        }
        ok("$base/git/trees/${enc(branch)}?recursive=1", h)?.let { tr ->
            val arr = JSONObject(tr).optJSONArray("tree") ?: JSONArray()
            val skip = Regex("(^|/)(node_modules|\\.git|vendor|dist|build|\\.idea|\\.gradle|__pycache__|\\.next|target)(/|$)")
            val paths = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                .filter { !skip.containsMatchIn(it.optString("path")) && it.optString("path").count { c -> c == '/' } <= 2 }
                .map { if (it.optString("type") == "tree") it.optString("path") + "/" else it.optString("path") }
            val top = paths.filter { !it.trimEnd('/').contains('/') }
            sb.append("Top level: ").append(top.take(60).joinToString(", ")).append(". ")
            sb.append("Deeper files (for an architecture diagram): ").append(paths.filter { it.trimEnd('/').contains('/') }.take(160).joinToString(", "))
        }
        return Source("GitHub · ${r.optString("full_name")}", r.optString("html_url").ifBlank { "https://github.com/$owner/$name" }, sb.toString())
    }

    private fun shorten(url: String): Source? {
        val o = JSONObject(ok("https://is.gd/create.php?format=json&url=${enc(url)}") ?: return null)
        val s = o.optString("shorturl")
        if (s.isBlank()) return null
        return Source("Short link · is.gd", s, "Short link created just now with is.gd: $s → $url. It is permanent and public; anyone with it can open the page.")
    }

    private fun domain(d: String): Source? {
        val (code, body) = fetchRaw("https://rdap.org/domain/${enc(d)}", mapOf("Accept" to "application/rdap+json"))
        if (code == 404) return Source(
            "Domain · $d (RDAP)", "https://rdap.org/domain/$d",
            "RDAP lookup for $d found no registration. It is probably unregistered and available, unless its extension has no RDAP service; confirm at a registrar before buying."
        )
        if (code !in 200..299 || body == null) return null
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val sb = StringBuilder("Live registry (RDAP) record for $d: registered (not available). ")
        o.optJSONArray("events")?.let { ev ->
            for (i in 0 until ev.length()) ev.optJSONObject(i)?.let { e -> sb.append("${e.optString("eventAction")}: ${e.optString("eventDate").take(10)}. ") }
        }
        o.optJSONArray("entities")?.let { en ->
            for (i in 0 until en.length()) {
                val e = en.optJSONObject(i) ?: continue
                val roles = e.optJSONArray("roles")?.let { r -> (0 until r.length()).map { r.optString(it) } }.orEmpty()
                if ("registrar" !in roles) continue
                val items = e.optJSONArray("vcardArray")?.optJSONArray(1) ?: continue
                for (j in 0 until items.length()) {
                    val item = items.optJSONArray(j) ?: continue
                    if (item.optString(0) == "fn") sb.append("Registrar: ${item.optString(3)}. ")
                }
            }
        }
        o.optJSONArray("status")?.let { s -> sb.append("Status: ").append((0 until s.length()).joinToString(", ") { s.optString(it) }).append(". ") }
        o.optJSONArray("nameservers")?.let { ns -> sb.append("Nameservers: ").append((0 until minOf(4, ns.length())).joinToString(", ") { ns.optJSONObject(it)?.optString("ldhName").orEmpty().lowercase(Locale.ROOT) }).append('.') }
        return Source("Domain · $d (RDAP)", "https://rdap.org/domain/$d", sb.toString())
    }

    private fun minecraft(a: Ask.Mc): Source? {
        val o = JSONObject(ok("https://api.mcsrvstat.us/${if (a.bedrock) "bedrock/" else ""}3/${a.host}") ?: return null)
        val sb = StringBuilder()
        if (!o.optBoolean("online")) {
            sb.append("Minecraft ${if (a.bedrock) "Bedrock" else "Java"} server ${a.host} is OFFLINE or unreachable right now (checked by mcsrvstat.us).")
        } else {
            val p = o.optJSONObject("players")
            sb.append("Minecraft server ${a.host} is ONLINE (${o.optString("ip")}:${o.optInt("port")}). ")
            sb.append("Players ${p?.optInt("online") ?: 0}/${p?.optInt("max") ?: 0}. Version ${o.optString("version")}")
            o.optString("software").takeIf { it.isNotBlank() }?.let { sb.append(", software $it") }
            sb.append(". ")
            o.optJSONObject("motd")?.optJSONArray("clean")?.let { m -> sb.append("MOTD: ").append((0 until m.length()).joinToString(" / ") { m.optString(it).trim() }).append(". ") }
            p?.optJSONArray("list")?.let { l -> if (l.length() > 0) sb.append("Some players online: ").append((0 until minOf(12, l.length())).joinToString(", ") { l.optJSONObject(it)?.optString("name").orEmpty() }).append('.') }
        }
        return Source("Minecraft server · ${a.host}", "https://mcsrvstat.us/server/${a.host}", sb.toString())
    }

    private fun status(a: Ask.Status): Source? {
        val o = JSONObject(ok("https://${a.base}/api/v2/summary.json") ?: return null)
        val sb = StringBuilder("Official status page of ${a.service}, live: ${o.optJSONObject("status")?.optString("description") ?: "unknown"}. ")
        o.optJSONArray("components")?.let { c ->
            val bad = (0 until c.length()).mapNotNull { c.optJSONObject(it) }.filter { it.optString("status") != "operational" && !it.optBoolean("group") }
            sb.append(if (bad.isEmpty()) "All components operational. " else "Affected: " + bad.take(8).joinToString("; ") { "${it.optString("name")} (${it.optString("status").replace('_', ' ')})" } + ". ")
        }
        o.optJSONArray("incidents")?.let { inc ->
            for (i in 0 until minOf(3, inc.length())) {
                val x = inc.optJSONObject(i) ?: continue
                sb.append("Incident: ${x.optString("name")} [${x.optString("status")}, ${x.optString("impact")}], updated ${x.optString("updated_at").take(16).replace('T', ' ')}. ")
                x.optJSONArray("incident_updates")?.optJSONObject(0)?.optString("body")?.let { sb.append(it.take(240)).append(' ') }
            }
        }
        return Source("Status · ${a.service}", "https://${a.base}", sb.toString().trim())
    }

    private fun appStore(name: String): Source? {
        val arr = JSONObject(ok("https://itunes.apple.com/search?entity=software&limit=3&country=us&term=${enc(name)}") ?: return null).optJSONArray("results") ?: return null
        if (arr.length() == 0) return null
        val text = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.joinToString(" | ") { a ->
            "${a.optString("trackName")} by ${a.optString("sellerName")}: rating ${"%.1f".format(Locale.US, a.optDouble("averageUserRating", 0.0))}/5 from " +
                "${fmtInt(a.optLong("userRatingCount"))} ratings, ${a.optString("formattedPrice")}, version ${a.optString("version")} " +
                "(updated ${a.optString("currentVersionReleaseDate").take(10)}), ${a.optLong("fileSizeBytes") / 1_048_576} MB, " +
                "${a.optString("primaryGenreName")}, age ${a.optString("contentAdvisoryRating")}. " + a.optString("description").take(200).replace('\n', ' ')
        }
        return Source("App Store · $name", arr.optJSONObject(0)?.optString("trackViewUrl").orEmpty().ifBlank { "https://apps.apple.com/" },
            "Apple App Store (US) data, live: $text. Google Play has no public API, so Android numbers may differ.")
    }

    private fun icons(a: Ask.Icons): Source? {
        val o = JSONObject(ok("https://api.iconify.design/search?limit=16&query=${enc(a.query)}" + (if (a.prefix.isNotBlank()) "&prefix=${a.prefix}" else "")) ?: return null)
        val list = o.optJSONArray("icons") ?: return null
        if (list.length() == 0) return null
        val names = (0 until list.length()).map { list.optString(it) }
        val first = names.first()
        return Source(
            "Icons · ${a.query} (Iconify)", "https://icon-sets.iconify.design/?query=${enc(a.query)}",
            "Open-source icons matching \"${a.query}\": ${names.joinToString(", ")}. " +
                "SVG download: https://api.iconify.design/${first.replace(':', '/')}.svg . Web: <iconify-icon icon=\"$first\"></iconify-icon>; " +
                "React: <Icon icon=\"$first\" /> from @iconify/react; Android: download the SVG and import it as a Vector Asset."
        )
    }

    private fun sports(team: String): Source? {
        val k = "https://www.thesportsdb.com/api/v1/json/123"
        val t = JSONObject(ok("$k/searchteams.php?t=${enc(team)}") ?: return null).optJSONArray("teams")?.optJSONObject(0) ?: return null
        val id = t.optString("idTeam")
        fun events(path: String, key: String): String = runCatching {
            val arr = JSONObject(ok("$k/$path?id=$id") ?: return@runCatching "").optJSONArray(key) ?: return@runCatching ""
            (0 until minOf(3, arr.length())).mapNotNull { arr.optJSONObject(it) }.joinToString("; ") { e ->
                val score = if (e.optString("intHomeScore").let { it.isNotBlank() && it != "null" }) " ${e.optString("intHomeScore")}–${e.optString("intAwayScore")}" else ""
                "${e.optString("strEvent")}$score (${e.optString("dateEvent")}, ${e.optString("strLeague")})"
            }
        }.getOrDefault("")
        val last = events("eventslast.php", "results")
        val next = events("eventsnext.php", "events")
        val text = "${t.optString("strTeam")} (${t.optString("strSport")}, ${t.optString("strLeague")}, ${t.optString("strCountry")}), stadium ${t.optString("strStadium")}, founded ${t.optString("intFormedYear")}. " +
            (if (last.isNotBlank()) "Recent results: $last. " else "") + (if (next.isNotBlank()) "Upcoming: $next. " else "") +
            "Data from TheSportsDB's free tier can lag; check the league site for live scores."
        return Source("Sports · ${t.optString("strTeam")} (TheSportsDB)", "https://www.thesportsdb.com/team/$id", text)
    }

    private fun models(image: Boolean): Source? {
        val arr = JSONArray(ok("https://huggingface.co/api/models?sort=trendingScore&direction=-1&limit=12" + (if (image) "&pipeline_tag=text-to-image" else "")) ?: return null)
        if (arr.length() == 0) return null
        val text = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.joinToString("; ") { m ->
            "${m.optString("id")} (${m.optString("pipeline_tag").ifBlank { "model" }}, ${fmtInt(m.optLong("likes"))} likes, ${fmtInt(m.optLong("downloads"))} downloads, created ${m.optString("createdAt").take(10)})"
        }
        return Source("Trending models (Hugging Face)", "https://huggingface.co/models?sort=trending", "Trending on Hugging Face right now: $text.")
    }
}
