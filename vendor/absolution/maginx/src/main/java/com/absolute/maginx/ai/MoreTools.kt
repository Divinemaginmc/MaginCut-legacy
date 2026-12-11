package com.absolute.maginx.ai

import android.util.Log
import com.absolute.maginx.data.Source
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Wave 2 of the free, keyless plugins (the owner's "100 integrations" list, 4 Dec): games and fun, music / TV / anime,
 * learning and science, writing tools, world and places, food and fitness, faith, and more developer tools.
 * Same contract as [LiveTools]: [detect] is pure and unit-tested, [fetch] returns a [Source] the model cites as [n].
 * Plugins that only build an image link (QR codes, charts, avatars) need no network at all.
 * Every service is checked from CI by tools/maginx_probe.py ("more plugins" annotation). See docs/MAGINX_INTEGRATIONS.md.
 */
object MoreTools {

    private const val GAMES = "Games & fun"
    private const val MEDIA = "Music, TV & anime"
    private const val LEARN = "Learning & science"
    private const val WRITE = "Writing tools"
    private const val WORLD = "World & places"
    private const val FOOD = "Food & fitness"
    private const val FAITH = "Faith"
    private const val DEV = "Developer tools"
    private const val LIVE = "Live data"

    val plugs: List<LiveTools.Plug> = listOf(
        LiveTools.Plug("pokemon", "Pokédex", "PokéAPI", "Types, abilities, base stats, evolutions and official art of any Pokémon.", "🐾", "Pokemon Gengar", GAMES),
        LiveTools.Plug("trivia", "Trivia quiz", "Open Trivia DB", "Real multiple-choice quiz questions on anime, games, science, history and more.", "❓", "Quiz me on anime trivia", GAMES),
        LiveTools.Plug("jokes", "Jokes", "JokeAPI", "Clean jokes, puns and programming jokes on demand.", "😂", "Tell me a programming joke", GAMES),
        LiveTools.Plug("quotes", "Quotes", "ZenQuotes", "Inspirational and motivational quotes with their real authors.", "💬", "Motivational quote", GAMES),
        LiveTools.Plug("freegames", "Free games", "GamerPower · FreeToGame", "Games that are free to claim right now on Steam, Epic, GOG and consoles, plus the best free-to-play games.", "🎁", "Free games on Epic right now", GAMES),
        LiveTools.Plug("gamedeals", "Game deals", "CheapShark", "Cheapest current price of a PC game across Steam, Epic, GOG, Humble and more.", "🏷️", "Cheapest price for Elden Ring on PC", GAMES),
        LiveTools.Plug("chess", "Chess", "Lichess · Chess.com", "Today's chess puzzle and any player's ratings.", "♟️", "Daily chess puzzle", GAMES),
        LiveTools.Plug("dnd", "D&D 5e", "D&D 5e API", "Spells, monsters, classes and rules from the D&D 5e SRD.", "🐉", "D&D spell fireball", GAMES),
        LiveTools.Plug("memes", "Meme maker", "Memegen", "Turns your idea into a real captioned meme image (Drake, Distracted Boyfriend, Change My Mind and 150+ more).", "🖼️", "Make a meme about Monday mornings", GAMES),
        LiveTools.Plug("anilist", "Anime charts", "AniList", "What's trending, airing this season, top rated or coming soon in anime.", "📺", "Trending anime this season", MEDIA),
        LiveTools.Plug("tv", "TV shows", "TVMaze", "Next and last episode, schedule, network and rating of any TV series.", "🎬", "When is the next episode of The Boys?", MEDIA),
        LiveTools.Plug("music", "Music", "iTunes", "Who sings a song, an artist's songs and latest albums, with 30-second previews and cover art.", "🎵", "Latest album by Taylor Swift", MEDIA),
        LiveTools.Plug("video", "Video links", "YouTube · noembed", "Paste a YouTube, TikTok, Vimeo or SoundCloud link: MAGIN X gets its title, channel and thumbnail.", "▶️", "What is this? https://www.youtube.com/watch?v=dQw4w9WgXcQ", MEDIA),
        LiveTools.Plug("ebooks", "Free e-books", "Project Gutenberg", "70,000+ classic books you can read or download free (public domain).", "📕", "Free ebook of Pride and Prejudice", LEARN),
        LiveTools.Plug("arxiv", "Research papers", "arXiv", "The latest scientific and AI papers on any topic, with abstracts and PDF links.", "🔬", "Research papers on large language models", LEARN),
        LiveTools.Plug("doi", "Citations", "Crossref", "Paste a DOI to get the paper's title, authors, journal and a ready citation.", "📎", "Cite 10.1038/nature14539", LEARN),
        LiveTools.Plug("apod", "Space picture of the day", "NASA APOD", "NASA's Astronomy Picture of the Day with the scientist's explanation.", "🌌", "Astronomy picture of the day", LEARN),
        LiveTools.Plug("launches", "Rocket launches", "Launch Library 2", "Upcoming and recent SpaceX, NASA, ISRO, JAXA and other rocket launches.", "🚀", "Next SpaceX launch", LEARN),
        LiveTools.Plug("math", "Exact calculator", "math.js", "Exact answers for calculations, unit conversions, derivatives and algebra simplification.", "🧮", "Calculate 2^64 / 7", LEARN),
        LiveTools.Plug("grammar", "Grammar check", "LanguageTool", "Finds grammar, spelling and style mistakes in 30+ languages.", "✍️", "Check grammar: me and him goes to the store yesterday", WRITE),
        LiveTools.Plug("translate", "Translator", "MyMemory", "A second, human-memory translation to compare with MAGIN X's own.", "🈯", "Translate good morning everyone to Japanese", WRITE),
        LiveTools.Plug("rhymes", "Rhymes & synonyms", "Datamuse", "Rhymes (for raps and roasts), synonyms, opposites and words that mean something.", "🎤", "Words that rhyme with fire", WRITE),
        LiveTools.Plug("country", "Countries", "world-countries · World Bank", "Capital, population, languages, currency, calling code and flag of any country (works offline).", "🗺️", "Capital of Japan", WORLD),
        LiveTools.Plug("time", "World clock & sun", "Open-Meteo", "Local time anywhere, plus sunrise, sunset and golden hour.", "🕐", "What time is it in Tokyo?", WORLD),
        LiveTools.Plug("earthquakes", "Earthquakes", "USGS", "Recent earthquakes worldwide or near a place, with magnitude and tsunami flags.", "🌋", "Recent earthquakes in Japan", WORLD),
        LiveTools.Plug("places", "Places", "OpenStreetMap", "Address and coordinates of any place, with a map link.", "📍", "Coordinates of the Eiffel Tower", WORLD),
        LiveTools.Plug("route", "Distance & route", "OSRM · OpenStreetMap", "Driving distance and time between two places, plus the straight-line distance.", "🛣️", "Distance from Osaka to Tokyo", WORLD),
        LiveTools.Plug("recipes", "Recipes", "TheMealDB · TheCocktailDB", "Real recipes with ingredients, steps and photos; drinks too.", "🍳", "Recipe for chicken teriyaki", FOOD),
        LiveTools.Plug("foodfacts", "Nutrition facts", "Open Food Facts", "Calories, sugar, protein, allergens and Nutri-Score of food products or a barcode.", "🥫", "Calories in Nutella", FOOD),
        LiveTools.Plug("workout", "Workouts", "wger", "Exercises for every muscle group from an open exercise database.", "🏋️", "Exercises for chest", FOOD),
        LiveTools.Plug("quran", "Quran", "Al Quran Cloud", "Any ayah in Arabic with the Sahih International translation.", "📗", "Quran 2:255", FAITH),
        LiveTools.Plug("bible", "Bible", "bible-api.com", "Any Bible verse (World English Bible, public domain).", "📘", "John 3:16", FAITH),
        LiveTools.Plug("prayer", "Prayer times", "Aladhan", "Today's prayer times for any city, plus the Hijri date.", "🕌", "Prayer times in Istanbul", FAITH),
        LiveTools.Plug("dns", "DNS lookup", "Cloudflare DNS", "A, AAAA, MX, NS, TXT and CNAME records of any domain.", "🧭", "DNS records for github.com", DEV),
        LiveTools.Plug("ipinfo", "IP lookup", "GeoJS · Shodan InternetDB", "Where an IP address is, who runs it and its open ports; or your own public IP.", "🛰️", "What's my IP?", DEV),
        LiveTools.Plug("qr", "QR codes", "QRServer", "Turns any link or text into a QR code image right in the chat.", "🔳", "Make a QR code for https://absolution-app.vercel.app", DEV),
        LiveTools.Plug("chart", "Charts", "QuickChart", "Draws bar, line and pie charts from your numbers right in the chat.", "📊", "Make a bar chart of sales: Jan 10, Feb 14, Mar 9", DEV),
        LiveTools.Plug("avatars", "Avatars", "DiceBear · RoboHash", "Unique avatars and profile pictures generated from any name.", "🧑‍🎨", "Make an avatar for Magin", DEV),
        LiveTools.Plug("btcfees", "Bitcoin network", "mempool.space", "Live Bitcoin fee rates (sat/vB), block height and mempool size.", "⛓️", "Bitcoin fees right now", LIVE)
    )

    private fun x(id: String, a: String = "", b: String = ""): LiveTools.Ask = LiveTools.Ask.Extra(id, a, b)
    private fun rx(p: String): Regex = Regex(p, RegexOption.IGNORE_CASE)
    private fun rxs(p: String): Regex = Regex(p, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    // ------------------------------------------------------------------ detection (pure)

    private const val TITLE = """[\p{L}\d][\p{L}\d &'.:!+,-]{1,50}?"""
    private const val PLACE = """[\p{L}][\p{L} .'-]{1,40}?"""
    private const val END = """\s*[?.!]*\s*$"""

    private val junkStart = setOf("my", "your", "our", "his", "her", "their", "it", "this", "that", "these", "those", "me", "you", "him", "them", "us", "we", "i", "he", "she", "they", "someone", "something")

    /** Trimmed text, or null when it is empty, too short or obviously not a name ("it", "my homework"). */
    private fun name(raw: String?, min: Int = 2): String? {
        val s = raw?.trim()?.trim('"', '“', '”', '\'', '?', '.', '!', ',', ':')?.replace(Regex("\\s+"), " ")?.trim() ?: return null
        if (s.length < min) return null
        val first = s.substringBefore(' ').lowercase(Locale.ROOT)
        if (first in junkStart) return null
        return s
    }

    // games & fun
    private val pokeA = rx("""\bpok[eé](?:mon|dex)\s+(?:named\s+|called\s+|entry\s+(?:for\s+)?|stats\s+(?:for|of)\s+)?([a-z][a-z'.-]{2,20})\b""")
    private val pokeB = rx("""\b([a-z][a-z'.-]{2,20})\s+(?:pok[eé]mon|pok[eé]dex)\b""")
    private val pokeStop = setOf(
        "the", "and", "for", "with", "like", "that", "which", "what", "who", "from", "about", "are", "was", "best", "worst", "strongest",
        "weakest", "cutest", "cute", "cool", "rare", "favorite", "favourite", "every", "all", "any", "some", "new", "first", "legendary",
        "mythical", "shiny", "starter", "starters", "type", "types", "team", "teams", "game", "games", "card", "cards", "names", "name",
        "list", "tier", "anime", "show", "series", "movie", "movies", "season", "episode", "stats", "evolution", "evolutions", "region",
        "gym", "league", "trainer", "trainers", "center", "journey", "unite", "legends", "scarlet", "violet", "sword", "shield", "emerald",
        "ruby", "sapphire", "diamond", "pearl", "platinum", "crystal", "gold", "silver", "red", "blue", "yellow", "black", "white", "sun",
        "moon", "fire", "water", "grass", "electric", "psychic", "ice", "rock", "ground", "flying", "bug", "poison", "fighting", "normal",
        "steel", "fairy", "dark", "ghost", "dragon", "fan", "fans", "tcg", "home", "sleep", "master", "masters", "world", "battle",
        "battles", "fusion", "your", "my", "this", "his", "her", "own", "real", "fake", "favourite", "one", "two", "three", "how", "many",
        "most", "other", "more", "than", "into", "can", "does", "did", "get", "got", "play", "playing", "catch", "caught", "draw", "make"
    )
    private val triviaRx = rx("""\b(?:quiz\s+me|trivia(?:\s+(?:questions?|quiz|game|night|time))?|test\s+my\s+knowledge|give\s+me\s+(?:a\s+|some\s+)?quiz(?:zes)?|pop\s+quiz)\b""")
    private val triviaCats = listOf(
        "anime" to "31", "manga" to "31", "video game" to "15", "gaming" to "15", "games" to "15", "science" to "17", "nature" to "17",
        "computer" to "18", "programming" to "18", "tech" to "18", "math" to "19", "mytholog" to "20", "sport" to "21", "football" to "21",
        "geograph" to "22", "history" to "23", "politic" to "24", "art" to "25", "celebrit" to "26", "animal" to "27", "vehicle" to "28",
        "car" to "28", "comic" to "29", "gadget" to "30", "cartoon" to "32", "movie" to "11", "film" to "11", "music" to "12", "tv" to "14",
        "television" to "14", "book" to "10", "literature" to "10", "general" to "9"
    )
    private val jokeRx = rx(
        """\b(?:tell|give|send|share)\s+(?:me\s+|us\s+)?(?:a|an|another|some|one|\d+)\s+(?:(?:good|funny|bad|dad|short|clean|nerdy|programming|coding|christmas|spooky|halloween|corny)\s+)?jokes?(?:\s+about\s+([\p{L}][\p{L} ]{1,30}))?|\b(?:dad|programming|coding|nerd|nerdy|corny)\s+jokes?\b|\bjokes?\s+about\s+([\p{L}][\p{L} ]{1,30})"""
    )
    private val quoteRx = rx("""\b(?:quote\s+of\s+the\s+day|(?:inspirational|motivational|inspiring|daily|wise|deep|stoic|positive)\s+quotes?|(?:give|send|tell|share)\s+me\s+(?:a\s+|some\s+)?quotes?)\b""")
    private val quoteBy = rx("""\bquotes?\s+(?:by|from)\s+\p{L}""")
    private val giveRx = rx("""\b(?:free\s+games?|game\s+giveaways?|giveaways?|free\s+(?:dlc|loot)|free\s+on\s+(?:steam|epic|gog|prime\s+gaming))\b""")
    private val giveCtx = rx("""\b(?:steam|epic|gog|giveaways?|right\s+now|today|this\s+week|claim|currently|ps[45]|playstation|xbox|switch|android|ios|pc|loot|dlc|itch)\b""")
    private val f2pRx = rx("""\b(?:free[- ]to[- ]play|f2p)\s+(?:[\p{L}-]+\s+){0,3}games?\b|\b(?:best|good|top)\s+free\s+(?:[\p{L}-]+\s+){0,2}games?\b""")
    private val f2pCats = listOf(
        "battle royale" to "battle-royale", "open world" to "open-world", "sci-fi" to "sci-fi", "shooter" to "shooter", "fps" to "shooter",
        "mmorpg" to "mmorpg", "moba" to "moba", "strategy" to "strategy", "racing" to "racing", "sports" to "sports", "card" to "card",
        "fighting" to "fighting", "anime" to "anime", "survival" to "survival", "fantasy" to "fantasy", "zombie" to "zombie",
        "horror" to "horror", "pvp" to "pvp", "action" to "action", "mmo" to "mmo", "social" to "social"
    )
    private val givePlatforms = listOf(
        "epic" to "epic-games-store", "steam" to "steam", "gog" to "gog", "playstation" to "ps4.ps5", "ps5" to "ps5", "ps4" to "ps4",
        "xbox" to "xbox-one.xbox-series-xs", "switch" to "switch", "android" to "android", "iphone" to "ios", "ios" to "ios", "itch" to "itchio"
    )
    private val dealA = rx("""\b(?:deals?|discounts?|sales?|cheapest(?:\s+price)?|lowest\s+price|best\s+price|price)\s+(?:for|on|of)\s+(?:the\s+game\s+)?["“]?($TITLE)["”]?(?:\s+(?:on|for|in)\s+(?:steam|pc|epic|gog|humble))?(?:\s+(?:right\s+now|today))?$END""")
    private val dealB = rx("""\bis\s+["“]?($TITLE)["”]?\s+on\s+sale\b""")
    private val dealCtx = rx("""\b(?:steam|pc|game|games|epic|gog|humble|gaming)\b""")
    private val chessPuzzle = rx("""\b(?:chess|lichess)\s+(?:puzzles?|problems?|tactics?)\b|\b(?:daily|today'?s)\s+chess\s+puzzle\b|\bpuzzle\s+of\s+the\s+day\b""")
    private val chessCtx = rx("""\b(?:chess|lichess)\b""")
    private val lichessUser = rx("""\blichess\s+(?:user|player|profile|account|rating|ratings|stats)\s+(?:of\s+|for\s+)?@?([A-Za-z0-9_-]{2,30})\b""")
    private val chesscomUser = rx("""\bchess\.com\s+(?:user|player|profile|account|rating|ratings|stats)\s+(?:of\s+|for\s+)?@?([A-Za-z0-9_-]{2,30})\b""")
    private val chessUserB = rx("""@?([A-Za-z0-9_-]{2,30})(?:'s)?\s+(lichess|chess\.com)\s+(?:rating|ratings|stats|profile)\b""")
    private val dndCtx = rx("""(?:\bd&d|\bdnd\b|\b5e\b|\bdungeons\s*(?:&|and)\s*dragons\b)""")
    private val dndA = rx("""\b(spell|monster|creature|class|race|condition|magic\s+item|stat\s*block)\s+(?:called\s+|named\s+)?["“]?([\p{L}][\p{L}' -]{1,30}?)["”]?(?=\s*(?:[?.!,]|$|\s+(?:in|for|from|d&d|dnd|5e|stats?|stat\s*block)\b))""")
    private val dndB = rx("""\b([\p{L}][\p{L}' -]{1,40}?)\s+(spell|monster|stat\s*block|statblock)\b""")
    private val dndStop = setOf("what", "does", "do", "is", "the", "a", "an", "how", "tell", "me", "about", "explain", "dnd", "d&d", "5e", "show", "give", "stats", "for", "of", "in", "info", "on", "describe", "use", "cast", "can", "i", "my", "level")
    private val memeRx = rx(
        """\b(?:make|create|generate|give\s+me|send|do|write)\s+(?:me\s+|us\s+)?(?:a|an|some|another|\d+)?\s*(?:(?:funny|savage|dank|roast|quick|good)\s+)?memes?\b|\bmeme\s+(?:templates?|formats?|ideas?|generator)\b|\b(?:turn|make)\s+(?:this|that|it)\s+(?:into\s+)?a\s+meme\b"""
    )

    // music, TV & anime
    private val aniTrend = rx("""\b(trending|popular|top|best|new|airing|seasonal|upcoming|current|top[- ]rated)\s+animes?\b|\bthis\s+season'?s?\s+anime\b|\banime\s+(?:this|of\s+the)\s+season\b|\banime\s+(?:airing|out)\s+(?:now|right\s+now|this\s+week)\b""")
    private val tvA = rx("""\b(?:next|new|latest|last|upcoming)\s+episode\s+(?:of|for)\s+["“]?($TITLE)["”]?(?:\s+season\s+\d+)?$END""")
    private val tvB = rx("""\bwhen\s+(?:does|do|is|will|did)\s+(?:the\s+(?:new|next)\s+season\s+of\s+)?["“]?($TITLE)["”]?\s+(?:season\s+\d+\s+)?(?:come\s+out|come\s+back|coming\s+out|coming\s+back|return|air|release|premiere|drop)""")
    private val tvC = rx("""\b(?:tv\s+show|tv\s+series|show|series)\s+(?:called|named|titled)\s+["“]?($TITLE)["”]?$END""")
    private val tvD = rx("""\b(?:cast|episodes|seasons|schedule)\s+of\s+(?:the\s+)?(?:tv\s+)?(?:show|series)\s+["“]?($TITLE)["”]?$END""")
    private val musicA = rx("""\bwho\s+(?:sings|sang|performs|performed)\s+(?:the\s+song\s+)?["“]?($TITLE)["”]?$END""")
    private val musicB = rx("""\b(?:who\s+(?:made|wrote|produced)\s+the\s+song|song\s+(?:called|named|titled))\s+["“]?($TITLE)["”]?$END""")
    private val musicC = rx("""\b(?:(latest|new|newest|last|recent)\s+)?(songs?|albums?|singles?|music|discography|tracks?)\s+(?:by|from)\s+["“]?($TITLE)["”]?$END""")
    private val anyUrl = rx("""https?://[^\s<>"'`)\]]+""")
    private val videoHost = rx("""^https?://(?:[a-z0-9-]+\.)*(?:youtube\.com|youtu\.be|vimeo\.com|tiktok\.com|soundcloud\.com|dailymotion\.com|twitch\.tv|open\.spotify\.com)/""")

    // learning & science
    private val bookFreeA = rx("""\b(?:free\s+(?:e-?books?|books?|pdf|epub|copy|kindle\s+books?)|project\s+gutenberg|gutenberg|public[- ]domain\s+(?:books?|e-?books?|novels?|copy))(?:\s+(?:of|by|for|called|titled|about|from))?\s*["“]?([\p{L}\d][\p{L}\d &'.:,!-]{1,60}?)?["”]?$END""")
    private val bookFreeB = rx("""\bread\s+["“]?($TITLE)["”]?\s+(?:for\s+free|free\s+online|online\s+(?:for\s+)?free)\b""")
    private val arxA = rx("""\b(?:arxiv|research\s+papers?|scientific\s+papers?|academic\s+papers?|scholarly\s+articles?|latest\s+research)\s+(?:on|about|for|in|regarding)?\s*["“]?([\p{L}\d][\p{L}\d &'.:,+/-]{2,80}?)["”]?$END""")
    private val arxB = rx("""\b(?:find|search|show|list|latest|recent|new|top|best)\s+(?:me\s+)?(?:some\s+)?papers?\s+(?:on|about)\s+["“]?([\p{L}\d][\p{L}\d &'.:,+/-]{2,80}?)["”]?$END""")
    private val arxId = rx("""arxiv(?:\.org/(?:abs|pdf)/|:\s?|\s+)(\d{4}\.\d{4,5})""")
    private val doiRx = Regex("""\b(10\.\d{4,9}/[^\s"<>]+)""")
    private val apodRx = rx("""\b(?:astronomy\s+picture\s+of\s+the\s+day|apod|nasa(?:'s)?\s+(?:picture|image|photo)(?:\s+of\s+the\s+day)?|space\s+(?:picture|photo|image)\s+of\s+the\s+day)\b""")
    private val launchRx = rx("""\b(?:next|upcoming|latest|recent|last|previous|today'?s)\s+(?:(?:spacex|nasa|isro|esa|jaxa|starship|falcon\s*9?|rocket|space|blue\s+origin|rocket\s+lab|artemis|ula)\s+)*launch(?:es)?\b|\b(?:spacex|starship|falcon\s*9|rocket|artemis|blue\s+origin|rocket\s+lab|isro|jaxa)\s+launch(?:es)?\b|\bwhen\s+is\s+the\s+next\s+(?:spacex|starship|falcon|rocket|nasa|space)\b""")
    private val spaceCtx = rx("""\b(?:spacex|nasa|isro|esa|jaxa|starship|falcon|rocket|rockets|space|blue\s+origin|artemis|ula|orbit|satellite)\b""")
    private val prevRx = rx("""\b(?:last|latest|recent|previous)\b""")

    // math
    private val mathLead = rx("""^(?:what(?:'s|\s+is)|whats|calculate|calc|compute|evaluate|solve|how\s+much\s+is)\s+""")
    private val mathExpr = rx("""^(?:[\d\s.+\-*/^()%!]|sqrt|cbrt|sin|cos|tan|asin|acos|atan|log10|log2|log|ln|exp|abs|pi|mod|round|floor|ceil|factorial|e(?![a-z]))+$""")
    private val mathOp = rx("""[\d)]\s*[-+*/^%]\s*[\d(a-z]|\b(?:sqrt|cbrt|sin|cos|tan|log|ln|exp|abs|factorial)\s*\(|\d\s*!""")
    private val strongOp = rx("""[+*^]|\d\s*!|\b(?:sqrt|cbrt|sin|cos|tan|log|ln|exp|abs|factorial)\s*\(""")
    private val pctRx = rx("""^(?:what(?:'s|\s+is)\s+|whats\s+|calculate\s+)?(\d+(?:\.\d+)?)\s*%\s+of\s+(\d[\d,]*(?:\.\d+)?)$END""")
    private val derivRx = rx("""\b(?:derivative|differentiate|d/dx)\s+(?:of\s+)?(.{1,80}?)(?:\s+(?:with\s+respect\s+to|wrt|by)\s+([a-z]))?$END""")
    private val simplifyRx = rx("""^(?:please\s+)?simplify\s+(.{2,120}?)$END""")
    private val unitRx = rx("""^(?:convert\s+|what(?:'s|\s+is)\s+|how\s+much\s+is\s+)?(-?\d[\d,]*(?:\.\d+)?)\s*(°?\s?[a-z][a-z/]*(?:\s[a-z]+)?)\s+(?:to|into|in)\s+(°?\s?[a-z][a-z/]*)$END""")
    private val units: Map<String, String> = mapOf(
        "mi" to "mile", "mile" to "mile", "miles" to "mile", "km" to "km", "kms" to "km", "kilometer" to "km", "kilometers" to "km",
        "kilometre" to "km", "kilometres" to "km", "m" to "m", "meter" to "m", "meters" to "m", "metre" to "m", "metres" to "m",
        "cm" to "cm", "centimeter" to "cm", "centimeters" to "cm", "mm" to "mm", "ft" to "ft", "foot" to "ft", "feet" to "ft",
        "inch" to "inch", "inches" to "inch", "yd" to "yard", "yard" to "yard", "yards" to "yard", "kg" to "kg", "kgs" to "kg",
        "kilo" to "kg", "kilos" to "kg", "kilogram" to "kg", "kilograms" to "kg", "g" to "g", "gram" to "g", "grams" to "g",
        "lb" to "lb", "lbs" to "lb", "pound" to "lb", "pounds" to "lb", "oz" to "oz", "ounce" to "oz", "ounces" to "oz",
        "stone" to "stone", "stones" to "stone", "l" to "liter", "liter" to "liter", "liters" to "liter", "litre" to "liter",
        "litres" to "liter", "ml" to "ml", "gal" to "gallon", "gallon" to "gallon", "gallons" to "gallon", "cup" to "cup", "cups" to "cup",
        "tbsp" to "tablespoon", "tablespoon" to "tablespoon", "tablespoons" to "tablespoon", "tsp" to "teaspoon", "teaspoon" to "teaspoon",
        "teaspoons" to "teaspoon", "c" to "degC", "celsius" to "degC", "centigrade" to "degC", "f" to "degF", "fahrenheit" to "degF",
        "k" to "K", "kelvin" to "K", "mph" to "mi/h", "kmh" to "km/h", "km/h" to "km/h", "kph" to "km/h", "m/s" to "m/s",
        "kb" to "kB", "mb" to "MB", "gb" to "GB", "tb" to "TB", "acre" to "acre", "acres" to "acre", "hectare" to "hectare",
        "hectares" to "hectare", "second" to "second", "seconds" to "second", "minute" to "minute", "minutes" to "minute",
        "hour" to "hour", "hours" to "hour", "day" to "day", "days" to "day", "week" to "week", "weeks" to "week", "year" to "year", "years" to "year"
    )

    // writing tools
    private val grammarA = rxs("""^(?:please\s+|pls\s+|can\s+you\s+)?(?:check|fix|correct|proofread|improve)\s+(?:the\s+|my\s+|this\s+)?(?:grammar|spelling|punctuation|english|text|sentence|paragraph|essay|writing|message|email)(?:\s+(?:in|of|for)\s+(?:this|my\s+\p{L}+))?\s*(?:please\s*)?[:\-–—]\s*(.{5,1400})$""")
    private val grammarB = rxs("""^(?:grammar|spell(?:ing)?)\s+check\s*[:\-–—]\s*(.{5,1400})$""")
    private val trA = rxs("""^(?:please\s+|pls\s+|can\s+you\s+)?translate\s+["“']?(.{1,450}?)["”']?\s+(?:to|into|in)\s+([\p{L}-]{2,20})\s*[?.!]*$""")
    private val trB = rxs("""^(?:please\s+)?translate\s+(?:this\s+|it\s+)?(?:to|into)\s+([\p{L}-]{2,20})\s*[:\-–—]\s*(.{1,450})$""")
    private val trC = rx("""^(?:how\s+(?:do\s+(?:you|i)|would\s+you|to)\s+say|what(?:'s|\s+is)\s+)["“']?(.{1,200}?)["”']?\s+in\s+([\p{L}-]{3,20})\s*\??$""")
    private val langs: Map<String, String> = mapOf(
        "english" to "en", "japanese" to "ja", "spanish" to "es", "french" to "fr", "german" to "de", "italian" to "it", "portuguese" to "pt",
        "russian" to "ru", "chinese" to "zh-CN", "mandarin" to "zh-CN", "korean" to "ko", "arabic" to "ar", "hindi" to "hi", "swahili" to "sw",
        "turkish" to "tr", "dutch" to "nl", "polish" to "pl", "swedish" to "sv", "greek" to "el", "hebrew" to "he", "indonesian" to "id",
        "thai" to "th", "vietnamese" to "vi", "ukrainian" to "uk", "urdu" to "ur", "bengali" to "bn", "persian" to "fa", "farsi" to "fa",
        "filipino" to "tl", "tagalog" to "tl", "malay" to "ms", "romanian" to "ro", "czech" to "cs", "hungarian" to "hu", "danish" to "da",
        "finnish" to "fi", "norwegian" to "no", "latin" to "la", "amharic" to "am", "somali" to "so", "hausa" to "ha", "yoruba" to "yo",
        "zulu" to "zu", "punjabi" to "pa", "tamil" to "ta", "irish" to "ga", "welsh" to "cy"
    )
    private val rhymeRx = rx("""\b(?:words?\s+that\s+rhymes?\s+with|rhymes?\s+(?:for|with|of)|what\s+rhymes\s+with|rhyming\s+words?\s+(?:for|with)|something\s+that\s+rhymes\s+with)\s+["“']?([\p{L}'-]{2,30})""")
    private val synRx = rx("""\b(?:synonyms?|another\s+word|other\s+words?|better\s+word|fancier\s+word|smarter\s+word|a\s+word)\s+(?:for|of|to\s+say)\s+["“']?([\p{L}'-]{2,30}(?:\s[\p{L}'-]{2,20})?)["”']?$END""")
    private val antRx = rx("""\b(?:antonyms?|opposites?)\s+(?:of|for)\s+["“']?([\p{L}'-]{2,30})["”']?$END""")
    private val meansRx = rx("""\bwords?\s+that\s+(?:mean|means|describe|describes)\s+["“']?([\p{L}' -]{2,40}?)["”']?$END""")

    // world & places
    private val countryA = rx("""\b(?:capital(?:\s+city)?|population|currency|currencies|official\s+languages?|languages?\s+spoken|national\s+languages?|flag|calling\s+code|dialing\s+code|country\s+code|neighbou?ring\s+countries|borders?)\s+(?:of|in)\s+(?:the\s+)?([\p{L}][\p{L} .'-]{2,40}?)$END""")
    private val countryB = rx("""\b(?:facts|info|information|everything)\s+about\s+(?:the\s+)?country\s+(?:of\s+)?([\p{L}][\p{L} .'-]{2,40}?)$END""")
    private val timeA = rx("""\b(?:what\s+time\s+is\s+it|what'?s\s+the\s+time|current\s+time|local\s+time|the\s+time\s+(?:right\s+)?now|time\s+zone|timezone|time\s+right\s+now|date\s+and\s+time|time\s+and\s+date)\s+(?:right\s+now\s+)?(?:in|at|for)\s+($PLACE)(?:\s+(?:right\s+now|now|currently))?$END""")
    private val timeB = rx("""^(?:the\s+)?(?:current\s+)?time\s+(?:in|at)\s+($PLACE)(?:\s+(?:right\s+now|now))?$END""")
    private val sunRx = rx("""\b(?:sunrise|sunset|golden\s+hour|day\s+length|daylight\s+hours|dawn|dusk)\b.*?\b(?:in|at|for)\s+($PLACE)(?:\s+(?:today|tomorrow|tonight|now))?$END""")
    private val quakeRx = rx("""\b(?:earthquakes?|quakes?|tremors?|seismic\s+activity)\b""")
    private val quakeCtx = rx("""\b(?:recent|latest|today|now|this\s+week|yesterday|just\s+now|any|was\s+there|did|magnitude|biggest|largest|strongest|near|happening|live|last\s+night|list)\b""")
    private val quakePlace = rx("""\b(?:in|near|around|off)\s+(?:the\s+)?($PLACE)(?:\s+(?:today|now|right\s+now|this\s+week|yesterday|recently|lately))?$END""")
    private val placeA = rx("""\b(?:address|coordinates|gps\s+coordinates|lat(?:itude)?\s*(?:and|&|/|,)\s*long(?:itude)?|exact\s+location)\s+(?:of|for)\s+(?:the\s+)?([\p{L}\d][\p{L}\d .,'&-]{2,60}?)$END""")
    private val placeB = rx("""\bwhere\s+(?:exactly\s+)?is\s+(?:the\s+)?([\p{L}\d][\p{L}\d .,'&-]{2,60}?)\s+(?:located|on\s+(?:the\s+)?map)$END""")
    private val routeA = rx("""\b(?:distance|how\s+far|drive|driving|route|directions|travel\s+time|road\s+trip)\b.{0,40}?\bfrom\s+([\p{L}][\p{L}\d .,'-]{1,50}?)\s+to\s+([\p{L}][\p{L}\d .,'-]{1,50}?)(?:\s+(?:by\s+car|by\s+road|driving))?$END""")
    private val routeB = rx("""\bhow\s+far\s+is\s+([\p{L}][\p{L}\d .,'-]{1,50}?)\s+from\s+([\p{L}][\p{L}\d .,'-]{1,50}?)$END""")
    private val routeC = rx("""\bdistance\s+between\s+([\p{L}][\p{L}\d .,'-]{1,50}?)\s+and\s+([\p{L}][\p{L}\d .,'-]{1,50}?)$END""")

    // food & fitness
    private const val DISH = """[\p{L}][\p{L} '-]{1,40}?"""
    private val recipeA = rx("""\brecipes?\s+(?:for|of|to\s+make)\s+(?:a\s+|an\s+|some\s+|the\s+)?($DISH)$END""")
    private val recipeB = rx("""\bhow\s+(?:do\s+(?:i|you|we)|to|can\s+i|should\s+i)\s+(?:make|cook|bake|prepare|mix)\s+(?:a\s+|an\s+|some\s+|the\s+|homemade\s+)?($DISH)(?:\s+at\s+home)?$END""")
    private val recipeC = rx("""^(?:an?\s+|some\s+)?(?:easy\s+|quick\s+|simple\s+|best\s+|good\s+)?($DISH)\s+recipes?$END""")
    private val recipeD = rx("""\bwhat\s+can\s+i\s+(?:cook|make)\s+with\s+([\p{L}][\p{L} ,]{1,40}?)$END""")
    private val notFood = rx("""\b(?:money|friends?|app|apps|website|site|game|games|video|account|bot|song|beat|logo|meme|resume|cv|plan|business|girlfriend|boyfriend|love|time|progress|sense|bomb|weapon|gun|drugs?|meth|poison|explosives?|virus|program|script|website|channel|server|mod|map|world|character|story|living|change|difference|decision|joke|music|art|robot|portal|potion|slime|fire|it|this|that|them|him|her|someone|chart|graph|table|excel|sheet|spreadsheet|pdf|file|folder|list|copy|backup|call|post|page|form|button|code|function|class|loop|api|database|model|prompt|image|picture|photo|gif|sticker|video|reel|edit|thumbnail|playlist|youtube|tiktok|instagram|discord|minecraft|roblox|server|in)\b""")
    private val foodA = rx("""\b(?:calories|kcal|nutrition(?:al)?\s+(?:facts|info|information|value|values)|allergens|nutri-?score|sugar|protein)\s+(?:in|of|for)\s+(?:a\s+|an\s+|one\s+)?([\p{L}\d][\p{L}\d &'.-]{1,40}?)$END""")
    private val barcodeRx = rx("""\b(?:barcode|ean|upc|gtin)\s*(?:number|code)?\s*[:#]?\s*(\d{8,14})\b""")
    private val workoutA = rx("""\b(?:exercises?|workouts?|training|routine|moves)\s+(?:for|to\s+(?:build|grow|train|strengthen|tone)|that\s+(?:build|target|work))\s+(?:my\s+|the\s+|bigger\s+|stronger\s+|a\s+bigger\s+|a\s+stronger\s+)?(chest|pecs|back|lats|arms?|biceps?|triceps?|shoulders?|delts|legs?|quads?|hamstrings?|glutes?|butt|calves|calf|abs|core|six[- ]pack|cardio)\b""")
    private val workoutB = rx("""\b(chest|back|arms?|legs?|shoulders?|abs?|core|glutes?|biceps?|triceps?|calf|calves|cardio)\s+(?:day\s+)?(?:workout|exercises?|routine)\b""")
    private val muscleCat = listOf(
        "six" to "10", "abs" to "10", "ab" to "10", "core" to "10", "arm" to "8", "bicep" to "8", "tricep" to "8", "back" to "12", "lat" to "12",
        "cal" to "14", "chest" to "11", "pec" to "11", "leg" to "9", "quad" to "9", "hamstring" to "9", "glute" to "9", "butt" to "9",
        "shoulder" to "13", "delt" to "13", "cardio" to "15"
    )

    // faith
    private val quranA = rx("""\b(?:quran|qur'?an|koran|surah?|sura)\s*(\d{1,3})\s*[:.,]\s*(\d{1,3})\b""")
    private val quranB = rx("""\b(?:surah?|sura|chapter)\s+(\d{1,3})\s*,?\s+(?:ayah|ayat|aya|verse)\s+(\d{1,3})\b""")
    private val psalmRx = rx("""\bpsalms?\s+(\d{1,3})\b(?!\s*[:.]\s*\d)""")
    private val surahName = rx("""\b(?:surah?|sura)\s+(?:al[- ]?|an[- ]?|al\s+)?([a-z'-]{2,14})\b""")
    /** Short surahs that fit in one answer, by their usual transliterations. */
    private val shortSurahs: Map<String, Int> = linkedMapOf(
        "fatiha" to 1, "fatihah" to 1, "asr" to 103, "fil" to 105, "feel" to 105, "quraysh" to 106, "quraish" to 106, "maun" to 107,
        "kawthar" to 108, "kauthar" to 108, "kawsar" to 108, "kafirun" to 109, "kafiroon" to 109, "nasr" to 110, "masad" to 111,
        "lahab" to 111, "ikhlas" to 112, "falaq" to 113, "nas" to 114
    )
    private val kursi = rx("""\bayat(?:ul|\s+al|-al)?[- ]?kurs[iy]\b""")
    private val bibleRx = rx(
        """\b((?:[123]\s?)?(?:genesis|exodus|leviticus|numbers|deuteronomy|joshua|judges|ruth|samuel|kings|chronicles|ezra|nehemiah|esther|job|psalms?|proverbs|ecclesiastes|isaiah|jeremiah|lamentations|ezekiel|daniel|hosea|joel|amos|obadiah|jonah|micah|nahum|habakkuk|zephaniah|haggai|zechariah|malachi|matthew|mark|luke|john|acts|romans|corinthians|galatians|ephesians|philippians|colossians|thessalonians|timothy|titus|philemon|hebrews|james|peter|jude|revelation))\s+(\d{1,3}):(\d{1,3}(?:\s?[-–]\s?\d{1,3})?)\b(?!\s*(?:am|pm|a\.m|p\.m))"""
    )
    private val prayerRx = rx("""\b(?:prayer|salah|salat|namaz|adhan|azan)\s+times?\b""")
    private val prayerPlace = rx("""\b(?:in|for|at)\s+($PLACE)(?:\s+(?:today|tomorrow|now))?$END""")
    private val prayerB = rx("""\b(?:fajr|dhuhr|zuhr|asr|maghrib|isha|iftar|suhoor|sehri)\s+(?:time\s+)?(?:today\s+)?(?:in|for|at)\s+($PLACE)(?:\s+(?:today|tomorrow))?$END""")
    private val hijriRx = rx("""\b(?:hijri|islamic)\s+(?:date|calendar|month|year)\b""")

    // developer tools
    private val dnsRx = rx("""\b(?:dns(?:\s+records?|\s+lookup)?|dig|nslookup|mx\s+records?|txt\s+records?|ns\s+records?|aaaa\s+records?|cname(?:\s+records?)?|name\s*servers?|spf|dmarc)\b""")
    private val hostRx = rx("""(?<![@\w.-])((?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,24})(?![\w-])""")
    private val fileExt = setOf("apk", "css", "csv", "docx", "exe", "gif", "gradle", "htm", "html", "java", "jpeg", "jpg", "js", "json", "kt", "kts", "md", "mp3", "mp4", "pdf", "png", "py", "sh", "ts", "txt", "webp", "xlsx", "xml", "yaml", "yml", "zip")
    private val myIp = rx("""\b(?:what(?:'s|\s+is)\s+my\s+(?:public\s+|current\s+)?ip(?:\s+address)?|my\s+(?:public\s+)?ip\s+address|where\s+am\s+i\s+connecting\s+from)\b""")
    private val ipRx = Regex("""(?<![\d.])(\d{1,3}(?:\.\d{1,3}){3})(?![\d.])""")
    private val ipCtx = rx("""\b(?:ip|whois|locate|location|where\s+is|lookup|look\s+up|geolocat\w*|open\s+ports?|ports|scan|shodan|vulnerab\w*|who\s+owns|isp)\b""")
    private val mcCtx = rx("""\b(?:minecraft|mc|bedrock|smp|server)\b""")
    private val qrRx = rx("""\bqr(?:[- ]?codes?)?\b""")
    private val qrMake = rx("""\b(?:make|create|generate|give\s+me|turn|convert|need|want|build)\b""")
    private val qrPayload = rxs("""\bqr(?:[- ]?codes?)?\s+(?:for|of|to|with|that\s+(?:opens|says|links\s+to|goes\s+to|contains))\s*:?\s*["“]?(.{1,600}?)["”]?\s*$""")
    private val chartRx = rx("""\b(?:make|create|draw|plot|generate|show|build|give\s+me|visuali[sz]e|turn)\b.{0,50}?\b(?:chart|graph|plot|pie|histogram)s?\b""")
    private val avatarRx = rx("""\b(?:avatars?|pfps?|profile\s+(?:pic|picture|photo|image)s?|identicons?)\b""")
    private val avatarMake = rx("""\b(?:make|create|generate|give\s+me|random|need|design)\b""")
    private val avatarSeed = rx("""\b(?:for|from|named|called|username|handle|seed)\s+["“@]?([\p{L}\d_.-]{2,30})""")
    private val btcRx = rx("""\b(?:bitcoin|btc)\s+(?:network\s+)?(?:fees?|fee\s+rates?|transaction\s+fees?|mempool|block\s+height|hashrate)\b|\bmempool\b|\bsats?/vb\b""")

    private fun firstHost(t: String): String? = hostRx.findAll(t).map { it.groupValues[1].lowercase(Locale.ROOT) }
        .firstOrNull { it.substringAfterLast('.') !in fileExt }

    /** Writing tools take the whole message, so they win and nothing else runs on the pasted text. */
    private fun writing(t: String): LiveTools.Ask? {
        (grammarA.find(t) ?: grammarB.find(t))?.let { m -> return x("grammar", m.groupValues[1].trim()) }
        trB.find(t)?.let { m -> langs[m.groupValues[1].lowercase(Locale.ROOT)]?.let { code -> return x("translate", m.groupValues[2].trim(), code) } }
        trA.find(t)?.let { m -> langs[m.groupValues[2].lowercase(Locale.ROOT)]?.let { code -> return x("translate", m.groupValues[1].trim(), code) } }
        trC.find(t)?.let { m -> langs[m.groupValues[2].lowercase(Locale.ROOT)]?.let { code -> return x("translate", m.groupValues[1].trim(), code) } }
        return null
    }

    private fun mathAsk(t: String): LiveTools.Ask? {
        derivRx.find(t)?.let { m ->
            val e = m.groupValues[1].trim().replace("'", "")
            if (e.any { it.isDigit() || it == 'x' || it == '^' }) return x("math", e, "derivative:" + m.groupValues[2].ifBlank { "x" })
        }
        simplifyRx.find(t)?.let { m -> return x("math", m.groupValues[1].trim().replace("'", ""), "simplify") }
        unitRx.find(t)?.let { m ->
            val from = units[m.groupValues[2].lowercase(Locale.ROOT).replace("°", "").replace(" ", "")]
            val to = units[m.groupValues[3].lowercase(Locale.ROOT).replace("°", "").replace(" ", "")]
            if (from != null && to != null && from != to) return x("math", "${m.groupValues[1].replace(",", "")} $from to $to", "unit")
        }
        pctRx.find(t)?.let { m -> return x("math", "${m.groupValues[1]} / 100 * ${m.groupValues[2].replace(",", "")}", "eval") }
        var e = t.trim().trimEnd('?', '!', '.', '=', ' ')
        val lead = mathLead.containsMatchIn(e)
        e = e.replace(mathLead, "").trim()
            .replace('×', '*').replace('÷', '/')
            .replace(Regex("""(?<=\d)\s*[xX]\s*(?=\d)"""), "*")
            .replace(Regex("""(?<=\d),(?=\d{3}\b)"""), "")
        if (e.length < 3 || e.length > 200) return null
        if (!mathExpr.matches(e) || e.none { it.isDigit() } || !mathOp.containsMatchIn(e)) return null
        if (!lead && !strongOp.containsMatchIn(e)) return null
        return x("math", e.replace(Regex("""\bln\s*\("""), "log("), "eval")
    }

    fun detect(text: String): List<LiveTools.Ask> {
        val t = text.trim()
        if (t.isEmpty() || t.length > 1500) return emptyList()
        writing(t)?.let { return listOf(it) }
        if (t.length > 400) return emptyList()
        val low = t.lowercase(Locale.ROOT)
        val out = mutableListOf<LiveTools.Ask>()

        // games & fun
        (pokeA.find(t)?.groupValues?.get(1) ?: pokeB.find(t)?.groupValues?.get(1))
            ?.lowercase(Locale.ROOT)?.trim('.', '-', '\'')
            ?.takeIf { it.length >= 3 && it !in pokeStop }
            ?.let { out += x("pokemon", it.replace(".", "").replace("'", "")) }
        if (triviaRx.containsMatchIn(t)) {
            val cat = triviaCats.firstOrNull { (k, _) -> Regex("\\b" + Regex.escape(k)).containsMatchIn(low) }?.second.orEmpty()
            val diff = listOf("easy", "medium", "hard").firstOrNull { low.contains(it) }.orEmpty()
            out += x("trivia", cat, diff)
        }
        jokeRx.find(t)?.let { m ->
            val topic = (m.groupValues[1].ifBlank { m.groupValues[2] }).trim().split(' ').filter { it.isNotBlank() }.take(3).joinToString(" ")
            val cat = when {
                Regex("programming|coding|nerd|developer|code").containsMatchIn(low) -> "Programming"
                Regex("\\bdad\\b|\\bpuns?\\b|corny").containsMatchIn(low) -> "Pun"
                Regex("spooky|halloween").containsMatchIn(low) -> "Spooky"
                low.contains("christmas") -> "Christmas"
                else -> "Misc,Pun,Programming,Spooky,Christmas"
            }
            out += x("jokes", if (topic.lowercase(Locale.ROOT) in setOf("programming", "coding", "dad", "puns", "christmas", "halloween")) "" else topic, cat)
        }
        if (quoteRx.containsMatchIn(t) && !quoteBy.containsMatchIn(t)) out += x("quotes", if (low.contains("of the day") || low.contains("daily")) "today" else "")
        if (f2pRx.containsMatchIn(t)) {
            out += x("freegames", "f2p", f2pCats.firstOrNull { (k, _) -> low.contains(k) }?.second.orEmpty() + if (low.contains("browser")) "|browser" else "")
        } else if (giveRx.containsMatchIn(t) && (giveCtx.containsMatchIn(t) || low.contains("giveaway") || t.split(Regex("\\s+")).size <= 6)) {
            out += x("freegames", "giveaways", givePlatforms.firstOrNull { (k, _) -> low.contains(k) }?.second.orEmpty())
        }
        if (dealCtx.containsMatchIn(t)) {
            (dealA.find(t) ?: dealB.find(t))?.let { m ->
                name(m.groupValues[1].replace(Regex("""(?i)\s+(?:game|pc|on\s+steam)$"""), ""))?.let { g -> out += x("gamedeals", g) }
            }
        }
        val lu = lichessUser.find(t)
        val cu = chesscomUser.find(t)
        val ub = chessUserB.find(t)
        when {
            lu != null -> out += x("chess", "lichess", lu.groupValues[1])
            cu != null -> out += x("chess", "chesscom", cu.groupValues[1])
            ub != null && ub.groupValues[1].lowercase(Locale.ROOT) !in setOf("my", "the", "his", "her", "your", "a") ->
                out += x("chess", if (ub.groupValues[2].lowercase(Locale.ROOT) == "lichess") "lichess" else "chesscom", ub.groupValues[1])
            chessPuzzle.containsMatchIn(t) && chessCtx.containsMatchIn(t) -> out += x("chess", "puzzle")
        }
        if (dndCtx.containsMatchIn(t)) {
            fun clean(raw: String?): String {
                val words = raw?.trim()?.split(Regex("\\s+"))?.toMutableList() ?: mutableListOf()
                while (words.isNotEmpty() && words.first().lowercase(Locale.ROOT) in dndStop) words.removeAt(0)
                while (words.isNotEmpty() && words.last().lowercase(Locale.ROOT) in dndStop) words.removeAt(words.size - 1)
                return words.joinToString(" ")
            }
            val a = dndA.find(t)?.takeIf { clean(it.groupValues[2]).length >= 3 }
            val b = if (a == null) dndB.find(t) else null
            val type = (a?.groupValues?.get(1) ?: b?.groupValues?.get(2))?.lowercase(Locale.ROOT)?.replace(Regex("\\s+"), " ")
            val n = clean(a?.groupValues?.get(2) ?: b?.groupValues?.get(1))
            if (type != null && n.length >= 3) {
                val ep = when {
                    type.startsWith("spell") -> "spells"
                    type.startsWith("class") -> "classes"
                    type.startsWith("race") -> "races"
                    type.startsWith("condition") -> "conditions"
                    type.startsWith("magic") -> "magic-items"
                    else -> "monsters"
                }
                out += x("dnd", n, ep)
            }
        }
        if (memeRx.containsMatchIn(t)) out += x("memes")

        // music, TV & anime
        aniTrend.find(t)?.let { m ->
            val w = m.groupValues[1].lowercase(Locale.ROOT)
            val mode = when {
                w == "upcoming" -> "upcoming"
                (w == "top" || w == "best" || w.startsWith("top")) && !Regex("season|now|airing|this year|202\\d").containsMatchIn(low) -> "top"
                w == "trending" || w == "popular" -> if (Regex("season|airing|now").containsMatchIn(low)) "season" else "trending"
                else -> "season"
            }
            out += x("anilist", mode)
        }
        (tvA.find(t) ?: tvB.find(t) ?: tvC.find(t) ?: tvD.find(t))?.let { m ->
            name(m.groupValues[1].replace(Regex("""(?i)\s+season\s+\d+.*$"""), ""), 3)?.let { s -> out += x("tv", s) }
        }
        val ma = musicA.find(t) ?: musicB.find(t)
        if (ma != null) {
            name(ma.groupValues[1], 2)?.let { s -> out += x("music", s, "song") }
        } else {
            musicC.find(t)?.let { m ->
                val kind = m.groupValues[2].lowercase(Locale.ROOT)
                val mode = when {
                    m.groupValues[1].isNotBlank() -> "latest"
                    kind.startsWith("album") || kind == "discography" -> "album"
                    else -> "artist"
                }
                name(m.groupValues[3], 2)?.let { s -> out += x("music", s, mode) }
            }
        }
        anyUrl.findAll(t).map { it.value.trimEnd('.', ',', '!', '?', ';', ':') }.firstOrNull { videoHost.containsMatchIn(it) }?.let { out += x("video", it) }

        // learning & science
        val bf = bookFreeA.find(t)
        if (bf != null) {
            out += x("ebooks", bf.groupValues[1].trim().takeIf { s -> name(s) != null }.orEmpty())
        } else {
            bookFreeB.find(t)?.let { m -> name(m.groupValues[1])?.let { s -> out += x("ebooks", s) } }
        }
        val aid = arxId.find(t)
        if (aid != null) {
            out += x("arxiv", aid.groupValues[1], "id")
        } else {
            (arxA.find(t) ?: arxB.find(t))?.let { m ->
                name(m.groupValues[1], 3)?.let { s -> out += x("arxiv", s, if (prevRx.containsMatchIn(t) || low.contains("new")) "new" else "") }
            }
        }
        doiRx.find(t)?.let { m -> out += x("doi", m.groupValues[1].trimEnd('.', ',', ')', ';', ']')) }
        if (apodRx.containsMatchIn(t)) out += x("apod")
        if (launchRx.containsMatchIn(t) && spaceCtx.containsMatchIn(t)) {
            out += x("launches", if (Regex("\\b(?:last|previous|recent)\\b").containsMatchIn(low) && !low.contains("next") && !low.contains("upcoming")) "prev" else "")
        }
        mathAsk(t)?.let { out += it }

        // writing (short forms)
        when {
            rhymeRx.find(t) != null -> out += x("rhymes", rhymeRx.find(t)!!.groupValues[1], "rhy")
            antRx.find(t) != null -> out += x("rhymes", antRx.find(t)!!.groupValues[1], "ant")
            synRx.find(t) != null -> out += x("rhymes", synRx.find(t)!!.groupValues[1].trim(), "syn")
            meansRx.find(t) != null -> out += x("rhymes", meansRx.find(t)!!.groupValues[1].trim(), "ml")
        }

        // world & places
        (countryA.find(t) ?: countryB.find(t))?.let { m -> name(m.groupValues[1], 3)?.let { s -> out += x("country", s) } }
        val sun = sunRx.find(t)
        if (sun != null) {
            name(sun.groupValues[1])?.let { s -> out += x("time", s, "sun") }
        } else {
            (timeA.find(t) ?: timeB.find(t))?.let { m -> name(m.groupValues[1])?.let { s -> out += x("time", s) } }
        }
        if (quakeRx.containsMatchIn(t) && quakeCtx.containsMatchIn(t)) {
            out += x("earthquakes", quakePlace.find(t)?.groupValues?.get(1)?.let { name(it, 3) }.orEmpty())
        }
        (placeA.find(t) ?: placeB.find(t))?.let { m -> name(m.groupValues[1], 3)?.let { s -> out += x("places", s) } }
        (routeA.find(t) ?: routeB.find(t) ?: routeC.find(t))?.let { m ->
            val a = name(m.groupValues[1]); val b = name(m.groupValues[2])
            if (a != null && b != null && !a.equals(b, ignoreCase = true)) out += x("route", a, b)
        }

        // food & fitness
        val rd = recipeD.find(t)
        if (rd != null) {
            out += x("recipes", rd.groupValues[1].trim(), "with")
        } else {
            (recipeA.find(t) ?: recipeB.find(t) ?: recipeC.find(t))?.let { m ->
                val d = m.groupValues[1].trim().replace(Regex("""(?i)\s+recipes?$"""), "")
                if (!notFood.containsMatchIn(d)) name(d, 3)?.let { s -> out += x("recipes", s, if (Regex("cocktail|drink|mocktail|smoothie|shake").containsMatchIn(low)) "drink" else "") }
            }
        }
        val bc = barcodeRx.find(t)
        if (bc != null) out += x("foodfacts", bc.groupValues[1], "code")
        else foodA.find(t)?.let { m -> name(m.groupValues[1], 3)?.let { s -> out += x("foodfacts", s) } }
        (workoutA.find(t)?.groupValues?.get(1) ?: workoutB.find(t)?.groupValues?.get(1))?.lowercase(Locale.ROOT)?.let { part ->
            muscleCat.firstOrNull { (k, _) -> part.startsWith(k) }?.let { (_, id) -> out += x("workout", id, part) }
        }

        // faith
        val qa = quranA.find(t) ?: quranB.find(t)
        if (qa != null) {
            val s = qa.groupValues[1].toInt(); val v = qa.groupValues[2].toInt()
            if (s in 1..114 && v >= 1) out += x("quran", "$s:$v")
        } else if (kursi.containsMatchIn(t)) {
            out += x("quran", "2:255")
        } else {
            surahName.find(t)?.let { m -> shortSurahs.entries.firstOrNull { (k, _) -> m.groupValues[1].lowercase(Locale.ROOT).replace(Regex("[^a-z]"), "").startsWith(k) }?.let { (_, n) -> out += x("quran", "$n", "surah") } }
        }
        val bm = bibleRx.find(t)
        if (bm != null) out += x("bible", "${bm.groupValues[1].trim()} ${bm.groupValues[2]}:${bm.groupValues[3].replace(" ", "").replace('–', '-')}")
        else psalmRx.find(t)?.let { m -> m.groupValues[1].toIntOrNull()?.takeIf { it in 1..150 }?.let { n -> out += x("bible", "Psalm $n") } }
        val pb = prayerB.find(t)
        when {
            pb != null -> name(pb.groupValues[1])?.let { s -> out += x("prayer", s) }
            prayerRx.containsMatchIn(t) -> out += x("prayer", prayerPlace.find(t)?.groupValues?.get(1)?.let { name(it) }.orEmpty())
            hijriRx.containsMatchIn(t) -> out += x("prayer", "")
        }

        // developer tools
        if (dnsRx.containsMatchIn(t)) firstHost(t)?.let { h -> out += x("dns", h.removePrefix("www."), if (low.contains("dmarc")) "dmarc" else "") }
        if (myIp.containsMatchIn(t)) {
            out += x("ipinfo")
        } else {
            ipRx.find(t)?.groupValues?.get(1)?.let { ip ->
                val okIp = ip.split('.').all { (it.toIntOrNull() ?: 999) <= 255 }
                if (okIp && ipCtx.containsMatchIn(t) && !mcCtx.containsMatchIn(t)) out += x("ipinfo", ip)
            }
        }
        if (qrRx.containsMatchIn(t) && (qrMake.containsMatchIn(t) || low.startsWith("qr"))) {
            val url = anyUrl.find(t)?.value?.trimEnd('.', ',', '!', '?', ';')
            val payload = url ?: qrPayload.find(t)?.groupValues?.get(1)?.trim()?.let { p -> name(p, 1) }
            if (!payload.isNullOrBlank()) out += x("qr", payload)
        }
        if (chartRx.containsMatchIn(t) && Regex("""\d+(?:\.\d+)?""").findAll(t).count() >= 2) out += x("chart")
        if (avatarRx.containsMatchIn(t) && avatarMake.containsMatchIn(t)) out += x("avatars", avatarSeed.find(t)?.groupValues?.get(1)?.let { name(it) }.orEmpty())
        if (btcRx.containsMatchIn(t)) out += x("btcfees")

        return out.distinctBy { it.plug }
    }

    // ------------------------------------------------------------------ fetching

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    private const val UA = "MAGIN-X/1.3 (Android app; free plugins; absolution-app.vercel.app)"

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    /** Percent-encoding for paths and query values where '+' must not mean space. */
    private fun encPct(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private const val BROWSER = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"

    private fun call(req: Request.Builder, ua: String = UA): String? = runCatching {
        http.newCall(req.header("User-Agent", ua).build()).execute().use { r ->
            if (r.isSuccessful) r.body?.string() else null
        }
    }.onFailure { Log.d("MaginX", "more plugin: ${it.message}") }.getOrNull()

    private fun ok(url: String, headers: Map<String, String> = emptyMap()): String? {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> if (k != "User-Agent") b.header(k, v) }
        return call(b, headers["User-Agent"] ?: UA)
    }

    private fun post(url: String, body: RequestBody, headers: Map<String, String> = emptyMap()): String? {
        val b = Request.Builder().url(url).post(body)
        headers.forEach { (k, v) -> b.header(k, v) }
        return call(b)
    }

    private fun obj(s: String?): JSONObject? = s?.let { runCatching { JSONObject(it) }.getOrNull() }
    private fun arr(s: String?): JSONArray? = s?.let { runCatching { JSONArray(it) }.getOrNull() }
    private fun objs(a: JSONArray?): List<JSONObject> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    private fun strs(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
    private fun fmt(n: Long): String = "%,d".format(Locale.US, n)
    private fun plain(html: String): String = LiveTools.htmlToText(html).replace(Regex("\\s+"), " ").trim()
    private fun utc(ms: Long, pattern: String = "yyyy-MM-dd HH:mm 'UTC'"): String =
        SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))
    private fun showImg(alt: String, url: String): String = "Show it with this line on its own: ![${alt.replace("]", "")}]($url)"

    fun fetch(a: LiveTools.Ask.Extra): Source? = when (a.id) {
        "pokemon" -> pokemon(a.arg)
        "trivia" -> trivia(a.arg, a.arg2)
        "jokes" -> jokes(a.arg, a.arg2)
        "quotes" -> quotes(a.arg)
        "freegames" -> if (a.arg == "f2p") freeToPlay(a.arg2) else giveaways(a.arg2)
        "gamedeals" -> deals(a.arg)
        "chess" -> chess(a.arg, a.arg2)
        "dnd" -> dnd(a.arg, a.arg2)
        "memes" -> memes()
        "anilist" -> aniList(null, a.arg)
        "tv" -> tv(a.arg)
        "music" -> music(a.arg, a.arg2)
        "video" -> video(a.arg)
        "ebooks" -> ebooks(a.arg)
        "arxiv" -> arxiv(a.arg, a.arg2)
        "doi" -> doi(a.arg)
        "apod" -> apod()
        "launches" -> launches(a.arg == "prev")
        "math" -> math(a.arg, a.arg2)
        "grammar" -> grammar(a.arg)
        "translate" -> translate(a.arg, a.arg2)
        "rhymes" -> words(a.arg, a.arg2)
        "country" -> country(a.arg)
        "time" -> time(a.arg, a.arg2 == "sun")
        "earthquakes" -> quakes(a.arg)
        "places" -> places(a.arg)
        "route" -> route(a.arg, a.arg2)
        "recipes" -> recipes(a.arg, a.arg2)
        "foodfacts" -> food(a.arg, a.arg2 == "code")
        "workout" -> workout(a.arg, a.arg2)
        "quran" -> if (a.arg2 == "surah") quranSurah(a.arg) else quran(a.arg)
        "bible" -> bible(a.arg)
        "prayer" -> prayer(a.arg)
        "dns" -> dns(a.arg, a.arg2 == "dmarc")
        "ipinfo" -> ipInfo(a.arg)
        "qr" -> qr(a.arg)
        "chart" -> chart()
        "avatars" -> avatars(a.arg)
        "btcfees" -> btc()
        else -> null
    }

    // ---- games & fun

    private fun pokemon(n: String): Source? {
        val o = obj(ok("https://pokeapi.co/api/v2/pokemon/${encPct(n.replace(' ', '-'))}")) ?: return null
        val pretty = o.optString("name").replaceFirstChar { c -> c.titlecase(Locale.ROOT) }
        val types = objs(o.optJSONArray("types")).mapNotNull { e -> e.optJSONObject("type")?.optString("name") }
        val abilities = objs(o.optJSONArray("abilities")).mapNotNull { e ->
            e.optJSONObject("ability")?.optString("name")?.let { ab -> if (e.optBoolean("is_hidden")) "$ab (hidden)" else ab }
        }
        val stats = objs(o.optJSONArray("stats")).map { e -> (e.optJSONObject("stat")?.optString("name") ?: "?") to e.optInt("base_stat") }
        val art = o.optJSONObject("sprites")?.optJSONObject("other")?.optJSONObject("official-artwork")?.optString("front_default").orEmpty()
        val sb = StringBuilder("PokéAPI entry for $pretty (#${o.optInt("id")}): type ${types.joinToString("/")}, ")
        sb.append("height ${o.optInt("height") / 10.0} m, weight ${o.optInt("weight") / 10.0} kg. Abilities: ${abilities.joinToString(", ")}. ")
        sb.append("Base stats: ${stats.joinToString(", ") { (k, v) -> "$k $v" }} (total ${stats.sumOf { it.second }}). ")
        val species = obj(o.optJSONObject("species")?.optString("url")?.let { ok(it) })
        if (species != null) {
            objs(species.optJSONArray("genera")).firstOrNull { g -> g.optJSONObject("language")?.optString("name") == "en" }?.let { g -> sb.append("${g.optString("genus")}. ") }
            objs(species.optJSONArray("flavor_text_entries")).lastOrNull { f -> f.optJSONObject("language")?.optString("name") == "en" }
                ?.let { f -> sb.append("Pokédex: ${f.optString("flavor_text").replace(Regex("\\s+"), " ")} ") }
            if (species.optBoolean("is_legendary")) sb.append("Legendary. ")
            if (species.optBoolean("is_mythical")) sb.append("Mythical. ")
            obj(species.optJSONObject("evolution_chain")?.optString("url")?.let { ok(it) })?.optJSONObject("chain")?.let { chain ->
                val names = mutableListOf<String>()
                var level: List<JSONObject> = listOf(chain)
                while (level.isNotEmpty() && names.size < 9) {
                    names += level.joinToString(" or ") { c -> c.optJSONObject("species")?.optString("name").orEmpty() }
                    level = level.flatMap { c -> objs(c.optJSONArray("evolves_to")) }
                }
                if (names.size > 1) sb.append("Evolution line: ${names.joinToString(" → ")}. ")
            }
        }
        if (art.isNotBlank()) sb.append("Official artwork: $art . ").append(showImg(pretty, art))
        return Source("Pokédex · $pretty (PokéAPI)", "https://www.pokemon.com/us/pokedex/${o.optString("name")}", sb.toString())
    }

    private fun trivia(cat: String, diff: String): Source? {
        val url = "https://opentdb.com/api.php?amount=5&type=multiple&encode=url3986" +
            (if (cat.isNotBlank()) "&category=$cat" else "") + (if (diff.isNotBlank()) "&difficulty=$diff" else "")
        val o = obj(ok(url)) ?: return null
        val qs = objs(o.optJSONArray("results"))
        if (qs.isEmpty()) return null
        fun d(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
        val text = qs.mapIndexed { i, q ->
            val options = (strs(q.optJSONArray("incorrect_answers")).map { d(it) } + d(q.optString("correct_answer"))).sorted()
            "Q${i + 1} (${d(q.optString("category"))}, ${d(q.optString("difficulty"))}): ${d(q.optString("question"))} " +
                "Options: ${options.mapIndexed { j, s -> "${'A' + j}) $s" }.joinToString("  ")}. ANSWER (secret): ${d(q.optString("correct_answer"))}."
        }.joinToString(" | ")
        return Source(
            "Trivia questions (Open Trivia DB)", "https://opentdb.com/",
            "Run these as a quiz: ask ONE question at a time with its options, wait for the user's answer, then say right or wrong " +
                "and keep score. Never reveal an answer before the user replies. $text"
        )
    }

    private fun jokes(topic: String, cats: String): Source? {
        val base = "https://v2.jokeapi.dev/joke/$cats?safe-mode&amount=3" + if (topic.isNotBlank()) "&contains=${encPct(topic)}" else ""
        val o = obj(ok(base)) ?: return null
        if (o.optBoolean("error")) return null
        val list = objs(o.optJSONArray("jokes")).ifEmpty { listOf(o) }
        val text = list.mapNotNull { j ->
            if (j.optString("type") == "twopart") "${j.optString("setup")} … ${j.optString("delivery")}"
            else j.optString("joke").takeIf { it.isNotBlank() }
        }
        if (text.isEmpty()) return null
        return Source(
            "Jokes (JokeAPI)", "https://jokeapi.dev/",
            "Real jokes from JokeAPI (safe mode): ${text.joinToString(" | ")}. Pick the best one or riff on them in MAGIN X's own voice."
        )
    }

    private fun quotes(mode: String): Source? {
        val a = arr(ok(if (mode == "today") "https://zenquotes.io/api/today" else "https://zenquotes.io/api/quotes")) ?: return null
        val qs = objs(a).filter { q -> q.optString("q").isNotBlank() && !q.optString("q").contains("Too many requests") }.take(5)
        if (qs.isEmpty()) return null
        return Source(
            "Quotes (ZenQuotes)", "https://zenquotes.io/",
            "Real quotes with their authors (inspirational quotes provided by ZenQuotes API): " + qs.joinToString(" | ") { q -> "\"${q.optString("q")}\" — ${q.optString("a")}" }
        )
    }

    private fun giveaways(platform: String): Source? {
        val a = arr(ok("https://www.gamerpower.com/api/giveaways?type=game&sort-by=popularity" + if (platform.isNotBlank()) "&platform=$platform" else "")) ?: return null
        val list = objs(a).take(8)
        if (list.isEmpty()) return null
        val text = list.joinToString(" | ") { g ->
            "${g.optString("title")} — worth ${g.optString("worth")}, on ${g.optString("platforms")}, ends ${g.optString("end_date").ifBlank { "?" }}, claim: ${g.optString("open_giveaway_url").ifBlank { g.optString("gamerpower_url") }}"
        }
        return Source("Free games right now (GamerPower)", "https://www.gamerpower.com/", "Games you can claim free right now (live): $text. Check the store page before claiming.")
    }

    private fun freeToPlay(arg: String): Source? {
        val cat = arg.substringBefore('|')
        val browser = arg.endsWith("|browser")
        val a = arr(ok("https://www.freetogame.com/api/games?sort-by=popularity" + (if (cat.isNotBlank()) "&category=$cat" else "") + (if (browser) "&platform=browser" else ""))) ?: return null
        val list = objs(a).take(8)
        if (list.isEmpty()) return null
        val text = list.joinToString(" | ") { g ->
            "${g.optString("title")} (${g.optString("genre")}, ${g.optString("platform")}, ${g.optString("release_date").take(4)}): ${g.optString("short_description").take(120)} ${g.optString("game_url")}"
        }
        return Source("Free-to-play games (FreeToGame)", "https://www.freetogame.com/", "Most popular free-to-play games${if (cat.isNotBlank()) " ($cat)" else ""}: $text")
    }

    private val stores = mapOf(
        "1" to "Steam", "2" to "GamersGate", "3" to "Green Man Gaming", "7" to "GOG", "8" to "EA app", "11" to "Humble Store",
        "13" to "Ubisoft Store", "15" to "Fanatical", "21" to "WinGameStore", "23" to "GameBillet", "24" to "Voidu", "25" to "Epic Games Store",
        "27" to "Gamesplanet", "28" to "Gamesload", "29" to "2Game", "30" to "IndieGala", "31" to "Blizzard", "33" to "DLGamer", "34" to "Noctre", "35" to "DreamGame"
    )

    private fun deals(title: String): Source? {
        val found = objs(arr(ok("https://www.cheapshark.com/api/1.0/games?limit=5&title=${encPct(title)}")))
        if (found.isEmpty()) return null
        val first = found.first()
        val sb = StringBuilder("CheapShark (live PC prices, USD): ")
        sb.append(found.joinToString("; ") { g -> "${g.optString("external")} cheapest now $${g.optString("cheapest")}" }).append(". ")
        obj(ok("https://www.cheapshark.com/api/1.0/games?id=${first.optString("gameID")}"))?.let { d ->
            d.optJSONObject("cheapestPriceEver")?.let { c -> sb.append("${first.optString("external")} lowest price ever: $${c.optString("price")} (${utc(c.optLong("date") * 1000, "yyyy-MM-dd")}). ") }
            val ds = objs(d.optJSONArray("deals")).take(6)
            if (ds.isNotEmpty()) sb.append("Current offers: ").append(ds.joinToString("; ") { e ->
                "${stores[e.optString("storeID")] ?: "store ${e.optString("storeID")}"} $${e.optString("price")} (was $${e.optString("retailPrice")}, -${e.optString("savings").toDoubleOrNull()?.roundToLong() ?: 0}%) https://www.cheapshark.com/redirect?dealID=${e.optString("dealID")}"
            }).append('.')
        }
        return Source("Game deals · ${first.optString("external")} (CheapShark)", "https://www.cheapshark.com/", sb.toString())
    }

    private fun chess(kind: String, user: String): Source? = when (kind) {
        "lichess" -> {
            val o = obj(ok("https://lichess.org/api/user/${encPct(user)}"))
            if (o == null) null else {
                val perfs = o.optJSONObject("perfs")
                val ratings = listOf("bullet", "blitz", "rapid", "classical", "correspondence", "puzzle").mapNotNull { k ->
                    perfs?.optJSONObject(k)?.takeIf { it.optInt("games") > 0 || k == "puzzle" }?.let { p -> "$k ${p.optInt("rating")} (${fmt(p.optLong("games"))} games)" }
                }
                Source(
                    "Lichess · ${o.optString("username")}", "https://lichess.org/@/${o.optString("username")}",
                    "Lichess profile of ${o.optString("username")}${if (o.optString("title").isNotBlank()) " (${o.optString("title")})" else ""}: ${ratings.joinToString(", ")}. " +
                        "Total games ${fmt(o.optJSONObject("count")?.optLong("all") ?: 0)}. Joined ${utc(o.optLong("createdAt"), "yyyy-MM-dd")}, last seen ${utc(o.optLong("seenAt"), "yyyy-MM-dd")}."
                )
            }
        }
        "chesscom" -> {
            val o = obj(ok("https://api.chess.com/pub/player/${encPct(user.lowercase(Locale.ROOT))}/stats"))
            if (o == null) null else {
                val parts = listOf("chess_rapid" to "rapid", "chess_blitz" to "blitz", "chess_bullet" to "bullet", "chess_daily" to "daily").mapNotNull { (k, label) ->
                    o.optJSONObject(k)?.let { p ->
                        val rec = p.optJSONObject("record")
                        "$label ${p.optJSONObject("last")?.optInt("rating")} (best ${p.optJSONObject("best")?.optInt("rating") ?: "?"}, W/L/D ${rec?.optInt("win")}/${rec?.optInt("loss")}/${rec?.optInt("draw")})"
                    }
                }
                val tactics = o.optJSONObject("tactics")?.optJSONObject("highest")?.optInt("rating")
                Source("Chess.com · $user", "https://www.chess.com/member/$user", "Chess.com ratings of $user: ${parts.joinToString(", ")}${if (tactics != null && tactics > 0) ", puzzles best $tactics" else ""}.")
            }
        }
        else -> {
            val o = obj(ok("https://lichess.org/api/puzzle/daily"))
            val p = o?.optJSONObject("puzzle")
            if (p == null) null else {
                val pgn = o.optJSONObject("game")?.optString("pgn").orEmpty().split(' ').take(p.optInt("initialPly") + 1).joinToString(" ")
                Source(
                    "Lichess daily puzzle", "https://lichess.org/training/${p.optString("id")}",
                    "Today's Lichess puzzle (rating ${p.optInt("rating")}, themes: ${strs(p.optJSONArray("themes")).joinToString(", ")}). Moves so far: $pgn. " +
                        "Solution in UCI (SECRET: give hints first, reveal only if asked): ${strs(p.optJSONArray("solution")).joinToString(" ")}. Play it at https://lichess.org/training/${p.optString("id")}"
                )
            }
        }
    }

    private fun dnd(n: String, ep: String): Source? {
        val index = n.lowercase(Locale.ROOT).replace("'", "").replace(Regex("[^a-z0-9]+"), "-").trim('-')
        val base = "https://www.dnd5eapi.co/api/2014/$ep"
        var o = obj(ok("$base/$index"))
        if (o == null) {
            val hit = objs(obj(ok("$base?name=${encPct(n)}"))?.optJSONArray("results")).firstOrNull() ?: return null
            o = obj(ok("https://www.dnd5eapi.co" + hit.optString("url"))) ?: return null
        }
        val sb = StringBuilder("D&D 5e SRD entry: ${o.optString("name")}. ")
        when (ep) {
            "spells" -> {
                sb.append("Level ${o.optInt("level")} ${o.optJSONObject("school")?.optString("name")}${if (o.optBoolean("ritual")) " (ritual)" else ""}. ")
                sb.append("Casting time ${o.optString("casting_time")}, range ${o.optString("range")}, components ${strs(o.optJSONArray("components")).joinToString(", ")}")
                o.optString("material").takeIf { it.isNotBlank() }?.let { m -> sb.append(" ($m)") }
                sb.append(", duration ${o.optString("duration")}${if (o.optBoolean("concentration")) " (concentration)" else ""}. ")
                sb.append(strs(o.optJSONArray("desc")).joinToString(" ").take(1100)).append(' ')
                strs(o.optJSONArray("higher_level")).takeIf { it.isNotEmpty() }?.let { h -> sb.append("At higher levels: ${h.joinToString(" ").take(300)} ") }
                sb.append("Classes: ${objs(o.optJSONArray("classes")).joinToString(", ") { c -> c.optString("name") }}.")
            }
            "monsters" -> {
                sb.append("${o.optString("size")} ${o.optString("type")}, ${o.optString("alignment")}. AC ${objs(o.optJSONArray("armor_class")).firstOrNull()?.optInt("value") ?: "?"}, ")
                sb.append("HP ${o.optInt("hit_points")} (${o.optString("hit_dice")}), CR ${o.optString("challenge_rating")} (${fmt(o.optLong("xp"))} XP). ")
                sb.append(listOf("strength", "dexterity", "constitution", "intelligence", "wisdom", "charisma").joinToString(" ") { k -> "${k.take(3).uppercase(Locale.ROOT)} ${o.optInt(k)}" }).append(". ")
                o.optJSONObject("speed")?.let { s -> sb.append("Speed: ${s.keys().asSequence().joinToString(", ") { k -> "$k ${s.optString(k)}" }}. ") }
                objs(o.optJSONArray("special_abilities")).take(4).forEach { s -> sb.append("${s.optString("name")}: ${s.optString("desc").take(200)} ") }
                objs(o.optJSONArray("actions")).take(4).forEach { s -> sb.append("Action ${s.optString("name")}: ${s.optString("desc").take(220)} ") }
            }
            "classes" -> {
                sb.append("Hit die d${o.optInt("hit_die")}. Saving throws: ${objs(o.optJSONArray("saving_throws")).joinToString(", ") { s -> s.optString("name") }}. ")
                sb.append("Proficiencies: ${objs(o.optJSONArray("proficiencies")).joinToString(", ") { s -> s.optString("name") }}. ")
                sb.append("Subclasses (SRD): ${objs(o.optJSONArray("subclasses")).joinToString(", ") { s -> s.optString("name") }}.")
            }
            else -> {
                sb.append(strs(o.optJSONArray("desc")).joinToString(" ").ifBlank { o.optString("desc") }.take(1200))
                o.optString("speed").takeIf { it.isNotBlank() && ep == "races" }?.let { s -> sb.append(" Speed $s.") }
            }
        }
        return Source("D&D 5e · ${o.optString("name")}", "https://www.dnd5eapi.co${o.optString("url")}", sb.toString())
    }

    private fun memes(): Source? {
        val list = objs(arr(ok("https://api.memegen.link/templates/")))
        // The best-known formats first, so they survive when the prompt trims long sources.
        val popular = "drake=Drakeposting(2); db=Distracted Boyfriend(3); cmm=Change My Mind(1); fry=Futurama Fry(2); fine=This is Fine(2); " +
            "rollsafe=Roll Safe(2); spongebob=Mocking Spongebob(2); success=Success Kid(2); mordor=One Does Not Simply(2); wonka=Condescending Wonka(2); " +
            "buzz=X, X Everywhere(2); ds=Daily Struggle(3); gb=Galaxy Brain(4); doge=Doge(2); "
        val ids = if (list.isNotEmpty()) {
            val sb = StringBuilder(popular)
            for (m in list) {
                if (popular.contains(m.optString("id") + "=")) continue
                val item = "${m.optString("id")}=${m.optString("name")}(${m.optInt("lines")}); "
                if (sb.length + item.length > 2400) break
                sb.append(item)
            }
            sb.toString()
        } else "drake=Drakeposting(2); db=Distracted Boyfriend(3); cmm=Change My Mind(1); fry=Futurama Fry(2); fine=This is Fine(2); " +
            "rollsafe=Roll Safe(2); spongebob=Mocking Spongebob(2); success=Success Kid(2); mordor=One Does Not Simply(2); wonka=Condescending Wonka(2); " +
            "buzz=X, X Everywhere(2); ds=Daily Struggle(3); gb=Galaxy Brain(4); doge=Doge(2)"
        return Source(
            "Meme templates (Memegen)", "https://memegen.link/",
            "Free meme maker. Build the image link as https://api.memegen.link/images/TEMPLATE/LINE1/LINE2.png (one path part per text " +
                "line; use - for an empty line). In each line: space = _, a real _ = __, a real - = --, ? = ~q, % = ~p, # = ~h, / = ~s, " +
                "\" = '', & = ~a, new line = ~n. Keep lines short and punchy. Put the finished meme on its own line as ![meme](LINK) and " +
                "offer one alternative. Templates as id=name(text lines): $ids"
        )
    }

    // ---- music, TV & anime

    /** AniList GraphQL: trending / this season / top rated / upcoming lists, or a title search ([search]). */
    fun aniList(search: String?, mode: String): Source? {
        val q = "query(\$s:[MediaSort],\$st:MediaStatus,\$q:String,\$n:Int){Page(perPage:\$n){media(type:ANIME,sort:\$s,status:\$st,search:\$q,isAdult:false){" +
            "title{romaji english} averageScore popularity episodes status season seasonYear format genres siteUrl " +
            "nextAiringEpisode{episode airingAt} description(asHtml:false)}}}"
        val v = JSONObject()
        when {
            search != null -> { v.put("q", search); v.put("s", JSONArray().put("SEARCH_MATCH")); v.put("n", 2) }
            mode == "top" -> { v.put("s", JSONArray().put("SCORE_DESC")); v.put("n", 10) }
            mode == "upcoming" -> { v.put("s", JSONArray().put("POPULARITY_DESC")); v.put("st", "NOT_YET_RELEASED"); v.put("n", 10) }
            mode == "season" -> { v.put("s", JSONArray().put("TRENDING_DESC")); v.put("st", "RELEASING"); v.put("n", 10) }
            else -> { v.put("s", JSONArray().put("TRENDING_DESC")); v.put("n", 10) }
        }
        val body = JSONObject().put("query", q).put("variables", v).toString().toRequestBody("application/json".toMediaType())
        val media = objs(obj(post("https://graphql.anilist.co", body, mapOf("Accept" to "application/json")))?.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media"))
        if (media.isEmpty()) return null
        val text = media.joinToString(" | ") { m ->
            val t = m.optJSONObject("title")
            val title = t?.optString("english")?.takeIf { it.isNotBlank() && it != "null" } ?: t?.optString("romaji").orEmpty()
            val next = m.optJSONObject("nextAiringEpisode")?.let { e -> ", episode ${e.optInt("episode")} airs ${utc(e.optLong("airingAt") * 1000)}" }.orEmpty()
            val desc = if (search != null) " " + plain(m.optString("description")).take(500) else ""
            "$title (${m.optString("format")}, ${m.optString("status").lowercase(Locale.ROOT).replace('_', ' ')}, ${m.optString("season").lowercase(Locale.ROOT)} ${m.optString("seasonYear")}, " +
                "score ${m.optInt("averageScore")}/100, ${m.optInt("episodes").takeIf { it > 0 }?.let { e -> "$e episodes, " }.orEmpty()}${strs(m.optJSONArray("genres")).take(4).joinToString("/")}$next)$desc"
        }
        val label = when { search != null -> search; mode == "top" -> "top rated"; mode == "upcoming" -> "coming soon"; mode == "season" -> "airing this season"; else -> "trending now" }
        return Source("Anime · $label (AniList)", media.first().optString("siteUrl").ifBlank { "https://anilist.co/" }, "AniList, live: $text")
    }

    private fun tv(title: String): Source? {
        val o = obj(ok("https://api.tvmaze.com/singlesearch/shows?q=${encPct(title)}&embed%5B%5D=nextepisode&embed%5B%5D=previousepisode")) ?: return null
        fun ep(e: JSONObject?): String? = e?.let { "S${it.optInt("season")}E${it.optInt("number")} \"${it.optString("name")}\" (${it.optString("airstamp").ifBlank { it.optString("airdate") }.take(16).replace('T', ' ')})" }
        val emb = o.optJSONObject("_embedded")
        val net = o.optJSONObject("network")?.optString("name") ?: o.optJSONObject("webChannel")?.optString("name") ?: "?"
        val sched = o.optJSONObject("schedule")?.let { s -> strs(s.optJSONArray("days")).joinToString("/") + " " + s.optString("time") }.orEmpty().trim()
        val text = "TVMaze, live: ${o.optString("name")} (${strs(o.optJSONArray("genres")).joinToString("/")}) on $net, status ${o.optString("status")}, " +
            "premiered ${o.optString("premiered")}${o.optString("ended").takeIf { it.isNotBlank() && it != "null" }?.let { e -> ", ended $e" }.orEmpty()}, " +
            "rating ${o.optJSONObject("rating")?.optDouble("average")?.takeIf { !it.isNaN() } ?: "?"}/10${if (sched.isNotBlank()) ", airs $sched" else ""}. " +
            (ep(emb?.optJSONObject("previousepisode"))?.let { p -> "Last episode: $p. " } ?: "") +
            (ep(emb?.optJSONObject("nextepisode"))?.let { n -> "Next episode: $n (times in UTC unless noted). " } ?: "No next episode announced yet. ") +
            plain(o.optString("summary")).take(400)
        return Source("TV · ${o.optString("name")} (TVMaze)", o.optString("url").ifBlank { "https://www.tvmaze.com/" }, text)
    }

    private fun music(q: String, mode: String): Source? {
        val url = when (mode) {
            "album", "latest" -> "https://itunes.apple.com/search?media=music&entity=album&limit=25&term=${enc(q)}"
            "artist" -> "https://itunes.apple.com/search?media=music&entity=song&attribute=artistTerm&limit=10&term=${enc(q)}"
            else -> "https://itunes.apple.com/search?media=music&entity=song&limit=6&term=${enc(q)}"
        }
        var list = objs(obj(ok(url))?.optJSONArray("results"))
        if (list.isEmpty()) return null
        if (mode == "latest") list = list.sortedByDescending { it.optString("releaseDate") }
        list = list.take(if (mode == "song") 5 else 8)
        val text = list.joinToString(" | ") { r ->
            if (mode == "album" || mode == "latest") "${r.optString("collectionName")} by ${r.optString("artistName")} (${r.optString("releaseDate").take(10)}, ${r.optInt("trackCount")} tracks, ${r.optString("primaryGenreName")})"
            else "${r.optString("trackName")} by ${r.optString("artistName")} on ${r.optString("collectionName")} (${r.optString("releaseDate").take(10)}, ${r.optString("primaryGenreName")}, " +
                "${r.optLong("trackTimeMillis") / 60000}:${"%02d".format((r.optLong("trackTimeMillis") / 1000) % 60)}) preview: ${r.optString("previewUrl")}"
        }
        val art = list.first().optString("artworkUrl100").replace("100x100", "600x600")
        return Source(
            "Music · $q (iTunes)", list.first().optString("collectionViewUrl").ifBlank { "https://music.apple.com/" },
            "Apple Music / iTunes catalogue, live: $text." + if (art.isNotBlank()) " Cover art: $art . ${showImg(q, art)}" else ""
        )
    }

    private fun video(url: String): Source? {
        val o = obj(
            when {
                url.contains("youtu") -> ok("https://www.youtube.com/oembed?format=json&url=${enc(url)}")
                url.contains("tiktok.com") -> ok("https://www.tiktok.com/oembed?url=${enc(url)}")
                else -> ok("https://noembed.com/embed?url=${enc(url)}")
            }
        ) ?: return null
        if (o.optString("title").isBlank()) return null
        val thumb = o.optString("thumbnail_url")
        return Source(
            "Video · ${o.optString("title").take(80)}", url,
            "The user shared a ${o.optString("provider_name").ifBlank { "video" }} link: \"${o.optString("title")}\" by ${o.optString("author_name").ifBlank { "unknown" }}" +
                " (${o.optString("author_url")}). MAGIN X can't watch videos or read their transcripts: answer from the title, channel and general knowledge and say so " +
                "if the user needs what is actually said in it." + if (thumb.isNotBlank()) " Thumbnail: $thumb" else ""
        )
    }

    // ---- learning & science

    /** (id, title, author) from Project Gutenberg's OPDS search feed. Pure (unit-tested on a real feed). */
    fun parseGutenbergOpds(xml: String): List<Triple<Int, String, String>> = xml.split("<entry>").drop(1).mapNotNull { e ->
        val id = Regex("""<id>[^<]*/ebooks/(\d+)(?:\.opds)?</id>""").find(e)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
        val title = Regex("""<title>([^<]+)</title>""").find(e)?.groupValues?.get(1)?.let { t -> plain(t) } ?: return@mapNotNull null
        val author = Regex("""<content[^>]*>([^<]*)</content>""").find(e)?.groupValues?.get(1)?.let { t -> plain(t) }.orEmpty()
        Triple(id, title, author)
    }.distinctBy { it.first }

    private fun ebooks(q: String): Source? {
        // Gutenberg's own search feed is fast; Gutendex (richer, but often slow) is the fallback.
        if (q.isNotBlank()) {
            val books = ok("https://www.gutenberg.org/ebooks/search.opds/?query=${enc(q)}")?.let { parseGutenbergOpds(it) }.orEmpty().take(6)
            if (books.isNotEmpty()) {
                val text = books.joinToString(" | ") { (id, title, author) ->
                    "$title${if (author.isNotBlank()) " by $author" else ""} — page https://www.gutenberg.org/ebooks/$id, read online " +
                        "https://www.gutenberg.org/ebooks/$id.html.images, EPUB https://www.gutenberg.org/ebooks/$id.epub3.images"
                }
                return Source("Free e-books (Project Gutenberg)", "https://www.gutenberg.org/", "Public-domain books, free and legal to read and share: $text")
            }
        }
        val o = obj(ok("https://gutendex.com/books/?" + if (q.isNotBlank()) "search=${enc(q)}" else "sort=popular")) ?: return null
        val list = objs(o.optJSONArray("results")).take(6)
        if (list.isEmpty()) return null
        val text = list.joinToString(" | ") { b ->
            val f = b.optJSONObject("formats")
            val epub = f?.optString("application/epub+zip").orEmpty()
            val read = f?.keys()?.asSequence()?.firstOrNull { k -> k.startsWith("text/html") }?.let { k -> f.optString(k) }.orEmpty()
            "${b.optString("title")} by ${objs(b.optJSONArray("authors")).joinToString(", ") { a -> a.optString("name") }} " +
                "(${fmt(b.optLong("download_count"))} downloads) — page https://www.gutenberg.org/ebooks/${b.optInt("id")}" +
                (if (read.isNotBlank()) ", read online $read" else "") + (if (epub.isNotBlank()) ", EPUB $epub" else "")
        }
        return Source("Free e-books (Project Gutenberg)", "https://www.gutenberg.org/", "Public-domain books, free and legal to read and share: $text")
    }

    private fun arxiv(q: String, mode: String): Source? {
        val url = if (mode == "id") "https://export.arxiv.org/api/query?id_list=$q" else {
            val stop = setOf("the", "of", "in", "on", "and", "for", "a", "an", "to", "with", "about", "latest", "recent", "new")
            val terms = q.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\d+-]+")).filter { it.length > 1 && it !in stop }.take(6)
            if (terms.isEmpty()) return null
            "https://export.arxiv.org/api/query?max_results=5&sortBy=${if (mode == "new") "submittedDate" else "relevance"}&search_query=" +
                terms.joinToString("+AND+") { w -> "all:" + enc(w) }
        }
        val xml = ok(url) ?: return null
        fun tag(s: String, t: String): String = Regex("(?s)<$t[^>]*>(.*?)</$t>").find(s)?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val entries = Regex("(?s)<entry>(.*?)</entry>").findAll(xml).map { it.groupValues[1] }.toList()
        if (entries.isEmpty()) return null
        val text = entries.joinToString(" | ") { e ->
            val authors = Regex("(?s)<name>(.*?)</name>").findAll(e).map { it.groupValues[1].trim() }.toList()
            val id = tag(e, "id")
            "\"${tag(e, "title")}\" by ${authors.take(3).joinToString(", ")}${if (authors.size > 3) " et al." else ""} (${tag(e, "published").take(10)}) $id — ${tag(e, "summary").take(320)}"
        }
        return Source("Research papers · $q (arXiv)", "https://arxiv.org/", "arXiv results, live (preprints: not all are peer-reviewed): $text")
    }

    private fun doi(d: String): Source? {
        val m = obj(ok("https://api.crossref.org/works/$d"))?.optJSONObject("message") ?: return null
        val title = strs(m.optJSONArray("title")).firstOrNull() ?: return null
        val authors = objs(m.optJSONArray("author")).map { a -> "${a.optString("family")}, ${a.optString("given").take(1)}." }
        val year = m.optJSONObject("issued")?.optJSONArray("date-parts")?.optJSONArray(0)?.optInt(0)?.takeIf { it > 0 }?.toString() ?: "n.d."
        val journal = strs(m.optJSONArray("container-title")).firstOrNull().orEmpty()
        val text = "Crossref record: \"$title\". Authors: ${authors.take(8).joinToString("; ")}${if (authors.size > 8) " et al." else ""}. $journal ($year), " +
            "${m.optString("volume").takeIf { it.isNotBlank() }?.let { v -> "vol. $v, " }.orEmpty()}${m.optString("page").takeIf { it.isNotBlank() }?.let { p -> "pp. $p, " }.orEmpty()}" +
            "publisher ${m.optString("publisher")}, type ${m.optString("type")}, cited by ${m.optInt("is-referenced-by-count")}. https://doi.org/$d . " +
            plain(m.optString("abstract")).take(600).let { ab -> if (ab.isNotBlank()) "Abstract: $ab" else "" }
        return Source("Citation · ${title.take(70)} (Crossref)", "https://doi.org/$d", text)
    }

    /** An Open Graph meta value (og:title, og:image…), whichever order the attributes come in. */
    private fun og(html: String, key: String): String? =
        (Regex("""<meta[^>]+property=["']og:$key["'][^>]*content=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("""<meta[^>]+content=["']([^"']+)["'][^>]*property=["']og:$key["']""", RegexOption.IGNORE_CASE).find(html))
            ?.groupValues?.get(1)?.let { v -> plain(v) }?.takeIf { it.isNotBlank() }

    /** Today's APOD read from NASA's own page, for when the shared DEMO_KEY is rate-limited. Pure (unit-tested on real pages). */
    fun parseApodPage(html: String): Triple<String, String, String>? {
        val ic = RegexOption.IGNORE_CASE
        val title = (Regex("""<title>\s*APOD:\s*[^<]*?\d\s*[-–—]\s*([^<]+?)\s*</title>""", ic).find(html)?.groupValues?.get(1)
            ?: Regex("""</center>\s*<center>\s*<b>\s*([^<]{2,200}?)\s*</b>""", ic).find(html)?.groupValues?.get(1)
            ?: og(html, "title")?.replace(Regex("""^(?:APOD:\s*)?[^-–—]*?\d\s*[-–—]\s*"""), "")
            ?: Regex("""<b>\s*([^<:]{3,200}?)\s*</b>\s*<br>""", ic).find(html)?.groupValues?.get(1))
            ?.replace(Regex("\\s+"), " ")?.trim()
        val img = Regex("""<a\s+href="(image/[^"]+\.(?:jpe?g|png|gif|webp))"""", ic).find(html)?.groupValues?.get(1)
            ?: Regex("""<img\s+src="(image/[^"]+)"""", ic).find(html)?.groupValues?.get(1)
            ?: og(html, "image")?.takeIf { u -> Regex("""\.(?:jpe?g|png|gif|webp)(?:\?|$)""", ic).containsMatchIn(u) }
        val video = Regex("""<iframe[^>]+src="([^"]+)"""", ic).find(html)?.groupValues?.get(1)
            ?: Regex("""<source[^>]+src="([^"]+)"""", ic).find(html)?.groupValues?.get(1)
        // Any layout (NASA also serves a newer page): the text after "Explanation:" up to the next section, else og:description.
        val expl = Regex("""Explanation:\s*</b>([\s\S]{20,6000}?)(?:<p>\s*<center>|Tomorrow's picture|<hr>)""", ic).find(html)?.groupValues?.get(1)
            ?.let { e -> plain(e) }
            ?: plain(html).substringAfter("Explanation:", "").substringBefore("Tomorrow's picture").take(1500).trim().takeIf { it.length > 40 }
            ?: og(html, "description").orEmpty()
        if (title.isNullOrBlank() && expl.isBlank()) return null
        fun absUrl(u: String): String = if (u.startsWith("http")) u else if (u.startsWith("//")) "https:$u" else "https://apod.nasa.gov/apod/$u"
        fun abs(raw: String): String = absUrl(raw.replace("&amp;", "&"))
        val media = when { img != null -> abs(img); video != null -> abs(video); else -> "" }
        return Triple(title.orEmpty().ifBlank { "Astronomy Picture of the Day" }, media, expl)
    }

    private fun apodPage(): Source? {
        val html = ok("https://apod.nasa.gov/apod/astropix.html", mapOf("User-Agent" to BROWSER)) ?: return null
        val (title, media, expl) = parseApodPage(html) ?: return null
        val isImg = Regex("""\.(?:jpe?g|png|gif|webp)$""", RegexOption.IGNORE_CASE).containsMatchIn(media)
        return Source(
            "NASA APOD · $title", "https://apod.nasa.gov/apod/astropix.html",
            "NASA Astronomy Picture of the Day (today): \"$title\". ${expl.take(1200)} " +
                if (isImg) "Image: $media . " + showImg(title, media) else if (media.isNotBlank()) "Today's entry is a video: $media" else ""
        )
    }

    private fun apod(): Source? {
        val o = obj(ok("https://api.nasa.gov/planetary/apod?api_key=DEMO_KEY&thumbs=true"))?.takeIf { it.optString("title").isNotBlank() } ?: return apodPage()
        val img = if (o.optString("media_type") == "image") o.optString("url") else o.optString("thumbnail_url")
        return Source(
            "NASA APOD · ${o.optString("title")}", "https://apod.nasa.gov/apod/astropix.html",
            "NASA Astronomy Picture of the Day for ${o.optString("date")}: \"${o.optString("title")}\"${o.optString("copyright").takeIf { it.isNotBlank() }?.let { c -> " (© ${c.trim()})" }.orEmpty()}. " +
                "${o.optString("explanation").take(1200)} ${if (img.isNotBlank()) "Image: $img . " + showImg(o.optString("title"), img) else "Today's entry is a video: ${o.optString("url")}"}"
        )
    }

    private fun launches(previous: Boolean): Source? {
        val o = obj(ok("https://ll.thespacedevs.com/2.2.0/launch/${if (previous) "previous" else "upcoming"}/?limit=6&mode=list")) ?: return null
        val list = objs(o.optJSONArray("results"))
        if (list.isEmpty()) return null
        val text = list.joinToString(" | ") { l ->
            val status = l.optJSONObject("status")?.optString("name") ?: l.optString("status")
            val provider = l.optString("lsp_name").ifBlank { l.optJSONObject("launch_service_provider")?.optString("name").orEmpty() }
            val where = l.optString("location").ifBlank { l.optJSONObject("pad")?.optJSONObject("location")?.optString("name").orEmpty() }
            "${l.optString("name")} — ${l.optString("net").take(16).replace('T', ' ')} UTC — $status${if (provider.isNotBlank()) " — $provider" else ""}${if (where.isNotBlank()) " — $where" else ""}"
        }
        return Source(
            if (previous) "Recent rocket launches (Launch Library 2)" else "Upcoming rocket launches (Launch Library 2)", "https://thespacedevs.com/",
            "${if (previous) "Most recent" else "Next"} orbital launches worldwide (times can slip; NET = no earlier than): $text"
        )
    }

    private fun math(expr: String, mode: String): Source? {
        val e = when {
            mode.startsWith("derivative:") -> "derivative('$expr', '${mode.substringAfter(':')}')"
            mode == "simplify" -> "simplify('$expr')"
            else -> expr
        }
        val r = ok("https://api.mathjs.org/v4/?precision=14&expr=${encPct(e)}")?.trim() ?: return null
        if (r.isBlank() || r.startsWith("Error")) return null
        return Source("Exact result (math.js)", "https://mathjs.org/", "Computed exactly by math.js just now: $e = $r. Use this number; show the method if it helps.")
    }

    // ---- writing tools

    private fun grammar(text: String): Source? {
        val body = FormBody.Builder().add("text", text).add("language", "auto").add("preferredVariants", "en-US,de-DE,pt-BR").build()
        val o = obj(post("https://api.languagetool.org/v2/check", body, mapOf("Accept" to "application/json"))) ?: return null
        val matches = objs(o.optJSONArray("matches")).take(20)
        val lang = o.optJSONObject("language")?.optString("name").orEmpty()
        val list = matches.mapIndexed { i, m ->
            val off = m.optInt("offset"); val len = m.optInt("length")
            val bad = text.substring(off.coerceIn(0, text.length), (off + len).coerceIn(0, text.length))
            val fix = objs(m.optJSONArray("replacements")).take(3).joinToString(" / ") { r -> r.optString("value") }
            "${i + 1}) \"$bad\" → ${fix.ifBlank { "(rephrase)" }}: ${m.optString("message")}"
        }
        return Source(
            "Grammar check (LanguageTool)", "https://languagetool.org/",
            if (list.isEmpty()) "LanguageTool ($lang) found no grammar or spelling issues. Still check style and clarity yourself."
            else "LanguageTool ($lang) found ${matches.size} issue(s): ${list.joinToString(" ")}. Give the corrected full text first, then the key fixes."
        )
    }

    private fun translate(text: String, to: String): Source? {
        val from = if (text.all { it.code < 128 }) "en" else "Autodetect"
        val o = obj(ok("https://api.mymemory.translated.net/get?q=${encPct(text.take(480))}&langpair=${encPct("$from|$to")}")) ?: return null
        val tr = o.optJSONObject("responseData")?.optString("translatedText").orEmpty()
        if (tr.isBlank() || o.optInt("responseStatus", 200) != 200 || tr.contains("MYMEMORY WARNING")) return null
        return Source(
            "Translation reference (MyMemory)", "https://mymemory.translated.net/",
            "MyMemory translation ($from → $to) of the user's text: \"$tr\". Use it as a reference; give your own natural translation, " +
                "and for Japanese add the reading (romaji) and politeness level when useful."
        )
    }

    private fun words(w: String, kind: String): Source? {
        val q = enc(w.lowercase(Locale.ROOT))
        val url = when (kind) {
            "rhy" -> "https://api.datamuse.com/words?rel_rhy=$q&max=60&md=s"
            "ant" -> "https://api.datamuse.com/words?rel_ant=$q&max=30"
            "syn" -> "https://api.datamuse.com/words?rel_syn=$q&max=40"
            else -> "https://api.datamuse.com/words?ml=$q&max=40"
        }
        var list = objs(arr(ok(url)))
        if (kind == "syn" && list.size < 8) list = list + objs(arr(ok("https://api.datamuse.com/words?ml=$q&max=30")))
        if (kind == "rhy" && list.size < 10) list = list + objs(arr(ok("https://api.datamuse.com/words?rel_nry=$q&max=30&md=s")))
        if (list.isEmpty()) return null
        val text = if (kind == "rhy") {
            list.groupBy { it.optInt("numSyllables") }.toSortedMap().entries.joinToString(" | ") { (n, ws) -> "$n syllable${if (n == 1) "" else "s"}: ${ws.joinToString(", ") { it.optString("word") }}" }
        } else list.joinToString(", ") { it.optString("word") }
        val label = when (kind) { "rhy" -> "Rhymes for"; "ant" -> "Opposites of"; "syn" -> "Synonyms / similar words for"; else -> "Words meaning" }
        return Source("$label \"$w\" (Datamuse)", "https://www.datamuse.com/api/", "$label \"$w\": $text. Pick the ones that fit the user's tone.")
    }

    // ---- world & places

    private data class Geo(val name: String, val lat: Double, val lon: Double, val tz: String)

    private fun geocode(place: String): Geo? {
        objs(obj(ok("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=${encPct(place)}"))?.optJSONArray("results")).firstOrNull()?.let { g ->
            return Geo(listOf(g.optString("name"), g.optString("admin1"), g.optString("country")).filter { it.isNotBlank() }.distinct().joinToString(", "),
                g.optDouble("latitude"), g.optDouble("longitude"), g.optString("timezone"))
        }
        val n = objs(arr(ok("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&q=${encPct(place)}"))).firstOrNull() ?: return null
        return Geo(n.optString("display_name").take(90), n.optString("lat").toDoubleOrNull() ?: return null, n.optString("lon").toDoubleOrNull() ?: return null, "")
    }

    /** One row of the bundled country table (resources/maginx/countries.tsv, world-countries data, ODbL). */
    data class Country(
        val cca2: String, val cca3: String, val name: String, val official: String, val native: String, val capitals: List<String>,
        val region: String, val subregion: String, val languages: List<String>, val currencies: List<String>, val calling: String,
        val area: Long, val borders: List<String>, val demonym: String, val flag: String, val tld: String, val lat: Double, val lng: Double,
        val landlocked: Boolean, val un: Boolean, val alt: List<String>
    )

    /** Parses the tab-separated country table. Pure, so it is unit-tested without Android. */
    fun parseCountries(tsv: String): List<Country> = tsv.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.mapNotNull { line ->
        val p = line.split('\t')
        if (p.size < 21) return@mapNotNull null
        fun l(i: Int): List<String> = p[i].split(';').map { v -> v.trim() }.filter { v -> v.isNotEmpty() }
        Country(
            p[0], p[1], p[2], p[3], p[4], l(5), p[6], p[7], l(8), l(9), p[10], p[11].toLongOrNull() ?: 0L, l(12), p[13], p[14], p[15],
            p[16].toDoubleOrNull() ?: 0.0, p[17].toDoubleOrNull() ?: 0.0, p[18] == "1", p[19] == "1", l(20)
        )
    }.toList()

    /** Bundled with the app (62 KB): country facts work offline and need no key. REST Countries v3.1 was retired in 2026. */
    private val countries: List<Country> by lazy {
        runCatching {
            MoreTools::class.java.classLoader?.getResourceAsStream("maginx/countries.tsv")?.bufferedReader(Charsets.UTF_8)?.use { r -> r.readText() }
        }.getOrNull()?.let { parseCountries(it) }.orEmpty()
    }

    private val countryAlias = mapOf(
        "america" to "US", "the us" to "US", "the usa" to "US", "the states" to "US", "england" to "GB", "scotland" to "GB", "wales" to "GB",
        "britain" to "GB", "the uk" to "GB", "holland" to "NL", "the netherlands" to "NL", "korea" to "KR", "north korea" to "KP",
        "ivory coast" to "CI", "czech republic" to "CZ", "turkey" to "TR", "burma" to "MM", "swaziland" to "SZ", "dr congo" to "CD",
        "drc" to "CD", "uae" to "AE", "the uae" to "AE", "persia" to "IR", "vatican" to "VA", "east timor" to "TL", "cape verde" to "CV"
    )

    /** Finds a country by common or official name, ISO code, alternative spelling or a well-known nickname. */
    fun findCountry(q: String, list: List<Country> = countries): Country? {
        val k = q.trim().trimEnd('?', '.', '!').lowercase(Locale.ROOT)
        if (k.isEmpty()) return null
        countryAlias[k]?.let { code -> return list.firstOrNull { it.cca2 == code } }
        val bare = k.removePrefix("the ").trim()
        return list.firstOrNull { it.name.lowercase(Locale.ROOT) == bare || it.official.lowercase(Locale.ROOT) == bare || it.native.lowercase(Locale.ROOT) == bare }
            ?: list.firstOrNull { bare.length in 2..3 && (it.cca2.equals(bare, true) || it.cca3.equals(bare, true)) }
            ?: list.firstOrNull { c -> c.alt.any { a -> a == bare } }
            ?: list.firstOrNull { bare.length >= 4 && it.name.lowercase(Locale.ROOT).startsWith(bare) }
            ?: list.firstOrNull { bare.length >= 5 && it.name.lowercase(Locale.ROOT).contains(bare) }
    }

    private fun country(n: String): Source? {
        val c = findCountry(n) ?: return null
        // Live population from the World Bank (keyless); the facts above it come from the bundled table.
        val pop = arr(ok("https://api.worldbank.org/v2/country/${c.cca3}/indicator/SP.POP.TOTL?format=json&mrnev=1"))
            ?.optJSONArray(1)?.optJSONObject(0)?.let { o -> o.optLong("value").takeIf { it > 0 }?.let { v -> "Population ${fmt(v)} (World Bank, ${o.optString("date")}). " } }.orEmpty()
        val flagImg = "https://flagcdn.com/w320/${c.cca2.lowercase(Locale.ROOT)}.png"
        val text = "${c.flag} ${c.name}${if (c.official != c.name) " (officially ${c.official})" else ""}${if (c.native.isNotBlank() && c.native != c.name) ", locally ${c.native}" else ""}. " +
            "Capital ${c.capitals.joinToString(", ").ifBlank { "none" }}; ${c.region}${if (c.subregion.isNotBlank()) ", ${c.subregion}" else ""}. $pop" +
            "Area ${fmt(c.area)} km². Languages: ${c.languages.joinToString(", ").ifBlank { "?" }}. Currency: ${c.currencies.joinToString(", ").ifBlank { "?" }}. " +
            "Calling code ${c.calling.ifBlank { "?" }}; internet ${c.tld.ifBlank { "?" }}; people are ${c.demonym.ifBlank { "?" }}. " +
            "Borders: ${c.borders.joinToString(", ").ifBlank { "none (island or isolated)" }}${if (c.landlocked) " (landlocked)" else ""}. " +
            "${if (c.un) "UN member." else "Not a UN member."} If the user asked about the flag, show it: ![flag of ${c.name}]($flagImg)"
        return Source(
            "Country · ${c.name} (world-countries, ODbL · World Bank)",
            "https://www.openstreetmap.org/#map=5/${c.lat}/${c.lng}", text
        )
    }

    private fun time(place: String, sun: Boolean): Source? {
        val g = geocode(place) ?: return null
        if (sun) {
            val o = obj(ok("https://api.open-meteo.com/v1/forecast?latitude=${g.lat}&longitude=${g.lon}&daily=sunrise,sunset,daylight_duration&timezone=auto&forecast_days=2")) ?: return null
            val d = o.optJSONObject("daily") ?: return null
            val days = strs(d.optJSONArray("time"))
            val text = days.indices.joinToString(" ") { i ->
                val hours = (d.optJSONArray("daylight_duration")?.optDouble(i) ?: 0.0) / 3600.0
                "${days[i]}: sunrise ${d.optJSONArray("sunrise")?.optString(i)?.substringAfter('T')}, sunset ${d.optJSONArray("sunset")?.optString(i)?.substringAfter('T')}, " +
                    "daylight ${"%.1f".format(Locale.US, hours)} h."
            }
            return Source("Sunrise & sunset · ${g.name} (Open-Meteo)", "https://open-meteo.com/",
                "Local times for ${g.name} (${o.optString("timezone")}): $text Golden hour is roughly the hour after sunrise and the hour before sunset.")
        }
        val tz = g.tz.ifBlank { return null }
        val zone = TimeZone.getTimeZone(tz)
        val now = Date()
        val local = SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.US).apply { timeZone = zone }.format(now)
        val offMin = zone.getOffset(now.time) / 60000
        val off = "UTC${if (offMin >= 0) "+" else "-"}${"%02d".format(kotlin.math.abs(offMin) / 60)}:${"%02d".format(kotlin.math.abs(offMin) % 60)}"
        return Source("Local time · ${g.name}", "https://www.timeanddate.com/worldclock/", "Current local time in ${g.name}: $local ($tz, $off${if (zone.inDaylightTime(now)) ", daylight saving time" else ""}), from the phone's clock.")
    }

    private fun quakes(place: String): Source? {
        val feed = if (place.isNotBlank()) "2.5_week" else "4.5_day"
        val o = obj(ok("https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/$feed.geojson")) ?: return null
        var list = objs(o.optJSONArray("features")).mapNotNull { f -> f.optJSONObject("properties") }
        if (place.isNotBlank()) list = list.filter { p -> p.optString("place").contains(place, ignoreCase = true) }
        val text = if (list.isEmpty()) {
            if (place.isNotBlank()) "USGS lists no magnitude 2.5+ earthquakes matching \"$place\" in the past 7 days." else "USGS lists no magnitude 4.5+ earthquakes in the past day."
        } else list.take(10).joinToString(" | ") { p ->
            "M${"%.1f".format(Locale.US, p.optDouble("mag"))} ${p.optString("place")} at ${utc(p.optLong("time"))}${if (p.optInt("tsunami") == 1) ", tsunami flag" else ""}" +
                (p.optString("alert").takeIf { it.isNotBlank() && it != "null" }?.let { a -> ", PAGER alert $a" } ?: "")
        }
        return Source("Earthquakes${if (place.isNotBlank()) " · $place" else ""} (USGS)", "https://earthquake.usgs.gov/earthquakes/map/",
            "USGS real-time feed (${if (place.isNotBlank()) "M2.5+, past 7 days" else "M4.5+, past 24 h"}): $text. For warnings follow the local agency (e.g. JMA in Japan).")
    }

    private fun places(q: String): Source? {
        val list = objs(arr(ok("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=3&q=${encPct(q)}")))
        if (list.isEmpty()) return null
        val text = list.joinToString(" | ") { p ->
            val lat = p.optString("lat"); val lon = p.optString("lon")
            "${p.optString("display_name")} (${p.optString("type")}) at $lat, $lon — map https://www.openstreetmap.org/?mlat=$lat&mlon=$lon&zoom=16 · Google Maps https://maps.google.com/?q=$lat,$lon"
        }
        return Source("Place · $q (OpenStreetMap)", "https://www.openstreetmap.org/search?query=${encPct(q)}", "OpenStreetMap Nominatim results: $text. © OpenStreetMap contributors.")
    }

    private fun km(a: Geo, b: Geo): Double {
        val r = 6371.0
        val dLat = Math.toRadians(b.lat - a.lat); val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }

    private fun route(from: String, to: String): Source? {
        val a = geocode(from) ?: return null
        val b = geocode(to) ?: return null
        val straight = km(a, b)
        val sb = StringBuilder("From ${a.name} to ${b.name}: straight-line distance ${"%,.0f".format(Locale.US, straight)} km (${"%,.0f".format(Locale.US, straight * 0.621371)} miles). ")
        val o = obj(ok("https://router.project-osrm.org/route/v1/driving/${a.lon},${a.lat};${b.lon},${b.lat}?overview=false"))
        val r = objs(o?.optJSONArray("routes")).firstOrNull()
        if (o?.optString("code") == "Ok" && r != null) {
            val d = r.optDouble("distance") / 1000.0; val s = r.optDouble("duration")
            sb.append("Driving (OSRM, OpenStreetMap roads, no live traffic): ${"%,.0f".format(Locale.US, d)} km, about ${(s / 3600).toInt()} h ${((s % 3600) / 60).toInt()} min. ")
        } else sb.append("No road route found (sea crossing or no road data). ")
        if (straight > 600) sb.append("A direct flight would take roughly ${"%.1f".format(Locale.US, straight / 800.0 + 0.5)} h in the air. ")
        return Source("Route · $from → $to", "https://www.openstreetmap.org/directions?from=${a.lat},${a.lon}&to=${b.lat},${b.lon}", sb.toString())
    }

    // ---- food & fitness

    private fun ingredients(o: JSONObject, max: Int): String = (1..max).mapNotNull { i ->
        val ing = o.optString("strIngredient$i").trim()
        if (ing.isBlank() || ing == "null") null else "${o.optString("strMeasure$i").trim().takeIf { it != "null" }.orEmpty()} $ing".trim()
    }.joinToString(", ")

    private fun recipes(q: String, mode: String): Source? {
        if (mode == "with") {
            val first = q.split(Regex(",|\\band\\b")).first().trim().replace(' ', '_')
            val meals = objs(obj(ok("https://www.themealdb.com/api/json/v1/1/filter.php?i=${enc(first)}"))?.optJSONArray("meals")).take(12)
            if (meals.isEmpty()) return null
            return Source("Recipes with $q (TheMealDB)", "https://www.themealdb.com/", "Dishes you can make with $first: ${meals.joinToString(", ") { it.optString("strMeal") }}. Ask which one they want the full recipe for.")
        }
        fun meal(s: String): JSONObject? = objs(obj(ok("https://www.themealdb.com/api/json/v1/1/search.php?s=${enc(s)}"))?.optJSONArray("meals")).firstOrNull()
        fun drink(s: String): JSONObject? = objs(obj(ok("https://www.thecocktaildb.com/api/json/v1/1/search.php?s=${enc(s)}"))?.optJSONArray("drinks")).firstOrNull()
        val longest = q.split(' ').maxByOrNull { it.length }.orEmpty()
        if (mode != "drink") {
            val m = meal(q) ?: longest.takeIf { it.length >= 4 && it != q }?.let { meal(it) }
            if (m != null) {
                val img = m.optString("strMealThumb")
                return Source(
                    "Recipe · ${m.optString("strMeal")} (TheMealDB)", m.optString("strSource").takeIf { it.startsWith("http") } ?: "https://www.themealdb.com/meal/${m.optString("idMeal")}",
                    "${m.optString("strMeal")} (${m.optString("strArea")} ${m.optString("strCategory")}). Ingredients: ${ingredients(m, 20)}. " +
                        "Method: ${m.optString("strInstructions").replace(Regex("\\s+"), " ").take(1400)} " +
                        (m.optString("strYoutube").takeIf { it.startsWith("http") }?.let { y -> "Video: $y . " } ?: "") + if (img.isNotBlank()) showImg(m.optString("strMeal"), img) else ""
                )
            }
        }
        val d = drink(q) ?: longest.takeIf { it.length >= 4 && it != q }?.let { drink(it) } ?: return null
        val img = d.optString("strDrinkThumb")
        val alcoholic = d.optString("strAlcoholic")
        return Source(
            "Drink · ${d.optString("strDrink")} (TheCocktailDB)", "https://www.thecocktaildb.com/drink/${d.optString("idDrink")}",
            "${d.optString("strDrink")} ($alcoholic, served in a ${d.optString("strGlass")}). Ingredients: ${ingredients(d, 15)}. Method: ${d.optString("strInstructions").take(800)} " +
                (if (alcoholic.startsWith("Alcoholic")) "Adults only; offer a mocktail version if the user may be under age. " else "") + if (img.isNotBlank()) showImg(d.optString("strDrink"), img) else ""
        )
    }

    private fun food(q: String, code: Boolean): Source? {
        val fields = "product_name,brands,nutriments,nutriscore_grade,nova_group,allergens_tags,quantity,serving_size,image_front_url,code"
        val list = if (code) listOfNotNull(obj(ok("https://world.openfoodfacts.org/api/v2/product/$q.json?fields=$fields"))?.optJSONObject("product"))
        else objs(obj(ok("https://search.openfoodfacts.org/search?q=${enc(q)}&page_size=3&fields=$fields"))?.optJSONArray("hits")).ifEmpty {
            objs(obj(ok("https://world.openfoodfacts.org/cgi/search.pl?search_simple=1&action=process&json=1&page_size=3&fields=$fields&search_terms=${enc(q)}"))?.optJSONArray("products"))
        }
        val good = list.filter { it.optString("product_name").isNotBlank() }
        if (good.isEmpty()) return null
        val text = good.joinToString(" | ") { p ->
            val n = p.optJSONObject("nutriments")
            fun v(k: String): String = n?.optDouble(k)?.takeIf { !it.isNaN() }?.let { d -> "%.1f".format(Locale.US, d) } ?: "?"
            "${p.optString("product_name")}${p.optString("brands").takeIf { it.isNotBlank() }?.let { b -> " ($b)" }.orEmpty()}, ${p.optString("quantity")}: per 100 g " +
                "${v("energy-kcal_100g")} kcal, fat ${v("fat_100g")} g (saturated ${v("saturated-fat_100g")} g), carbs ${v("carbohydrates_100g")} g (sugars ${v("sugars_100g")} g), " +
                "protein ${v("proteins_100g")} g, salt ${v("salt_100g")} g. Nutri-Score ${p.optString("nutriscore_grade").uppercase(Locale.ROOT).ifBlank { "?" }}, NOVA ${p.optString("nova_group").ifBlank { "?" }}. " +
                "Allergens: ${strs(p.optJSONArray("allergens_tags")).joinToString(", ") { it.substringAfter(':') }.ifBlank { "none listed" }}."
        }
        return Source("Nutrition · $q (Open Food Facts)", "https://world.openfoodfacts.org/", "Open Food Facts (crowd-sourced; check the pack): $text")
    }

    private fun workout(cat: String, part: String): Source? {
        val o = obj(ok("https://wger.de/api/v2/exerciseinfo/?language=2&limit=60&category=$cat")) ?: return null
        val names = objs(o.optJSONArray("results")).mapNotNull { e ->
            val tr = objs(e.optJSONArray("translations")).firstOrNull { t -> t.optInt("language") == 2 }
            val n = tr?.optString("name")?.takeIf { it.isNotBlank() } ?: e.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val eq = objs(e.optJSONArray("equipment")).joinToString("/") { q -> q.optString("name") }.ifBlank { "body weight" }
            "$n ($eq)"
        }.distinct().take(16)
        if (names.isEmpty()) return null
        return Source("Exercises · $part (wger)", "https://wger.de/en/exercise/overview/",
            "Exercises for $part from the open wger database: ${names.joinToString(", ")}. Build a safe routine (sets, reps, rest, warm-up) for the user's level.")
    }

    // ---- faith

    private fun quran(ref: String): Source? {
        val list = objs(obj(ok("https://api.alquran.cloud/v1/ayah/$ref/editions/quran-uthmani,en.sahih"))?.optJSONArray("data"))
        if (list.size < 2) return null
        val s = list[0].optJSONObject("surah")
        return Source(
            "Quran $ref · Surah ${s?.optString("englishName")}", "https://quran.com/${ref.replace(':', '/')}",
            "Quran ${s?.optInt("number")}:${list[0].optInt("numberInSurah")} (Surah ${s?.optString("englishName")}, \"${s?.optString("englishNameTranslation")}\"). " +
                "Arabic: ${list[0].optString("text")} — English (Sahih International): ${list[1].optString("text")} Quote it exactly; explain respectfully and mention that tafsir gives fuller context."
        )
    }

    private fun quranSurah(n: String): Source? {
        val list = objs(obj(ok("https://api.alquran.cloud/v1/surah/$n/editions/quran-uthmani,en.sahih"))?.optJSONArray("data"))
        if (list.size < 2) return null
        val ar = objs(list[0].optJSONArray("ayahs")); val en = objs(list[1].optJSONArray("ayahs"))
        val lines = ar.indices.take(30).joinToString(" ") { i -> "(${i + 1}) ${ar[i].optString("text")} — ${en.getOrNull(i)?.optString("text").orEmpty()}" }
        return Source(
            "Quran · Surah ${list[0].optString("englishName")} ($n)", "https://quran.com/$n",
            "Surah ${list[0].optString("englishName")} (\"${list[0].optString("englishNameTranslation")}\"), ${list[0].optInt("numberOfAyahs")} ayat. " +
                "Arabic with English (Sahih International): $lines Quote it exactly; explain respectfully and mention that tafsir gives fuller context."
        )
    }

    private fun bible(ref: String): Source? {
        val o = obj(ok("https://bible-api.com/${enc(ref)}")) ?: return null
        val t = o.optString("text").replace(Regex("\\s+"), " ").trim()
        if (t.isBlank()) return null
        return Source("Bible · ${o.optString("reference")}", "https://bible-api.com/", "${o.optString("reference")} (${o.optString("translation_name")}): \"$t\" Quote it exactly; explain respectfully.")
    }

    private fun prayer(place: String): Source? {
        val today = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
        if (place.isBlank()) {
            val h = obj(ok("https://api.aladhan.com/v1/gToH?date=$today"))?.optJSONObject("data")?.optJSONObject("hijri") ?: return null
            return Source("Hijri date (Aladhan)", "https://aladhan.com/",
                "Today in the Hijri calendar: ${h.optString("day")} ${h.optJSONObject("month")?.optString("en")} ${h.optString("year")} AH. For prayer times, ask the user for their city.")
        }
        val d = obj(ok("https://api.aladhan.com/v1/timingsByAddress/$today?address=${encPct(place)}"))?.optJSONObject("data") ?: return null
        val t = d.optJSONObject("timings") ?: return null
        val h = d.optJSONObject("date")?.optJSONObject("hijri")
        val times = listOf("Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha").joinToString(", ") { k -> "$k ${t.optString(k)}" }
        return Source(
            "Prayer times · $place (Aladhan)", "https://aladhan.com/",
            "Prayer times today in $place (${d.optJSONObject("meta")?.optString("timezone")}, method ${d.optJSONObject("meta")?.optJSONObject("method")?.optString("name")}): $times. " +
                "Hijri date ${h?.optString("day")} ${h?.optJSONObject("month")?.optString("en")} ${h?.optString("year")} AH. Local mosques may differ by a few minutes."
        )
    }

    // ---- developer tools

    private fun dns(host: String, dmarc: Boolean): Source? {
        val types = if (dmarc) listOf("TXT") else listOf("A", "AAAA", "CNAME", "MX", "NS", "TXT")
        val name = if (dmarc) "_dmarc.$host" else host
        val lines = mutableListOf<String>()
        var nx = false
        for (ty in types) {
            val o = obj(ok("https://cloudflare-dns.com/dns-query?name=${enc(name)}&type=$ty", mapOf("Accept" to "application/dns-json"))) ?: continue
            if (o.optInt("Status") == 3) { nx = true; break }
            val ans = objs(o.optJSONArray("Answer")).map { a -> a.optString("data").trim('"') }.filter { it.isNotBlank() }
            if (ans.isNotEmpty()) lines += "$ty: ${ans.take(8).joinToString(", ") { it.take(160) }}"
        }
        if (!nx && lines.isEmpty()) return null
        return Source("DNS · $name (Cloudflare)", "https://cloudflare-dns.com/",
            if (nx) "DNS lookup for $name: NXDOMAIN (the name does not exist)." else "Live DNS records for $name via Cloudflare 1.1.1.1: ${lines.joinToString(" | ")}.")
    }

    private fun ipInfo(ip: String): Source? {
        val g = obj(ok(if (ip.isBlank()) "https://get.geojs.io/v1/ip/geo.json" else "https://get.geojs.io/v1/ip/geo/$ip.json")) ?: return null
        val sb = StringBuilder(if (ip.isBlank()) "The user's public IP (as seen from this phone right now): " else "IP lookup: ")
        sb.append("${g.optString("ip")} — approx. ${listOf(g.optString("city"), g.optString("region"), g.optString("country")).filter { it.isNotBlank() && it != "null" }.joinToString(", ")}, ")
        sb.append("timezone ${g.optString("timezone")}, network ${g.optString("organization_name").ifBlank { g.optString("organization") }} (AS${g.optString("asn")}). IP location is approximate (city level at best). ")
        if (ip.isNotBlank()) {
            val s = obj(ok("https://internetdb.shodan.io/$ip"))
            if (s != null) {
                sb.append("Shodan InternetDB: open ports ${strs(s.optJSONArray("ports")).joinToString(", ").ifBlank { "none seen" }}; hostnames ${strs(s.optJSONArray("hostnames")).take(5).joinToString(", ").ifBlank { "none" }}; ")
                sb.append("tags ${strs(s.optJSONArray("tags")).joinToString(", ").ifBlank { "none" }}; known CVEs ${strs(s.optJSONArray("vulns")).take(10).joinToString(", ").ifBlank { "none listed" }}. ")
            } else sb.append("Shodan InternetDB has no scan data for it. ")
            sb.append("Only scan or test systems you own or are allowed to test.")
        }
        return Source("IP · ${g.optString("ip")}", "https://www.geojs.io/", sb.toString())
    }

    private fun qr(payload: String): Source {
        val url = "https://api.qrserver.com/v1/create-qr-code/?size=480x480&margin=12&data=${encPct(payload)}"
        return Source("QR code (QRServer)", "https://goqr.me/api/",
            "QR code made for: $payload . ${showImg("QR code", url)} Then tell the user what it opens and that any phone camera can scan it; they can long-press to save it.")
    }

    private fun chart(): Source = Source(
        "Chart maker (QuickChart)", "https://quickchart.io/",
        "To draw a chart, put this on its own line: ![chart](https://quickchart.io/chart?w=640&h=400&bkg=white&c=CONFIG) where CONFIG is a compact " +
            "Chart.js v2 config, for example {type:'bar',data:{labels:['Jan','Feb'],datasets:[{label:'Sales',data:[10,14]}]},options:{title:{display:true,text:'Sales'}}}. " +
            "Types: bar, line, pie, doughnut, radar, horizontalBar. Use the user's real numbers only (ask if they gave none) and add a one-line takeaway under the chart."
    )

    private fun avatars(seed: String): Source {
        val s = encPct(seed.ifBlank { "MAGIN X" })
        val styles = listOf("adventurer", "avataaars", "bottts", "pixel-art", "lorelei", "notionists", "fun-emoji", "thumbs")
        return Source(
            "Avatars (DiceBear · RoboHash)", "https://www.dicebear.com/",
            "Avatar images for \"${seed.ifBlank { "MAGIN X" }}\" (same name = same avatar). Show 3 or 4 of these, each on its own line as ![style](link), then offer more: " +
                styles.joinToString(" ") { st -> "$st: https://api.dicebear.com/9.x/$st/png?size=256&seed=$s" } +
                " robot: https://robohash.org/$s.png?size=256x256 monster: https://robohash.org/$s.png?size=256x256&set=set2 . Free to use (check each style's licence for commercial use)."
        )
    }

    private fun btc(): Source? {
        val f = obj(ok("https://mempool.space/api/v1/fees/recommended")) ?: return null
        val height = ok("https://mempool.space/api/blocks/tip/height")?.trim().orEmpty()
        val mp = obj(ok("https://mempool.space/api/mempool"))
        val fast = f.optInt("fastestFee")
        return Source(
            "Bitcoin network (mempool.space)", "https://mempool.space/",
            "Live Bitcoin fee rates (sat/vB): next block $fast, ~30 min ${f.optInt("halfHourFee")}, ~1 h ${f.optInt("hourFee")}, economy ${f.optInt("economyFee")}, minimum ${f.optInt("minimumFee")}. " +
                "A typical 1-input 2-output transaction is about 140 vB, so next-block costs about ${fmt(fast * 140L)} sats. " +
                (if (height.isNotBlank()) "Block height $height. " else "") +
                (mp?.let { m -> "Mempool: ${fmt(m.optLong("count"))} unconfirmed transactions. " } ?: "") + "Not financial advice."
        )
    }
}
