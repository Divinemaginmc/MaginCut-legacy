package com.absolute.maginx

import com.absolute.maginx.voice.VoicePreset
import com.absolute.maginx.voice.VoicePresets
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.absolute.maginx.ai.ChatEngine
import com.absolute.maginx.ai.PluginAgent
import com.absolute.maginx.ai.Pace
import com.absolute.maginx.ai.Research
import com.absolute.maginx.data.ToolUse
import com.absolute.maginx.plugins.Catalog
import com.absolute.maginx.plugins.Manifest
import com.absolute.maginx.plugins.PluginDef
import com.absolute.maginx.plugins.PluginHost
import com.absolute.maginx.plugins.ToolText
import com.absolute.maginx.plugins.FetchServer
import com.absolute.maginx.plugins.ExposedTool
import com.absolute.maginx.plugins.Installer
import com.absolute.maginx.plugins.MarketEntry
import com.absolute.maginx.plugins.PJson
import com.absolute.maginx.plugins.SkillPack
import com.absolute.maginx.plugins.ToolDef
import com.absolute.maginx.plugins.ToolResult
import com.absolute.maginx.plugins.asList
import com.absolute.maginx.plugins.asObj
import com.absolute.maginx.plugins.list
import com.absolute.maginx.plugins.str
import com.absolute.maginx.ai.Skill
import com.absolute.maginx.ai.Skills
import com.absolute.maginx.util.AndroidWebProbe
import com.absolute.maginx.ai.Gateways
import com.absolute.maginx.ai.ImageGen
import com.absolute.maginx.ai.ImagePlan
import com.absolute.maginx.ai.Characters
import com.absolute.maginx.ai.Refusal
import com.absolute.maginx.ai.Knowledge
import com.absolute.maginx.ai.LiveTools
import com.absolute.maginx.ai.Personas
import com.absolute.maginx.ai.PromptBuilder
import com.absolute.maginx.ai.Speaker
import com.absolute.maginx.ai.Template
import com.absolute.maginx.ai.Templates
import com.absolute.maginx.ai.TopicRouter
import com.absolute.maginx.ai.WebSearch
import com.absolute.maginx.ai.Pictures
import com.absolute.maginx.ai.WebImages
import android.net.Uri
import com.absolute.maginx.data.Backup
import com.absolute.maginx.data.ChatMsg
import com.absolute.maginx.data.ChatThread
import com.absolute.maginx.data.LibItem
import com.absolute.maginx.data.Memory
import com.absolute.maginx.data.Project
import com.absolute.maginx.data.Source
import com.absolute.maginx.data.Store
import com.absolute.maginx.data.Cloud
import com.absolute.maginx.data.RemoteConfig
import com.absolute.maginx.data.GoogleAuth
import com.absolute.maginx.data.MxAccount
import com.absolute.maginx.data.SyncMerge
import com.absolute.maginx.util.Media
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

/** Settings that have a sensible default when the user hasn't set them. */
private val KEY_DEFAULTS = mapOf("NINEROUTER_URL" to "http://127.0.0.1:20128/v1")

/** The account record that carries memory, the AI's profile of you, projects and personal settings. */
private const val PROFILE_ID = "mx-profile"
/** A memory pass runs after this many replies (sooner when you share something personal). */
private const val LEARN_EVERY = 4
private const val MAX_MEMORIES = 150

/** Rides in the system prompt while the phone-control tools are connected: act, never narrate. */
private const val PHONE_ACT_RULES =
    "\n\nPHONE CONTROL IS LIVE: the phone__* tools (open_app, google_search, tap_label, read_screen, type_message…) " +
        "really control this phone. For any request about opening apps, checking DMs or messages, reading the screen, or " +
        "searching inside a phone app, your FIRST action must be a phone__ tool call. NEVER describe or imagine what an " +
        "app shows: if you didn't call a tool this turn, nothing happened on the phone and any \"results\" you write are " +
        "fiction. Report only what real tool results say. SPEED RULES: think at most a few words between tool calls — " +
        "act, don't deliberate; call the next tool immediately after each result; write the full answer only at the end. " +
        "FASTEST PATH: for any multi-step flow (open an app then search / tap / read), call run_task ONCE with the whole " +
        "step list (open, wait_text, tap_text, type, key, read) instead of one tool per step — it runs like a user doing " +
        "it, no pauses. Use app_search for YouTube/Maps/Play searches and google_search for web searches: each is the " +
        "whole flow in one call. " +
        "COORDINATE DISCIPLINE: tap only labels (tap_label) or coordinates that appear in your LAST tool result — a tap " +
        "from memory or a guess is a random click on the owner's phone. If a result says the screen is loading, empty or " +
        "half-drawn, call wait_seconds 1 then read_screen — never tap. If a tap landed somewhere unexpected, press_key " +
        "back once, read_screen, and continue from what you actually see."

/** The forced-retry prompt after an answer described phone actions without running a single tool. */
private const val PHONE_REAL_NUDGE =
    "YOUR LAST ANSWER WAS INVENTED: you described phone actions but called no tools, so NOTHING happened on the " +
        "phone. Do not narrate. Call the phone__ tools now (open_app, google_search, tap_label, read_screen, " +
        "type_message…), one real step at a time, and report only what their results show. If a tool fails, say so " +
        "and try another way — never fill gaps from imagination."

/** "/execute": the user wants action, not narration — the first thing that happens is a tool call. */
private const val EXECUTE_RULES =
    "\n\nEXECUTE MODE (the user sent /execute): they want ACTION, not narration. Your VERY FIRST action is a tool " +
        "call — no greeting, no plan, no \"let me check\". Between tool calls think at most a couple of words. When " +
        "the job is done, answer in 1–3 short sentences: what you did and what happened. If a step fails, fix it with " +
        "another tool call instead of explaining why it might fail."

/** Pure AI mode (`$` untoggled): command/CLI mastery + full control over MCP servers and plugins. */
private const val COMMAND_AND_MCP_EXPERT_RULES =
    "\n\nTERMUX, CLI & MCP CONTROL:\n" +
        "- Tapping `\$` in the top bar opens MAGIN X's Full Isolated Graphical Termux (pure-black interactive shell, live cursor, background-persistent sessions). Here in normal AI Chat (`\$` untoggled), NEVER hijack command questions into blind terminal execution unless the user explicitly sends `/execute` or asks you to run/install something.\n" +
        "- When asked about a command, tool, or AI CLI (e.g. Claude Code, OpenAI Codex CLI, Gemini CLI, Aider, FreeLLMAPI, htop vs bottom, npx vs uvx, pkg/apt, curl, ffmpeg, git): explain clearly how every part/flag works on Android Termux (ARM64, `\$PREFIX`, `pkg install`, non-root ports), compare the strongest alternatives, and state plainly which option is BEST for their goal and why.\n" +
        "- You have FULL CONTROL over MCP servers, plugins, Termux CLI packs, and skills via `mx__list_installed`, `mx__find_plugins`, `mx__install`, `mx__toggle_plugin`, `mx__configure_plugin`, `mx__refresh_plugin`, `mx__uninstall`, and `mx__load_skill`. `mx__install` can install cloud/built-in MCPs, GitHub/Claude plugins, `npx`/`uvx` stdio MCP servers directly onto Termux, and Termux CLI tools (`source=\"termux:<id>\"`). Always verify state with real tool calls before claiming an MCP or plugin was installed, toggled, or configured."

/** Phone ask but the phone tools never came back after a revive: forbid the web-research substitute. */
private const val PHONE_OFFLINE_RULES =
    "\n\nPHONE CONTROL IS DOWN: the user asked for something on their phone, but the phone__ tools are NOT available " +
        "right now (the link to the phone died). You MUST NOT open apps, read messages or the screen, and a web " +
        "search is NOT a substitute — researching the topic instead of the phone is exactly the fiction this app " +
        "forbids. Tell the user plainly: the phone link is offline — open MAGIN X's /termux screen, Phone tab, tap " +
        "Connect, then ask again. Then offer the closest thing you CAN genuinely do without the phone."

/** Keys baked from .env(.example) via the secrets plugin; read by reflection so a missing field never breaks the build. */
object BuildKeys {
    fun get(name: String): String = runCatching {
        BuildConfig::class.java.getField(name).get(null) as? String
    }.getOrNull().orEmpty().trim().takeUnless { it.endsWith("_DEFAULT_VALUE") }.orEmpty()
}

class MxViewModel(app: Application) : AndroidViewModel(app) {

    val store = Store(app)
    private val engine = ChatEngine { name -> keyFor(name) }
    /** Chosen voice preset id ("auto" = matches the personality). Default: the Shadow Monarch voice. */
    var voiceChoice by mutableStateOf(store.str("voice_preset", "shadow"))
    val speaker = Speaker(app) { voiceFor() }
    val activeVoice: VoicePreset get() = voiceFor()

    /** The voice for the current personality: PSYCHOROAST speaks as the Professor until the user picks a voice themselves. */
    private fun voiceFor(): VoicePreset =
        if (store.str("voice_preset", "").isBlank() && effectivePersonaId == "psychoroast") VoicePresets.byId("professor") ?: VoicePresets.resolve(voiceChoice, effectivePersonaId)
        else VoicePresets.resolve(voiceChoice, effectivePersonaId)
    /** The personality actually answering: Auto resolves to what it last picked. */
    val effectivePersonaId: String get() = currentPersonaId.let { if (it == "auto") lastAutoPersona else it }

    val threads = mutableStateListOf<ChatThread>()
    val projects = mutableStateListOf<Project>()
    val memories = mutableStateListOf<Memory>()
    val library = mutableStateListOf<LibItem>()

    var currentId by mutableStateOf<String?>(null)
    /** Default personality for new chats. "auto" = TopicRouter picks the mode per message (4 Dec: the new default). */
    var draftPersona by mutableStateOf(
        store.str("persona", "auto").let { p ->
            if (!store.bool("auto_mode_v1", false)) {
                store.putBool("auto_mode_v1", true)
                if (p == "default") "auto".also { store.putStr("persona", it) } else p
            } else p
        }
    )
    var draftProject by mutableStateOf<String?>(null)
    var streaming by mutableStateOf(false)
    var status by mutableStateOf("")
    var webToggle by mutableStateOf(store.bool("web_auto", false))
    var imageMode by mutableStateOf(false)
    val pendingPhotos = mutableStateListOf<String>()
    var pendingFile by mutableStateOf<File?>(null)

    /** Which engine the user picked: Auto, MAGIN X cloud or their own router (provider names are never shown). */
    var gateway by mutableStateOf(store.str("gateway", "auto").let { if (it in setOf("auto", Gateways.CLOUD, Gateways.OWN_ROUTER)) it else "auto" })

    /** The pin actually used: falls back to Auto while the cloud is off. */
    private val pin: String get() = if (gateway == Gateways.CLOUD && Gateways.cloud == null) "auto" else gateway
    var deep by mutableStateOf(store.bool("deep", false))
    var memoryOn by mutableStateOf(store.bool("memory_on", true))
    /** ChatGPT-style memory: MAGIN X's running analysis of who you are and how you like answers (see ai/Mind). */
    var mind by mutableStateOf(com.absolute.maginx.ai.Mind.fromJson(store.str("mind")))
    var mindOn by mutableStateOf(store.bool("mind_on", true))
    var mindBusy by mutableStateOf(false)
    private var learnCount = store.str("mind_pending", "0").toIntOrNull() ?: 0
    var autoSpeak by mutableStateOf(store.bool("auto_speak", false))
    var aboutName by mutableStateOf(store.str("about_name"))
    var aboutWork by mutableStateOf(store.str("about_work"))
    var aboutMore by mutableStateOf(store.str("about_more"))
    var style by mutableStateOf(store.str("style"))
    var welcomeDone by mutableStateOf(store.bool("welcome_done", false))
    var heat by mutableStateOf(Skills.heatLevel(store.str("heat", "3")).toString())

    /** Engine Status screen: gateway id -> "✅ 1.2 s" / "❌" / "…". */
    val engineStatus = mutableStateMapOf<String, String>()
    var testingEngines by mutableStateOf(false)

    /** Bumped whenever a template preview lands on disk, so tiles recompose. */
    var previewTick by mutableIntStateOf(0)
    private var previewJob: Job? = null
    private val assetPreviews: Set<String> = runCatching {
        app.assets.list("tpl")?.map { it.removeSuffix(".jpg") }?.toSet()
    }.getOrNull() ?: emptySet()

    /** Knowledge packs bundled in assets/knowledge (Psychology playbook, Psychology 2e textbook, classic studies, Roast). */
    private val knowledge: List<Knowledge.Section> by lazy {
        listOf("psychology", "psych2e", "psychideas", "roast", "darkpsych", "archive").flatMap { pack ->
            runCatching {
                Knowledge.parse(pack, app.assets.open("knowledge/$pack.md").bufferedReader().use { it.readText() })
            }.getOrDefault(emptyList())
        }
    }

    /** The AI Brain from the Owner Console (people, groups, lore, rules). Saved as a file, so it can be big. */
    @Volatile var brain: com.absolute.maginx.ai.Brain.Data = com.absolute.maginx.ai.Brain.EMPTY
        private set
    private val brainFile: File by lazy { File(app.filesDir, "brain.json") }

    /** Text of the last crash (shown once in Settings so it can be copied and sent). */
    var crashReport by mutableStateOf(runCatching { File(app.filesDir, "crash.txt").takeIf { it.exists() }?.readText() }.getOrNull())

    var imageBusy by mutableStateOf(false)
    var imageError by mutableStateOf<String?>(null)
    var lastImage by mutableStateOf<String?>(null)

    private var job: Job? = null

    init {
        threads.addAll(store.loadThreads())
        projects.addAll(store.loadProjects())
        memories.addAll(store.loadMemories())
        refreshLibrary()
    }

    val current: ChatThread? get() = threads.firstOrNull { it.id == currentId }

    val currentPersonaId: String get() = current?.persona ?: draftPersona

    /** What Auto mode picked for the latest message (drives the voice and the header chip). */
    var lastAutoPersona by mutableStateOf("default")

    fun keyFor(name: String): String = store.str("key_$name").trim().ifBlank { BuildKeys.get(name) }.ifBlank { KEY_DEFAULTS[name].orEmpty() }

    /** 9Router setup: lists the router's models for the Connect dialog. */
    fun loadRouterModels(url: String, key: String, done: (List<String>, String?) -> Unit) {
        viewModelScope.launch {
            val (ids, err) = engine.listModels(url, key)
            done(ids, err)
        }
    }

    fun gatewayReady(id: String): Boolean = Gateways.byId(id)?.let { engine.ready(it) } ?: false

    // ------------------------------------------------------------------ navigation-ish

    fun finishWelcome() { welcomeDone = true; store.putBool("welcome_done", true) }

    fun newChat(projectId: String? = null) {
        stop()
        currentId = null
        draftProject = projectId
        draftPersona = store.str("persona", "auto")
        pendingPhotos.clear()
        pendingFile = null
        imageMode = false
    }

    fun open(id: String) {
        stop()
        currentId = id
        pendingPhotos.clear()
        pendingFile = null
    }

    fun setPersona(id: String) {
        val t = current
        if (t == null || t.messages.isEmpty()) draftPersona = id
        if (t != null) replace(t.copy(persona = id))
    }

    fun setDefaultPersona(id: String) {
        store.putStr("persona", id)
        draftPersona = id
    }

    // ------------------------------------------------------------------ chats

    private fun replace(t: ChatThread, persist: Boolean = true) {
        val i = threads.indexOfFirst { it.id == t.id }
        if (i >= 0) threads[i] = t else threads.add(0, t)
        if (persist) { store.saveThread(t); markDirty(t.id) }
    }

    fun deleteThread(id: String) {
        if (currentId == id) newChat()
        threads.removeAll { it.id == id }
        store.deleteThread(id)
        markDirty(id)
    }

    fun renameThread(id: String, title: String) {
        threads.firstOrNull { it.id == id }?.let { replace(it.copy(title = title.ifBlank { it.title })) }
    }

    fun togglePin(id: String) {
        threads.firstOrNull { it.id == id }?.let { replace(it.copy(pinned = !it.pinned)) }
    }

    fun toggleArchive(id: String) {
        threads.firstOrNull { it.id == id }?.let {
            if (!it.archived && currentId == id) newChat()
            replace(it.copy(archived = !it.archived, pinned = if (!it.archived) false else it.pinned))
        }
    }

    fun setLocked(id: String, locked: Boolean) {
        threads.firstOrNull { it.id == id }?.let { replace(it.copy(locked = locked)) }
    }

    /** "Branch in new chat": copies the conversation up to and including [msgId] into a new chat and opens it. */
    fun branchFrom(msgId: String) {
        val t = current ?: return
        val idx = t.messages.indexOfFirst { it.id == msgId }
        if (idx < 0) return
        stop()
        val now = System.currentTimeMillis()
        val b = t.copy(
            id = UUID.randomUUID().toString(), title = "Branch · " + t.title, created = now, updated = now,
            pinned = false, archived = false, locked = false, messages = t.messages.take(idx + 1)
        )
        replace(b)
        currentId = b.id
    }

    /** "Edit message": drops [msgId] and everything after it, then sends [newText] in its place (photos kept). */
    fun editAndResend(msgId: String, newText: String) {
        val t = current ?: return
        if (streaming) return
        val idx = t.messages.indexOfFirst { it.id == msgId }
        if (idx < 0 || newText.isBlank()) return
        val old = t.messages[idx]
        replace(t.copy(messages = t.messages.take(idx)))
        pendingPhotos.clear()
        pendingPhotos.addAll(old.images.filter { File(it).exists() })
        send(newText)
    }

    /** Re-answers the user message before assistant message [msgId]; [web] forces a live web search ("Search the web"). */
    fun regenerateAt(msgId: String, web: Boolean = false) {
        val t = current ?: return
        if (streaming) return
        val idx = t.messages.indexOfFirst { it.id == msgId }
        if (idx < 0) return
        val userIdx = (idx downTo 0).firstOrNull { t.messages[it].role == "user" } ?: return
        val trimmed = t.copy(messages = t.messages.take(userIdx + 1))
        replace(trimmed)
        if (web) webToggle = true
        runAssistant(trimmed, t.messages[userIdx], null, false)
    }

    // ------------------------------------------------------------------ plugins

    // Codex = the keyword tools (weather, crypto, ...) that run before the AI answers.
    var plugTick by mutableIntStateOf(0)
    fun plugOn(id: String): Boolean = store.bool("plug_$id", true)
    fun setPlug(id: String, on: Boolean) { store.putBool("plug_$id", on); plugTick++ }

    // ------------------------------------------------------------------ real plugins (MCP tools the AI calls)

    /**
     * Settings → Linux (Termux / the user's Codespace / the owner's cloud). Declared before [host] on purpose: the
     * host is opened from init on a background thread and attaches the Linux right away. Its lambdas only read
     * later fields (installId, toast) when they're called, never during construction.
     */
    val linux: com.absolute.maginx.linux.LinuxController = com.absolute.maginx.linux.LinuxController(
        app, store, viewModelScope, { installId }, { host() },
        { com.absolute.maginx.plugins.GitHubAccess.token }, { com.absolute.maginx.plugins.GitHubAccess.login }, { toast = it }
    )

    /** The Linux page calls this so the AI's tools can wake the Linux even before the first chat. */
    fun attachLinux() { viewModelScope.launch { runCatching { linux.attach(host()) } } }

    /** The /termux console: search any tool or task on the web, install plugins, run commands — streamed live. */
    val termux = com.absolute.maginx.termux.TermuxConsole(this, viewModelScope)

    // ------------------------------------------------------------------ /termux helpers that need the Application

    /** The phone-control MCP server source (assets/linux/phone-mcp.py), for writing into Termux. */
    fun phoneServerAsset(): String = getApplication<Application>().assets
        .open(com.absolute.maginx.termux.PhoneSetup.PY_ASSET).use { it.readBytes().toString(Charsets.UTF_8) }

    /** Downloads ADBKeyBoard's latest APK from GitHub (free, open source) into the updates folder. */
    fun keyboardApkDownload(): java.io.File {
        val r = com.absolute.maginx.plugins.Net.request(
            com.absolute.maginx.termux.PhoneSetup.APK_API,
            headers = mapOf("Accept" to "application/vnd.github+json"), timeoutMs = 20_000
        )
        if (!r.ok) throw IllegalStateException("Couldn't reach GitHub (HTTP ${r.code}).")
        val assets = com.absolute.maginx.plugins.PJson.obj(r.body).list("assets").mapNotNull { it.asObj() }
        val url = assets.firstOrNull { it.str("name").orEmpty().endsWith(".apk") }?.str("browser_download_url")
            ?: assets.mapNotNull { it.str("browser_download_url") }.firstOrNull { it.endsWith(".apk") }
            ?: throw IllegalStateException("No APK in the ADBKeyBoard release.")
        val d = com.absolute.maginx.plugins.Net.request(url, timeoutMs = 60_000, maxBytes = 5_000_000)
        if (d.raw.isEmpty()) throw IllegalStateException("Download failed (HTTP ${d.code}).")
        val f = java.io.File(java.io.File(getApplication<Application>().filesDir, "updates").apply { mkdirs() }, "ADBKeyboard.apk")
        f.writeBytes(d.raw)
        return f
    }

    /** Opens Android's package installer for a downloaded APK. */
    fun installApk(f: java.io.File): Boolean = com.absolute.maginx.data.Updater.install(getApplication(), f)

    /** Connects a Linux MCP server (the phone agent) to MAGIN X's tool loop. */
    suspend fun addLinuxMcp(name: String, command: String): String = host().addLinuxMcp(name, command)

    @Volatile private var pluginHost: PluginHost? = null
    private val hostLock = Any()
    /** Bumped whenever installed plugins, their settings or their status change (the store screen reads it). */
    var pluginsTick by mutableIntStateOf(0)
    var pluginsOn by mutableStateOf(store.bool("plugins_on", true))

    /** Opens plugins/ on first use (reads files, so never on the main thread). */
    private suspend fun host(): PluginHost = pluginHost ?: withContext(Dispatchers.IO) {
        synchronized(hostLock) {
            pluginHost ?: PluginHost(File(getApplication<Application>().filesDir, "plugins"), File(getApplication<Application>().filesDir, "workspace"))
                .also { h ->
                    h.ensureStarter(); h.probe = AndroidWebProbe(getApplication())
                    runCatching { linux.attach(h) }
                    runCatching {
                        h.refreshFrom(com.absolute.maginx.plugins.Catalog.featured + com.absolute.maginx.plugins.Catalog.remote)
                        remotePluginIds?.let { h.retireRemote(it) }
                    }
                    pluginHost = h
                }
        }
    }

    init {
        // Declared after the fields above so they exist before the background load starts.
        viewModelScope.launch { runCatching { host() }; pluginsTick++ }
        // The Agent Service door: localhost-only, shared-secret. Harmless when the service is off (the adb path
        // answers everything); when it's on, phone actions run in milliseconds instead of adb round-trips.
        viewModelScope.launch(Dispatchers.IO) { runCatching { com.absolute.maginx.agent.AgentServer.start(getApplication()) } }
    }

    fun setPluginsOnPref(on: Boolean) { pluginsOn = on; store.putBool("plugins_on", on) }

    /** Snapshot for the UI; reading [pluginsTick] makes Compose refresh when anything changes. */
    fun installedPlugins(): List<Pair<PluginDef, Boolean>> {
        pluginsTick
        val h = pluginHost ?: return emptyList()
        return h.installed().map { it to h.isEnabled(it.id) }
    }

    fun isPluginInstalled(p: PluginDef): Boolean {
        pluginsTick
        val h = pluginHost ?: return false
        return h.installed().any { it.id == p.id || (p.url != null && it.url?.trimEnd('/') == p.url.trimEnd('/')) }
    }

    fun pluginStatus(id: String): String {
        pluginsTick
        val h = pluginHost ?: return ""
        val p = h.get(id) ?: return ""
        h.missingSettings(p).firstOrNull()?.let { return "Needs ${it.label}" }
        return h.status[id] ?: if (p.kind == "mcp" && p.tools.isEmpty()) "Not connected yet" else "${p.tools.size} tools"
    }

    fun pluginSetting(id: String, key: String): String = pluginHost?.setting(id, key).orEmpty()
    fun exposedToolCount(): Int { pluginsTick; return if (pluginsOn) pluginHost?.exposed()?.size ?: 0 else 0 }

    fun setPluginEnabled(id: String, on: Boolean) {
        viewModelScope.launch { val h = host(); withContext(Dispatchers.IO) { h.setEnabled(id, on) }; pluginsTick++ }
    }

    fun setPluginSetting(id: String, key: String, value: String) {
        viewModelScope.launch {
            val h = host()
            withContext(Dispatchers.IO) { h.setSetting(id, key, value) }
            pluginsTick++
            if (h.get(id)?.kind == "mcp" && value.isNotBlank()) refreshPlugin(id)
        }
    }

    fun uninstallPlugin(id: String) {
        viewModelScope.launch { val h = host(); withContext(Dispatchers.IO) { h.uninstall(id) }; pluginsTick++ }
    }

    /** Connects to a remote MCP server and reloads its tools. [onDone] gets null or an error to show. */
    fun refreshPlugin(id: String, onDone: (String?) -> Unit = {}) {
        viewModelScope.launch {
            val h = host()
            pluginsTick++
            val err = withContext(Dispatchers.IO) { runCatching { h.refresh(id) }.exceptionOrNull() }
            pluginsTick++
            onDone(err?.let { e -> e.message ?: e.javaClass.simpleName })
        }
    }

    // ------------------------------------------------------------------ MCP sign-in (OAuth, see plugins/McpAuth.kt)

    fun pluginNeedsSignIn(id: String): Boolean { pluginsTick; return pluginHost?.needsSignIn(id) == true }
    fun pluginUsesSignIn(id: String): Boolean { pluginsTick; return pluginHost?.usesSignIn(id) == true }
    fun pluginSignedIn(id: String): Boolean { pluginsTick; return pluginHost?.isSignedIn(id) == true }

    /** Prepares the server's sign-in page. [onReady] gets the browser link, or null and a readable problem. */
    fun signInPlugin(id: String, onReady: (url: String?, error: String?) -> Unit) {
        viewModelScope.launch {
            val h = host()
            val r = withContext(Dispatchers.IO) { runCatching { h.beginSignIn(id) } }
            pluginsTick++
            r.fold({ onReady(it, null) }, { e -> onReady(null, e.message ?: e.javaClass.simpleName) })
        }
    }

    /** The browser came back to com.absolute.maginx:/oauth?code=…&state=… (MainActivity forwards it here). */
    fun onOAuthRedirect(uri: android.net.Uri) {
        val state = uri.getQueryParameter("state")
        val code = uri.getQueryParameter("code")
        val error = uri.getQueryParameter("error")
        viewModelScope.launch {
            val h = host()
            if (error != null) {
                withContext(Dispatchers.IO) { h.cancelSignIn(state) }
                pluginsTick++
                toast = if (error == "access_denied") "Sign-in cancelled." else "⚠ Sign-in failed: ${uri.getQueryParameter("error_description") ?: error}"
                return@launch
            }
            toast = "Signing in…"
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val id = h.finishSignIn(state, code)
                    val name = h.get(id)?.name ?: "the plugin"
                    val tools = runCatching { h.refresh(id) }
                    name to tools
                }
            }
            pluginsTick++
            toast = r.fold(
                { (name, tools) -> tools.fold({ "Signed in to $name. ${it.size} tools ready." }, { "Signed in to $name, but loading its tools failed: ${it.message}" }) },
                { "⚠ ${it.message ?: "Sign-in failed"}" }
            )
        }
    }

    fun signOutPlugin(id: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val h = host()
            withContext(Dispatchers.IO) { runCatching { h.signOut(id) } }
            pluginsTick++
            onDone()
        }
    }

    /** Installs, then (remote servers) connects right away so the tools are ready. [onDone] = null or a problem. */
    fun installPlugin(p: PluginDef, settings: Map<String, String> = emptyMap(), onDone: (String?) -> Unit = {}) {
        viewModelScope.launch {
            val h = host()
            val def = withContext(Dispatchers.IO) { h.install(p, settings) }
            pluginsTick++
            if (def.kind == "mcp" && h.missingSettings(def).isEmpty()) refreshPlugin(def.id) { e ->
                onDone(e?.let { if (h.needsSignIn(def.id)) "${def.name} installed. Open it and tap Sign in to connect." else "Installed, but connecting failed: $it" })
            }
            else onDone(null)
        }
    }

    /** Add tab: understands URLs, MCP JSON, GitHub repos, manifests and npx commands. Downloads if needed. */
    suspend fun previewImport(text: String): Manifest.Import = withContext(Dispatchers.IO) {
        runCatching { Installer.preview(text) }.getOrElse { e -> Manifest.Import.Problem("Couldn't check that: ${e.message ?: e.javaClass.simpleName}") }
    }

    /** Add tab: one plugin from a Claude marketplace -> its skills / servers. */
    suspend fun previewMarketPlugin(e: MarketEntry, market: Manifest.Import.Market): Manifest.Import = withContext(Dispatchers.IO) {
        rememberMarket(market.name, market.repo)
        runCatching { Installer.claudePlugin(e) }.getOrElse { x -> Manifest.Import.Problem(x.message ?: "Couldn't read ${e.name}.") }
    }

    suspend fun searchRegistry(query: String): Result<List<PluginDef>> = withContext(Dispatchers.IO) {
        runCatching { Catalog.searchRegistry(query, 40) }
    }

    /** Files the Filesystem plugin has written (for the plugin's detail sheet). */
    fun workspaceFiles(): List<String> {
        pluginsTick
        val root = pluginHost?.workspace ?: return emptyList()
        return root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).path }.take(200).toList()
    }

    fun clearPluginMemory() {
        viewModelScope.launch {
            val h = host()
            withContext(Dispatchers.IO) { runCatching { h.memoryFile.delete() } }
            h.restart("memory") // drops the cached graph
            pluginsTick++
        }
    }

    /** One tap: installs every Code-pack plugin that isn't installed yet. */
    fun installCodePack(onDone: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val h = host()
            val missing = Catalog.code.filter { c -> h.installed().none { it.id == c.id || (it.kind == "native" && it.native == c.native) } }
            withContext(Dispatchers.IO) { missing.forEach { h.install(it, emptyMap()) } }
            pluginsTick++
            onDone(missing.size)
        }
    }

    // ------------------------------------------------------------------ skills

    var skillTick by mutableIntStateOf(0)
    fun skillOn(s: Skill): Boolean { skillTick; return store.bool("skill_${s.id}", s.defaultOn) }
    fun setSkill(s: Skill, on: Boolean) { store.putBool("skill_${s.id}", on); skillTick++ }
    fun activeSkillCount(): Int { skillTick; return Skills.every().count { store.bool("skill_${it.id}", it.defaultOn) } }

    // ------------------------------------------------------------------ installed skills + the universal installer (v-1:6)

    /** Skills the user installed (SKILL.md files, Claude plugin skills and slash commands). Saved as JSON; always in the prompt index. */
    var userSkills by mutableStateOf<List<Skill>>(emptyList())
        private set

    private fun skillOf(p: SkillPack) = Skill(
        p.id, p.name, "Installed", if (p.kind == "command") "⌨️" else "🧠",
        p.description.ifBlank { "Installed from ${p.source}" }, p.instruction, defaultOn = true,
        trigger = Skills.userTrigger(p.name, p.kind == "command"), source = p.source.ifBlank { "added" }
    )

    private fun loadUserSkills() {
        val list = PJson.parseOrNull(store.str("user_skills")).asList().mapNotNull { it.asObj() }.mapNotNull { m ->
            val id = m.str("id") ?: return@mapNotNull null
            val name = m.str("name") ?: return@mapNotNull null
            skillOf(SkillPack(id, name, m.str("description").orEmpty(), m.str("instruction").orEmpty(), m.str("source").orEmpty(), m.str("kind") ?: "skill"))
        }
        userSkills = list
        Skills.user = list
        Installer.markets = PJson.obj(store.str("claude_markets")).orEmpty().mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
        Installer.cloudBase = BuildKeys.get("SUPABASE_URL")
    }

    private fun saveUserSkills(list: List<Skill>) {
        store.putStr("user_skills", PJson.str(list.map { s ->
            linkedMapOf("id" to s.id, "name" to s.name, "description" to s.description, "instruction" to s.instruction, "source" to s.source,
                "kind" to if (s.name.startsWith("/")) "command" else "skill")
        }))
        userSkills = list
        Skills.user = list
        skillTick++
    }

    /** Adds (or updates) installed skills; they're switched on and join the prompt from the next message. */
    fun addSkills(packs: List<SkillPack>): Int {
        if (packs.isEmpty()) return 0
        val fresh = packs.distinctBy { it.id }.map { skillOf(it) }
        saveUserSkills(userSkills.filter { u -> fresh.none { it.id == u.id } } + fresh)
        fresh.forEach { store.putBool("skill_${it.id}", true) }
        return fresh.size
    }

    fun removeSkill(id: String) = saveUserSkills(userSkills.filter { it.id != id })

    private fun rememberMarket(name: String, repo: String) {
        val m = Installer.markets + (name to repo)
        Installer.markets = m
        store.putStr("claude_markets", PJson.str(m))
    }

    init { loadUserSkills() }

    /** Installs what the Add tab (or the AI) found: plugins connect right away, skills go straight into the AI's prompt. */
    suspend fun installBundle(plugins: List<PluginDef>, skills: List<SkillPack>, settings: Map<String, String> = emptyMap()): String {
        val h = host()
        val lines = ArrayList<String>()
        for (p in plugins) {
            val dup = h.installed().firstOrNull { it.id == p.id || (p.kind == "native" && it.kind == "native" && it.native == p.native) || (p.url != null && it.url?.trimEnd('/') == p.url.trimEnd('/')) }
            if (dup != null && dup.tools.isNotEmpty()) { lines += "${p.name}: already installed (${dup.tools.size} tools)."; continue }
            val own = settings.filterKeys { k -> p.settings.any { it.key == k } }
            val def = withContext(Dispatchers.IO) { h.install(p, own) }
            pluginsTick++
            val missing = h.missingSettings(def)
            lines += when {
                missing.isNotEmpty() -> "${def.name}: installed, but it needs ${missing.joinToString { it.label }} (Plugins → ${def.name} → Settings)."
                def.kind != "mcp" -> "${def.name}: installed, ${def.tools.size} tools ready."
                else -> {
                    val r = withContext(Dispatchers.IO) { runCatching { h.refresh(def.id) } }
                    pluginsTick++
                    r.fold(
                        { t -> "${def.name}: installed and connected, ${t.size} tools ready." },
                        { e -> if (h.needsSignIn(def.id)) "${def.name}: installed. The user must open Plugins → ${def.name} and tap Sign in." else "${def.name}: installed, but connecting failed (${e.message ?: e.javaClass.simpleName})." }
                    )
                }
            }
        }
        val n = addSkills(skills)
        if (n > 0) lines += "$n skill${if (n == 1) "" else "s"} added to the AI: " + skills.joinToString { it.name }.take(400) + "."
        return lines.joinToString("\n").ifBlank { "Nothing to install." }
    }

    // ------------------------------------------------------------------ Chat / Agent mode

    /** Agent mode: plans, uses (and installs) tools and keeps working until the job is done, like a coding agent. */
    var agentMode by mutableStateOf(store.bool("agent_mode", false))
        private set
    fun setAgentModePref(on: Boolean) { agentMode = on; store.putBool("agent_mode", on) }

    private val installWords = Regex(
        "(?<!\\w)(install|uninstall|add|get|enable|remove|find|search for|connect)(?!\\w).{0,60}(?<!\\w)(plugins?|skills?|mcp|servers?|tools?|connectors?|integrations?|marketplace)(?!\\w)" +
            "|(?<!\\w)(npx|uvx|npm i|pip install|/plugin|skills add)(?!\\w)|SKILL\\.md|\\.claude-plugin",
        RegexOption.IGNORE_CASE
    )

    private fun localDef(): PluginDef = PluginDef(
        id = "maginx-core", name = "MAGIN X", icon = "🛠️", kind = "local", author = "MAGIN X", prefix = "mx",
        description = "MAGIN X itself: install plugins and skills, list them, load skills."
    )

    private fun obj(props: Map<String, Any?>, required: List<String> = emptyList()): Map<String, Any?> =
        linkedMapOf("type" to "object", "properties" to props).also { if (required.isNotEmpty()) it["required"] = required }

    private fun prop(type: String, desc: String): Map<String, Any?> = linkedMapOf("type" to type, "description" to desc)

    /**
     * Tools the app runs itself (plugin kind "local"): the installer ("install the Notion plugin", "add obra/superpowers",
     * any npx / Claude plugin command) and skills. Returned with their handlers for [PluginAgent].
     */
    private fun localTools(h: PluginHost, installer: Boolean, skills: Boolean, agent: Boolean): Pair<List<ExposedTool>, Map<String, suspend (Map<String, Any?>) -> ToolResult>> {
        val def = localDef()
        val tools = ArrayList<ExposedTool>()
        val run = LinkedHashMap<String, suspend (Map<String, Any?>) -> ToolResult>()
        fun add(name: String, desc: String, schema: Map<String, Any?>, f: suspend (Map<String, Any?>) -> ToolResult) {
            val t = ToolDef(name, desc, schema)
            val fn = Manifest.fnName("mx", name)
            tools += ExposedTool(fn, def, t)
            run[fn] = f
        }
        if (installer) {
            add(
                "find_plugins",
                "Search MCP servers, plugins, and Termux AI/CLI tools MAGIN X can install: built-in MCP catalog, live official MCP Registry, and Termux CLI catalog (Claude Code, Codex, Gemini CLI, Aider, FreeLLMAPI, bottom, htop, nmap, ffmpeg…)." +
                    (if (agent) " Also use it when a task needs a capability you don't have yet." else ""),
                obj(mapOf("query" to prop("string", "What the plugin/MCP/CLI should do or its name, e.g. 'notion', 'claude', 'playwright', 'monitor'")), listOf("query"))
            ) { a -> withContext(Dispatchers.IO) { findPlugins(h, a["query"]?.toString().orEmpty()) } }
            add(
                "install",
                "Install an MCP server, plugin, Termux CLI pack, or skill into MAGIN X. `source` can be: a catalog id from find_plugins; `termux:<id>` (installs a Termux CLI/AI CLI like `termux:claude`, `termux:codex`, `termux:btm` via the Termux bridge); an MCP server URL or JSON; a GitHub repo (`owner/repo`, Claude plugin, or SKILL.md); `/plugin marketplace add owner/repo`; OR an `npx` / `uvx` / `node` / `python` MCP server command (connects directly onto the phone's Termux Linux via mx-bridge).",
                obj(
                    mapOf(
                        "source" to prop("string", "Catalog id, `termux:<id>`, MCP URL/JSON, GitHub repo, or `npx`/`uvx` MCP command"),
                        "plugins" to linkedMapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "For a Claude marketplace: plugin names to install"),
                        "settings" to linkedMapOf("type" to "object", "description" to "Optional config/API keys provided by the user, e.g. {\"api_key\": \"...\"}. Never invent keys.")
                    ),
                    listOf("source")
                )
            ) { a -> runInstall(h, a) }
            add(
                "toggle_plugin",
                "Enable or disable an installed MCP server, plugin, or skill without deleting its saved settings.",
                obj(
                    mapOf(
                        "id" to prop("string", "Plugin id/name or skill id/name from list_installed"),
                        "enabled" to prop("boolean", "true to enable, false to disable")
                    ),
                    listOf("id", "enabled")
                )
            ) { a ->
                val q = a["id"]?.toString()?.trim().orEmpty()
                val on = when (val raw = a["enabled"]) {
                    is Boolean -> raw
                    else -> raw?.toString()?.trim()?.lowercase() in setOf("true", "1", "on", "yes")
                }
                val p = h.installed().firstOrNull { it.id.equals(q, true) || it.name.equals(q, true) || it.prefix.equals(q, true) }
                val s = userSkills.firstOrNull { it.id.equals(q, true) || it.name.equals(q, true) || it.name.equals("/$q", true) }
                when {
                    p != null -> {
                        withContext(Dispatchers.IO) { h.setEnabled(p.id, on) }
                        pluginsTick++
                        ToolResult("${if (on) "Enabled" else "Disabled"} plugin “${p.name}” (${p.id}).")
                    }
                    s != null -> {
                        setSkill(s, on)
                        ToolResult("${if (on) "Enabled" else "Disabled"} skill “${s.name}”.")
                    }
                    else -> ToolResult("No installed plugin or skill matches '$q'. Call mx__list_installed first.", true)
                }
            }
            add(
                "configure_plugin",
                "Set or clear configuration settings (API keys, tokens, headers, endpoints) on an installed MCP server or plugin and reconnect it.",
                obj(
                    mapOf(
                        "id" to prop("string", "Plugin id or name from list_installed"),
                        "settings" to linkedMapOf("type" to "object", "description" to "Key-value map of settings to set (empty string clears a key)")
                    ),
                    listOf("id", "settings")
                )
            ) { a ->
                val q = a["id"]?.toString()?.trim().orEmpty()
                val p = h.installed().firstOrNull { it.id.equals(q, true) || it.name.equals(q, true) || it.prefix.equals(q, true) }
                    ?: return@add ToolResult("No installed plugin matches '$q'. Call mx__list_installed first.", true)
                val map = (a["settings"] as? Map<*, *>)?.entries?.mapNotNull { (k, v) -> k?.toString()?.let { it to (v?.toString() ?: "") } }?.toMap().orEmpty()
                if (map.isEmpty()) return@add ToolResult("Provide at least one key in `settings`. Available keys on ${p.name}: ${p.settings.joinToString { "${it.key} (${it.label})" }.ifBlank { "custom header/setting keys" }}", true)
                val statusMsg = withContext(Dispatchers.IO) {
                    map.forEach { (k, v) -> h.setSetting(p.id, k, v) }
                    if (p.kind == "mcp") runCatching { "${h.refresh(p.id).size} tools active" }.getOrElse { "saved (reconnects on next call: ${it.message?.take(120)})" }
                    else "${p.tools.size} tools active"
                }
                pluginsTick++
                ToolResult("Updated settings (${map.keys.joinToString()}) on “${p.name}” — $statusMsg.")
            }
            add(
                "refresh_plugin",
                "Reconnect and refresh tool discovery on an MCP server (or pass id='all' to refresh every enabled MCP server, including Termux Linux MCPs).",
                obj(mapOf("id" to prop("string", "Plugin id/name, or 'all'")), listOf("id"))
            ) { a ->
                val q = a["id"]?.toString()?.trim().orEmpty().ifBlank { "all" }
                val targets = if (q.equals("all", true)) {
                    h.installed().filter { h.isEnabled(it.id) && it.kind == "mcp" }
                } else {
                    listOfNotNull(h.installed().firstOrNull { it.id.equals(q, true) || it.name.equals(q, true) || it.prefix.equals(q, true) })
                }
                if (targets.isEmpty()) return@add ToolResult("No matching MCP plugin found for '$q'.", true)
                val lines = withContext(Dispatchers.IO) {
                    if (q.equals("all", true)) runCatching { attachLinux() }
                    targets.map { p ->
                        h.restart(p.id)
                        runCatching {
                            val tools = if (p.kind == "mcp") h.refresh(p.id) else p.tools
                            "- ${p.name} (${p.id}): connected · ${tools.size} tools"
                        }.getOrElse { e ->
                            "- ${p.name} (${p.id}): failed · ${e.message?.take(140)}"
                        }
                    }
                }
                pluginsTick++
                ToolResult(lines.joinToString("\n"))
            }
            add(
                "uninstall",
                "Remove an installed MCP server, plugin, or skill by id or name. Only when the user asked to remove it.",
                obj(mapOf("id" to prop("string", "Plugin id / name or skill name")), listOf("id"))
            ) { a ->
                val q = a["id"]?.toString()?.trim().orEmpty()
                val p = h.installed().firstOrNull { it.id.equals(q, true) || it.name.equals(q, true) || it.prefix.equals(q, true) }
                val s = userSkills.firstOrNull { it.id.equals(q, true) || it.name.equals(q, true) || it.name.equals("/$q", true) }
                when {
                    p != null -> { withContext(Dispatchers.IO) { h.uninstall(p.id) }; pluginsTick++; ToolResult("Removed the plugin ${p.name}.") }
                    s != null -> { removeSkill(s.id); ToolResult("Removed the skill ${s.name}.") }
                    else -> ToolResult("Nothing installed is called '$q'. Use mx__list_installed.", true)
                }
            }
        }
        if (installer || skills) {
            add("list_installed", "List all installed MCP servers and plugins (enabled/disabled state, kind, tool counts, live status, missing settings) and installed skills.", obj(emptyMap())) { _ ->
                ToolResult(buildString {
                    append("INSTALLED MCP SERVERS & PLUGINS:\n")
                    h.installed().forEach { p ->
                        val on = h.isEnabled(p.id)
                        val miss = h.missingSettings(p)
                        val st = h.status[p.id].orEmpty()
                        append("- ${p.name} (id=\"${p.id}\", prefix=\"${p.prefix}__\", ${p.kindLabel}, ${if (on) "ENABLED" else "DISABLED"}): ${p.tools.size} tools")
                        if (st.isNotBlank()) append(" [$st]")
                        if (miss.isNotEmpty()) append(", needs settings: ${miss.joinToString { "${it.key} (${it.label})" }}")
                        if (h.needsSignIn(p.id)) append(", needs OAuth sign-in")
                        append('\n')
                    }
                    append("SKILLS INSTALLED BY THE USER:\n")
                    if (userSkills.isEmpty()) append("(none)\n")
                    userSkills.forEach { s -> append("- ${s.name} (${if (skillOn(s)) "ENABLED" else "DISABLED"}, from ${s.source}): ${s.description.take(120)}\n") }
                })
            }
            add(
                "load_skill",
                "Open the full text of a skill (installed playbook) by name, then follow it. Use it before a task that matches an installed skill.",
                obj(mapOf("name" to prop("string", "Skill name from the INSTALLED SKILLS list")), listOf("name"))
            ) { a ->
                val q = a["name"]?.toString()?.trim().orEmpty()
                val s = Skills.every().firstOrNull { it.name.equals(q, true) || it.id.equals(q, true) || it.name.equals("/$q", true) }
                    ?: Skills.every().firstOrNull { it.name.contains(q, true) }
                if (s == null) ToolResult("No skill called '$q'. Installed: ${userSkills.joinToString { it.name }.take(600)}", true)
                else ToolResult("SKILL ${s.name} (follow it for this task):\n\n${s.instruction}")
            }
        }
        return tools to run
    }

    private fun findPlugins(h: PluginHost, query: String): ToolResult {
        val words = query.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }
        val all = (Catalog.starter + Catalog.code + Catalog.featuredAll).distinctBy { it.id }
        val local = all.map { p ->
            val hay = "${p.id} ${p.name} ${p.description}".lowercase()
            p to words.fold(0) { acc, w -> acc + (if (p.name.lowercase().contains(w) || p.id.contains(w)) 3 else 0) + (if (hay.contains(w)) 1 else 0) }
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(8).map { it.first }
        val cliMatches = com.absolute.maginx.termux.TermuxTools.catalog.filter { item ->
            val hay = "${item.id} ${item.name} ${item.category} ${item.desc}".lowercase()
            words.isEmpty() || words.any { hay.contains(it) }
        }.take(6)
        val reg = if (local.size >= 5) emptyList() else runCatching { Catalog.searchRegistry(query, 12) }.getOrDefault(emptyList()).take(6)
        val installed = h.installed()
        if (local.isEmpty() && reg.isEmpty() && cliMatches.isEmpty()) {
            return ToolResult("No catalog entry found for '$query'. You can still call mx__install directly with any GitHub repo, MCP URL, or `npx`/`uvx` MCP command.")
        }
        return ToolResult(buildString {
            if (local.isNotEmpty() || reg.isNotEmpty()) append("MCP SERVERS & PLUGINS:\n")
            local.forEach { p ->
                val have = installed.any { it.id == p.id || (p.kind == "native" && it.native == p.native) }
                append("- source=\"${p.id}\" · ${p.name} (${if (p.kind == "native") "built in, runs on phone" else "cloud MCP"}${if (p.settings.any { it.required }) ", needs ${p.settings.filter { it.required }.joinToString { it.label }}" else ""})${if (have) " [INSTALLED]" else ""}: ${p.description.take(150)}\n")
            }
            reg.forEach { p -> append("- source=\"${p.url}\" · ${p.name} (MCP Registry)${if (p.settings.any { it.required }) ", needs a key" else ""}: ${p.description.take(150)}\n") }
            if (cliMatches.isNotEmpty()) {
                append("TERMUX AI CLIS & PACKAGES (runs in Full Graphical Termux `\$`):\n")
                cliMatches.forEach { c ->
                    append("- source=\"termux:${c.id}\" · ${c.emoji} ${c.name} [${c.category}]: ${c.desc.take(140)} (launch: `${c.usage ?: c.id}`)\n")
                }
            }
            append("Install any entry with mx__install.")
        })
    }

    private suspend fun runInstall(h: PluginHost, a: Map<String, Any?>): ToolResult {
        val source = a["source"]?.toString()?.trim().orEmpty()
        if (source.isEmpty()) return ToolResult("Give a source to install.", true)
        val picks = (a["plugins"] as? List<*>)?.mapNotNull { it?.toString()?.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val settings = (a["settings"] as? Map<*, *>)?.entries?.mapNotNull { (k, v) -> (v as? String)?.let { k.toString() to it } }?.toMap().orEmpty()

        // Termux CLI / AI CLI catalog install (`termux:claude`, `termux:codex`, `termux:btm`, etc.)
        val cliKey = source.removePrefix("termux:").trim()
        val cliItem = com.absolute.maginx.termux.TermuxTools.catalog.firstOrNull {
            source.startsWith("termux:", ignoreCase = true) && (it.id.equals(cliKey, true) || it.name.equals(cliKey, true))
        }
        if (cliItem != null) {
            return withContext(Dispatchers.IO) {
                try {
                    val l = com.absolute.maginx.linux.Linux.ensure()
                    var workDir: String? = null
                    val outLog = StringBuilder()
                    for ((idx, rawStep) in cliItem.install.withIndex()) {
                        val d = com.absolute.maginx.linux.LinuxRules.decide(rawStep)
                        if (d.blocked) return@withContext ToolResult("Blocked by owner's Linux rules: ${d.reason}", true)
                        val prepared = com.absolute.maginx.termux.TermuxTools.prepareStep(rawStep)
                        val body = buildMap<String, Any?> {
                            put("cmd", prepared)
                            put("timeout", 300)
                            if (!workDir.isNullOrBlank()) put("cwd", workDir)
                        }
                        val r = com.absolute.maginx.linux.Linux.call("/run", body, timeoutMs = 310_000, l = l)
                        val exit = (r["exit"] as? Number)?.toInt() ?: 0
                        val stdout = (r["stdout"] as? String).orEmpty().trim()
                        val stderr = (r["stderr"] as? String).orEmpty().trim()
                        if (exit != 0) {
                            return@withContext ToolResult(
                                "Step ${idx + 1}/${cliItem.install.size} (`$rawStep`) failed with exit $exit:\n${(stderr + "\n" + stdout).trim().takeLast(700)}",
                                true
                            )
                        }
                        outLog.append("✓ Step ${idx + 1}: $rawStep\n")
                        workDir = com.absolute.maginx.termux.TermuxTools.stepChdir(rawStep, workDir)
                    }
                    ToolResult("${cliItem.emoji} Installed ${cliItem.name} in Termux!\n${outLog.toString().trim()}\nUser can tap `\$` anytime to run `${cliItem.usage ?: cliItem.id}` in Full Graphical Termux.")
                } catch (e: Exception) {
                    ToolResult("Termux Linux bridge isn't reachable yet (${e.message ?: "offline"}). Ask the user to start Termux once or check the Linux bridge in the right status menu.", true)
                }
            }
        }

        val known = (Catalog.starter + Catalog.code + Catalog.featuredAll).firstOrNull { it.id.equals(source, true) || it.name.equals(source, true) }
        if (known != null) return ToolResult(installBundle(listOf(known), emptyList(), settings))
        return when (val r = withContext(Dispatchers.IO) { Installer.preview(source) }) {
            is Manifest.Import.Plugins -> ToolResult(installBundle(r.list, emptyList(), settings))
            is Manifest.Import.Bundle -> {
                val text = installBundle(r.plugins, r.skills, settings)
                ToolResult(text + (if (r.warnings.isNotEmpty()) "\nNotes: " + r.warnings.joinToString(" ").take(600) else ""))
            }
            is Manifest.Import.Market -> {
                rememberMarket(r.name, r.repo)
                if (picks.isEmpty()) ToolResult(
                    "Marketplace “${r.name}” (${r.repo}) added. It has ${r.entries.size} plugins:\n" +
                        r.entries.take(60).joinToString("\n") { "- ${it.name}${if (it.category.isNotBlank()) " [${it.category}]" else ""}: ${it.description.take(110)}" } +
                        "\nAsk the user which ones they want (unless they already said), then call install again with this source and `plugins`."
                ) else {
                    val out = StringBuilder()
                    for (name in picks.take(6)) {
                        val e = r.entries.firstOrNull { it.name.equals(name, true) }
                        if (e == null) { out.append("$name: not in ${r.name}.\n"); continue }
                        when (val b = withContext(Dispatchers.IO) { Installer.claudePlugin(e) }) {
                            is Manifest.Import.Bundle -> out.append(installBundle(b.plugins, b.skills, settings)).append('\n')
                            is Manifest.Import.Plugins -> out.append(installBundle(b.list, emptyList(), settings)).append('\n')
                            is Manifest.Import.Problem -> out.append("${e.name}: ${b.message}\n")
                            else -> out.append("${e.name}: nothing MAGIN X can run.\n")
                        }
                    }
                    ToolResult(out.toString().trim())
                }
            }
            is Manifest.Import.Command -> {
                val decision = com.absolute.maginx.linux.LinuxRules.decide(r.command)
                if (decision.blocked) {
                    ToolResult("Blocked by owner's Linux rules: ${decision.reason}", true)
                } else {
                    val slug = Manifest.slug(r.name, 20).ifBlank { "linux-mcp" }
                    val msg = withContext(Dispatchers.IO) {
                        val res = h.addLinuxMcp(slug, r.command)
                        settings.forEach { (k, v) -> h.setSetting("linux-$slug", k, v) }
                        res
                    }
                    pluginsTick++
                    ToolResult(msg)
                }
            }
            is Manifest.Import.Problem -> ToolResult(r.message, true)
            is Manifest.Import.Fetch -> ToolResult("Couldn't download ${r.label}.", true)
        }
    }

    /** Agent mode rules (added to the system prompt). */
    private fun agentRules(hasInstaller: Boolean): String = buildString {
        append("AGENT MODE IS ON: you are an autonomous agent, not just a chat. Get the user's job DONE end to end:\n")
        append("1. Understand the goal; ask ONE short question only if it is truly impossible to proceed without the answer.\n")
        append("2. Plan briefly (use sequential thinking for big jobs), then act step by step with your tools: research, read, write files in /workspace, call APIs.\n")
        append("3. After each step check the result; if something failed, try another way instead of stopping. Never claim a step worked unless a tool result shows it.\n")
        if (hasInstaller) append("4. If you need a capability you don't have, use mx__find_plugins and install a catalog plugin, then use its new tools right away. Load matching skills with mx__load_skill.\n")
        append("Keep going without asking permission for safe, reversible steps. Ask first before anything that spends money, sends messages, deletes or publishes.\n")
        append("Finish with a short report: what you did, the result (files, links, answers), and anything left for the user.")
    }

    // ------------------------------------------------------------------ GitHub sign-in (5,000 requests an hour instead of 60)

    /** Signed-in GitHub username ("" = not signed in). The token itself lives only in [store] and [GitHubAccess]. */
    var githubLogin by mutableStateOf("")
    var githubDialog by mutableStateOf(false)

    // ------------------------------------------------------------------ research mode (plan card → gather → cross-check → layout)

    /** The in-app browser's address (null = closed). Links in chat, videos and sources open here, not in Chrome. */
    var browserUrl by mutableStateOf<String?>(null)

    fun openLink(url: String) { browserUrl = url }

    /** Phone tab → "Agent Service": Android's accessibility settings (one toggle, no Shizuku, no root). */
    fun openAgentServiceSettings() {
        runCatching {
            getApplication<Application>().startActivity(
                android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** The secret phone-mcp.py needs to use the Agent Service fast path (written into phone.json by Phone Setup). */
    fun agentKey(): String = runCatching { com.absolute.maginx.agent.AgentServer.key(getApplication()) }.getOrDefault("")

    /** Top-bar chip: the phone-control server (adb + phone tools) is connected. */
    var phoneLinkUp by mutableStateOf(false)

    /** `$` toggle: ON = Full Isolated Graphical Termux; OFF = pure MAGIN X AI mode (with background PTYs kept warm). */
    var termuxMode by mutableStateOf(store.bool("termux_mode", false))
    fun setTermuxModePref(v: Boolean) {
        termuxMode = v
        store.putBool("termux_mode", v)
    }

    // The right-menu automation search: built-in catalog + live web guides (nmap, ssh, automation…).
    var termuxSearching by mutableStateOf(false)
    var termuxSearchNote by mutableStateOf("")
    var termuxGuides by mutableStateOf<List<com.absolute.maginx.termux.Guide>>(emptyList())
    fun clearTermuxSearch() { termuxGuides = emptyList(); termuxSearchNote = ""; termuxSearching = false }
    fun searchTermux(qRaw: String) {
        val q = qRaw.trim()
        if (q.isEmpty()) { clearTermuxSearch(); return }
        val builtIn = com.absolute.maginx.termux.TermuxTools.searchCatalog(q).take(6)
        termuxGuides = builtIn
        termuxSearchNote = if (builtIn.isEmpty()) "searching the web…" else "built-ins found — also checking the web…"
        termuxSearching = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val hits = WebSearch.search("$q termux commands").filter { s ->
                    val h = com.absolute.maginx.termux.TermuxTools.host(s.url)
                    s.url.startsWith("http") && h != "tavily.com" && !h.endsWith("wikipedia.org") && h != "duckduckgo.com"
                }.take(4)
                var added = 0
                for (s in hits) {
                    if (added >= 5) break
                    val r = runCatching {
                        com.absolute.maginx.plugins.Net.request(
                            s.url, headers = mapOf("User-Agent" to "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"),
                            timeoutMs = 20_000, maxBytes = 1_200_000
                        )
                    }.getOrNull() ?: continue
                    val body = r.body ?: continue
                    if (!r.ok) continue
                    val g = (
                        if (body.trimStart().startsWith("<")) com.absolute.maginx.termux.TermuxTools.fromHtml(body, s.url)
                        else com.absolute.maginx.termux.TermuxTools.fromText(body, s.url)
                        ) ?: continue
                    if (termuxGuides.none { it.title == g.title && it.url == g.url }) {
                        termuxGuides = termuxGuides + g
                        added++
                    }
                }
                termuxSearchNote = if (termuxGuides.isEmpty()) "Nothing found — try other words (nmap, ssh, python…)." else ""
            } catch (e: Exception) {
                termuxSearchNote = if (termuxGuides.isEmpty()) "Web search failed — built-ins still work." else ""
            } finally {
                termuxSearching = false
            }
        }
    }
    fun refreshLinkChip() {
        viewModelScope.launch(Dispatchers.IO) {
            phoneLinkUp = runCatching { pluginsOn && host().linuxServers().any { it.url == "mxlinux://phone" } }.getOrDefault(false)
        }
    }

    /** /termux opens the full-screen Termux console (App.kt turns this into a page). */

    // ------------------------------------------------------------------ Vibe Studio (build apps by chatting)

    /** Threads whose app is being published / pushed right now. */
    val studioBusy = androidx.compose.runtime.mutableStateMapOf<String, String>()
    /** Live link of each published app (thread id → url), kept on the phone with its edit token. */
    val studioLinks = androidx.compose.runtime.mutableStateMapOf<String, String>()
    /** GitHub repo of each pushed app (thread id → https://github.com/…). */
    val studioRepos = androidx.compose.runtime.mutableStateMapOf<String, String>()

    private fun studioPub(threadId: String): JSONObject? = store.str("app_pub_$threadId").takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }

    // Read-only (safe while drawing): the maps update the card right after a publish / push.
    fun studioLink(threadId: String): String? = studioLinks[threadId] ?: studioPub(threadId)?.optString("url")?.takeIf { it.startsWith("https://") }
    fun studioRepo(threadId: String): String? = studioRepos[threadId] ?: store.str("app_repo_$threadId").takeIf { it.startsWith("https://") }

    fun studioProject(t: ChatThread): com.absolute.maginx.ai.Studio.Project = com.absolute.maginx.ai.Studio.project(t.messages, t.persona)

    /** "Restore this version": a short reply that makes that version the app again (later changes build on it). */
    fun studioRestore(threadId: String, msgId: String) {
        if (streaming) return
        val t = threads.firstOrNull { it.id == threadId } ?: return
        val v = studioProject(t).version(msgId) ?: return
        val now = System.currentTimeMillis()
        val note = ChatMsg(
            id = UUID.randomUUID().toString(), role = "assistant", time = now,
            text = "↩️ Restored **version ${v.n}** (${v.files.size} files). Keep chatting to change it from here.",
            studio = com.absolute.maginx.ai.Studio.RESTORE + msgId
        )
        replace(t.copy(messages = t.messages + note, updated = now))
        toast = "Restored version ${v.n}"
    }

    /** The preview found errors: the AI fixes them. */
    fun studioFix(errors: String) {
        if (streaming || errors.isBlank()) return
        send("Fix these errors from the live preview (find the root cause, keep everything else working):\n```\n${errors.take(2500)}\n```")
    }

    /** Publishes the newest version as a live link (same link on every update). */
    fun studioPublish(threadId: String) {
        val t = threads.firstOrNull { it.id == threadId } ?: return
        val head = studioProject(t).head ?: return
        if (studioBusy.containsKey(threadId)) return
        studioBusy[threadId] = "publish"
        viewModelScope.launch {
            val prev = studioPub(threadId)
            val html = com.absolute.maginx.ai.Studio.bundle(head.files)
            val res = withContext(Dispatchers.IO) {
                runCatching { cloud.appPublish(installId, prev?.optString("slug"), prev?.optString("token"), t.title.take(80), html) }.getOrNull()
            }
            studioBusy.remove(threadId)
            if (res != null && res.optBoolean("ok")) {
                val url = res.optString("url")
                store.putStr("app_pub_$threadId", JSONObject().put("slug", res.optString("slug")).put("token", res.optString("token", prev?.optString("token").orEmpty())).put("url", url).toString())
                studioLinks[threadId] = url
                toast = if (prev == null) "Your app is live 🌐" else "Live link updated to version ${head.n} ✓"
                if (url.startsWith("https://")) openLink(url)
            } else {
                toast = res?.optString("error")?.takeIf { it.isNotBlank() } ?: "Couldn't publish right now. Check your internet and try again."
            }
        }
    }

    /** Pushes the newest version to the user's GitHub (a public repo named after the chat) and turns on GitHub Pages. */
    fun studioGithub(threadId: String) {
        val t = threads.firstOrNull { it.id == threadId } ?: return
        val head = studioProject(t).head ?: return
        if (!com.absolute.maginx.plugins.GitHubAccess.signedIn) {
            toast = "Sign in to GitHub first"
            githubDialog = true
            return
        }
        if (studioBusy.containsKey(threadId)) return
        studioBusy[threadId] = "github"
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) { runCatching { pushToGithub(t.title, head) }.getOrElse { "GitHub push failed: ${it.message}" } }
            studioBusy.remove(threadId)
            if (msg.startsWith("https://")) {
                store.putStr("app_repo_$threadId", msg)
                studioRepos[threadId] = msg
                toast = "Pushed version ${head.n} to GitHub ✓"
                openLink(msg)
            } else toast = msg
        }
    }

    /** Creates (or reuses) the repo, writes every file, enables Pages. Returns the repo url or an error message. */
    private fun pushToGithub(title: String, head: com.absolute.maginx.ai.Studio.Version): String {
        val net = com.absolute.maginx.plugins.Net
        val auth = com.absolute.maginx.plugins.GitHubAccess.authHeader() + mapOf("Accept" to "application/vnd.github+json", "Content-Type" to "application/json")
        val me = net.request("https://api.github.com/user", headers = auth)
        if (!me.ok) return "GitHub didn't accept your sign-in (${me.code}). Sign in again."
        val login = JSONObject(me.body).optString("login")
        val repo = com.absolute.maginx.ai.Studio.slug(title)
        val made = net.request("https://api.github.com/user/repos", "POST", auth,
            JSONObject().put("name", repo).put("description", "Built with MAGIN X Vibe Studio").put("private", false).put("has_wiki", false).toString())
        if (!made.ok && made.code != 422) return "Couldn't create the repo ($repo): ${made.code}"
        val files = head.files + mapOf("README.md" to (head.files["README.md"] ?: "# $title\n\nBuilt with **MAGIN X Vibe Studio** (version ${head.n}).\n"))
        for ((path, code) in files) {
            val url = "https://api.github.com/repos/$login/$repo/contents/" + path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
            // Unique url: Net's short GitHub cache must never hand back an old sha (the write would be refused).
            val old = net.request(url + "?t=" + System.nanoTime(), headers = auth)
            val sha = if (old.ok) runCatching { JSONObject(old.body).optString("sha") }.getOrDefault("") else ""
            val body = JSONObject().put("message", "MAGIN X Vibe Studio · version ${head.n} · $path")
                .put("content", android.util.Base64.encodeToString(code.toByteArray(), android.util.Base64.NO_WRAP))
            if (sha.isNotBlank()) body.put("sha", sha)
            val put = net.request(url, "PUT", auth, body.toString())
            if (!put.ok) return "Couldn't write $path to GitHub (${put.code})."
        }
        // GitHub Pages (free for public repos): ignored when it's already on or not allowed.
        net.request("https://api.github.com/repos/$login/$repo/pages", "POST", auth,
            JSONObject().put("source", JSONObject().put("branch", "main").put("path", "/")).toString())
        return "https://github.com/$login/$repo"
    }

    /** + menu → Research: the next message is researched even if it wouldn't be by itself (one-shot, like Image). */
    var researchMode by mutableStateOf(false)
    /** The user's choice on a plan card: "go", "quick" (just answer), with an edited plan for "go". */
    class ResearchChoice(val kind: String, val plan: Research.Plan? = null)
    private val researchWait = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<ResearchChoice>>()
    /** Plan card waiting for Edit (shows the editor dialog). */
    var researchEdit by mutableStateOf<Pair<String, Research.Plan>?>(null)

    /** Plan card buttons. [msgId] = the reply that owns the card. */
    fun researchAnswer(msgId: String, kind: String, plan: Research.Plan? = null) {
        researchWait.remove(msgId)?.complete(ResearchChoice(kind, plan))
        if (researchEdit?.first == msgId) researchEdit = null
    }

    fun researchEditOpen(msgId: String) {
        val t = threads.firstOrNull { th -> th.messages.any { it.id == msgId } } ?: return
        val st = Research.parseState(t.messages.firstOrNull { it.id == msgId }?.research) ?: return
        researchEdit = msgId to st.plan
    }

    /** "Research this" under a quick answer: write the last reply again, with research. */
    fun researchRetry() {
        researchMode = true
        regenerate()
    }

    private fun saveResearch(threadId: String, msgId: String, st: Research.State) {
        val json = st.toJson()
        updateMsg(threadId, msgId) { it.copy(research = json) }
    }

    /** Result of [prepareResearch]: what the answering AI gets, and the card state to finish. */
    private class Prepared(val state: Research.State, val prompt: String)

    /**
     * Research mode before the answer: plan (instant heuristic, refined by a quick AI call) → plan card and the user's
     * one tap → gather in parallel → cross-check. Null = the user chose "Just answer" (or never answered).
     */
    private suspend fun prepareResearch(
        threadId: String, replyId: String, question: String, prev: String, personaId: String, deepTurn: Boolean,
        /** /factcheck or /deep: the user already asked for it, so no plan card to tap. */
        autoGo: Boolean = false,
        deepCmd: Boolean = false
    ): Prepared? {
        val cfg = Research.config
        val t0 = System.currentTimeMillis()
        var plan = Research.heuristicPlan(question, cfg, deepTurn)
        saveResearch(threadId, replyId, Research.State("planning", plan))
        status = "Planning the research…"
        val raw = withTimeoutOrNull(9_000L) {
            runCatching {
                withContext(Dispatchers.IO) { engine.complete(Research.plannerPrompt(question, prev, personaId), 0.3, "auto", false, hedgeMs = 2_000L) { _, _ -> } }?.text
            }.getOrNull()
        }
        plan = Research.parsePlan(raw, question, cfg, deepTurn)
        if (deepCmd) plan = plan.copy(depth = "deep", shorts = maxOf(plan.shorts, cfg.shorts), pages = maxOf(plan.pages, cfg.pages), full = cfg.fullVideos, seconds = maxOf(plan.seconds, cfg.seconds))
        // One tap: Go / Edit / Just answer. Three minutes without a tap = just answer (never stuck).
        val choice = if (autoGo) ResearchChoice("go") else {
            val wait = kotlinx.coroutines.CompletableDeferred<ResearchChoice>()
            researchWait[replyId] = wait
            saveResearch(threadId, replyId, Research.State("plan", plan, Research.initialSteps(plan)))
            status = ""
            if (!appVisible) ReplyService.ready(getApplication(), "Research plan ready: tap Go to start.")
            withTimeoutOrNull(180_000L) { wait.await() } ?: ResearchChoice("quick")
        }
        researchWait.remove(replyId)
        if (researchEdit?.first == replyId) researchEdit = null
        if (choice.kind != "go") {
            saveResearch(threadId, replyId, Research.State("quick", plan))
            return null
        }
        plan = choice.plan ?: plan
        var state = Research.State("running", plan, Research.initialSteps(plan))
        saveResearch(threadId, replyId, state)
        status = "Researching…"
        val main = kotlinx.coroutines.Dispatchers.Main.immediate
        val g = Research.collect(plan, question) { steps ->
            viewModelScope.launch(main) {
                state = state.copy(steps = steps)
                saveResearch(threadId, replyId, state)
                steps.firstOrNull { it.state == "run" }?.let { s -> status = "${s.icon} ${s.label}…" }
            }
        }
        val (videos, posts, pages) = withContext(Dispatchers.Default) { Research.cards(g, question) }
        val context = withContext(Dispatchers.Default) { Research.contextBlock(question, g, if (plan.depth == "deep") 16_000 else 12_000) }
        fun step(id: String, st: String, detail: String) {
            state = state.copy(steps = state.steps.map { if (it.id == id) it.copy(state = st, detail = detail) else it })
        }
        state = state.copy(videos = videos, posts = posts, pages = pages)
        val found = videos.size + posts.size + pages.size
        // Cross-check: claims from videos / pages against what real people report (skipped for light questions: the writer does it).
        var verdict: Triple<List<Research.Verdict>, String, String>? = null
        if (found > 0 && plan.depth != "light") {
            step("check", "run", "videos vs real people")
            saveResearch(threadId, replyId, state)
            status = "⚖️ Cross-checking…"
            val vRaw = withTimeoutOrNull(16_000L) {
                runCatching { withContext(Dispatchers.IO) { engine.complete(Research.verifyPrompt(question, context), 0.2, "auto", false, hedgeMs = 2_500L) { _, _ -> } }?.text }.getOrNull()
            }
            verdict = Research.parseVerify(vRaw)
            step("check", if (verdict != null) "ok" else "skip", verdict?.let { v -> Research.verdictLine(v.first) } ?: "done while writing")
        } else step("check", if (found > 0) "ok" else "skip", if (found > 0) "done while writing" else "nothing found")
        step("write", "run", "")
        state = state.copy(stage = "writing", ms = System.currentTimeMillis() - t0)
        saveResearch(threadId, replyId, state)
        status = if (plan.layout == "deck") "🧩 Building the slides…" else "🧩 Writing the briefing…"
        val prompt = listOf(context, Research.verifyBlock(verdict), Research.writerRules(plan)).joinToString("\n\n")
        return Prepared(state, prompt)
    }

    // ------------------------------------------------------------------ confirm risky tool actions

    /** A tool call waiting for the user's OK (send, post, delete, pay, push...). */
    class ToolConfirm(val plugin: String, val tool: String, val details: String, val answer: kotlinx.coroutines.CompletableDeferred<Boolean>)

    var toolConfirm by mutableStateOf<ToolConfirm?>(null)
    var confirmActions by mutableStateOf(store.bool("confirm_actions", true))

    fun setConfirmActionsPref(v: Boolean) { confirmActions = v; store.putBool("confirm_actions", v) }

    fun answerToolConfirm(ok: Boolean) {
        toolConfirm?.answer?.complete(ok)
        toolConfirm = null
    }

    /** Shows the Allow / Don't allow dialog and waits (3 minutes, then it counts as "no"). */
    private suspend fun askToolOk(t: com.absolute.maginx.plugins.ExposedTool?, args: String): Boolean {
        val answer = kotlinx.coroutines.CompletableDeferred<Boolean>()
        val pretty = PluginHost.parseArgs(args)?.entries?.joinToString("\n") { (k, v) ->
            "$k: " + (if (v is String) v else com.absolute.maginx.plugins.PJson.str(v)).take(400)
        } ?: args.take(600)
        toolConfirm = ToolConfirm("${t?.plugin?.icon ?: "🧩"} ${t?.plugin?.name ?: "Plugin"}", t?.tool?.name ?: "action", pretty.take(1500), answer)
        if (!appVisible) ReplyService.ready(getApplication(), "MAGIN X needs your OK to run ${t?.tool?.name ?: "an action"}.")
        val ok = kotlinx.coroutines.withTimeoutOrNull(180_000L) { answer.await() } ?: false
        if (toolConfirm?.answer === answer) toolConfirm = null
        return ok
    }
    /** Device-flow sign-in in progress: the code the user types at github.com/login/device. */
    var githubDevice by mutableStateOf<com.absolute.maginx.plugins.GitHubAccess.Device?>(null)
    var githubBusy by mutableStateOf(false)
    var githubMsg by mutableStateOf("")
    /** A GitHub step just hit the free hourly limit: the chat offers "Sign in to GitHub". */
    var githubNudge by mutableStateOf(false)
    /** "1,234 / 5,000 requests left this hour". */
    var githubQuota by mutableStateOf("")
    private var githubPoll: kotlinx.coroutines.Job? = null

    /** The app's GitHub OAuth app (device flow). Blank = only the "paste a token" way is offered. */
    val githubClientId: String get() = BuildKeys.get("MX_GITHUB_CLIENT_ID")

    init {
        com.absolute.maginx.plugins.GitHubAccess.token = store.str("gh_token")
        com.absolute.maginx.plugins.GitHubAccess.login = store.str("gh_login")
        githubLogin = if (com.absolute.maginx.plugins.GitHubAccess.signedIn) store.str("gh_login").ifBlank { "GitHub" } else ""
    }

    private fun githubSignedIn(token: String, login: String) {
        store.putStr("gh_token", token)
        store.putStr("gh_login", login)
        com.absolute.maginx.plugins.GitHubAccess.token = token
        com.absolute.maginx.plugins.GitHubAccess.login = login
        githubLogin = login
        githubNudge = false
        githubDevice = null
        githubMsg = ""
        toast = "Signed in to GitHub as @$login ✓"
        linux.csScopeOk = null
        refreshGithubQuota()
        // The name follows the account (the owner's ask): pull the GitHub profile's display name and
        // make it the name MAGIN X greets. Falls back to the login; also rides the profile sync.
        viewModelScope.launch(Dispatchers.IO) {
            val r = runCatching {
                com.absolute.maginx.plugins.Net.request(
                    "https://api.github.com/user",
                    headers = mapOf("Accept" to "application/vnd.github+json", "Authorization" to "Bearer $token"),
                    timeoutMs = 15_000
                )
            }.getOrNull() ?: return@launch
            if (!r.ok) return@launch
            val o = runCatching { org.json.JSONObject(r.body ?: return@launch) }.getOrNull() ?: return@launch
            val name = o.optString("name").trim().ifBlank { o.optString("login").trim() }
            if (name.isBlank()) return@launch
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                aboutName = name
                store.putStr("about_name", name)
                markProfileDirty()
                toast = "Name synced from your account: $name"
            }
        }
    }

    /** Checks a pasted token with GitHub before saving it. */
    fun saveGithubToken(token: String) {
        val t = token.trim().removePrefix("Bearer ").trim()
        if (t.isEmpty()) return
        githubBusy = true
        githubMsg = "Checking with GitHub…"
        viewModelScope.launch {
            val (login, err) = withContext(Dispatchers.IO) { com.absolute.maginx.plugins.GitHubAccess.whoAmI(t) }
            githubBusy = false
            if (login != null) githubSignedIn(t, login) else githubMsg = err ?: "GitHub didn't accept that token."
        }
    }

    /** "Sign in with GitHub": shows a short code, opens github.com/login/device, then waits for the user to approve. */
    fun startGithubDevice(scope: String = "repo read:user", open: (String) -> Unit) {
        val id = githubClientId
        if (id.isBlank() || githubBusy) return
        githubBusy = true
        githubMsg = ""
        githubPoll?.cancel()
        githubPoll = viewModelScope.launch {
            val dev = withContext(Dispatchers.IO) { runCatching { com.absolute.maginx.plugins.GitHubAccess.startDevice(id, scope) } }
                .getOrElse { githubBusy = false; githubMsg = "Couldn't reach GitHub: ${it.message}"; return@launch }
            githubDevice = dev
            open(dev.verifyUrl)
            var wait = dev.intervalSec.coerceAtLeast(5) * 1000L
            val until = System.currentTimeMillis() + dev.expiresInSec * 1000L
            while (System.currentTimeMillis() < until) {
                kotlinx.coroutines.delay(wait)
                when (val p = withContext(Dispatchers.IO) { com.absolute.maginx.plugins.GitHubAccess.pollDevice(id, dev.deviceCode) }) {
                    is com.absolute.maginx.plugins.GitHubAccess.Poll.Token -> {
                        val login = withContext(Dispatchers.IO) { com.absolute.maginx.plugins.GitHubAccess.whoAmI(p.token) }.first ?: "GitHub"
                        githubBusy = false
                        githubSignedIn(p.token, login)
                        return@launch
                    }
                    is com.absolute.maginx.plugins.GitHubAccess.Poll.SlowDown -> wait += 5000L
                    is com.absolute.maginx.plugins.GitHubAccess.Poll.Failed -> { githubBusy = false; githubDevice = null; githubMsg = p.message; return@launch }
                    else -> Unit
                }
            }
            githubBusy = false
            githubDevice = null
            githubMsg = "The code expired. Tap Sign in with GitHub to get a new one."
        }
    }

    fun cancelGithubDevice() {
        githubPoll?.cancel()
        githubDevice = null
        githubBusy = false
    }

    fun signOutGithub() {
        cancelGithubDevice()
        store.putStr("gh_token", "")
        store.putStr("gh_login", "")
        com.absolute.maginx.plugins.GitHubAccess.token = ""
        com.absolute.maginx.plugins.GitHubAccess.login = ""
        githubLogin = ""
        githubMsg = ""
        refreshGithubQuota()
    }

    fun refreshGithubQuota() {
        viewModelScope.launch {
            val q = withContext(Dispatchers.IO) { com.absolute.maginx.plugins.GitHubAccess.remaining() }
            githubQuota = q?.let { (left, limit) -> "%,d / %,d requests left this hour".format(java.util.Locale.US, left, limit) }.orEmpty()
        }
    }

    // ------------------------------------------------------------------ "+ Attach Repo" (GitMCP magic bar)

    /** owner/repo attached to the chat composer; its GitMCP server is installed and connected. */
    var attachedRepo by mutableStateOf<Pair<String, String>?>(null)
    /** "", "connecting", "connected" or an error message. */
    var repoState by mutableStateOf("")
    var repoBranch by mutableStateOf("")
    /** Shows the "+ Attach Repo" dialog (opened from the slash chips or the + sheet). */
    var attachRepoDialog by mutableStateOf(false)

    /** Accepts a pasted github.com link (or owner/repo). Returns false if it isn't one. */
    fun attachRepo(text: String): Boolean {
        val pr = Catalog.parseRepo(text) ?: Regex("""^\s*([A-Za-z0-9][\w.-]*)/([\w.-]+)\s*$""").find(text)?.let { it.groupValues[1] to it.groupValues[2] } ?: return false
        attachedRepo = pr
        repoState = "connecting"
        repoBranch = Regex("""/tree/([^/\s]+)""").find(text)?.groupValues?.get(1).orEmpty()
        viewModelScope.launch {
            val h = host()
            // Default branch from the public GitHub API (best effort, keyless).
            if (repoBranch.isBlank()) repoBranch = withContext(Dispatchers.IO) {
                runCatching {
                    com.absolute.maginx.plugins.PJson.obj(com.absolute.maginx.plugins.Net.request("https://api.github.com/repos/${pr.first}/${pr.second}", headers = mapOf("Accept" to "application/vnd.github+json"), timeoutMs = 12_000).body)
                        ?.get("default_branch")?.toString()
                }.getOrNull().orEmpty()
            }.ifBlank { "main" }
            val def = Catalog.gitMcpFor(pr.first, pr.second)
            val existing = h.installed().firstOrNull { it.url?.trimEnd('/') == def.url?.trimEnd('/') }
            val id = existing?.id ?: withContext(Dispatchers.IO) { h.install(def, emptyMap()) }.id
            withContext(Dispatchers.IO) { h.setEnabled(id, true) }
            pluginsTick++
            val err = withContext(Dispatchers.IO) { runCatching { h.refresh(id) }.exceptionOrNull() }
            pluginsTick++
            if (attachedRepo == pr) repoState = if (err == null) "connected" else (err.message ?: "Couldn't connect")
        }
        return true
    }

    fun detachRepo() {
        val pr = attachedRepo ?: return
        attachedRepo = null
        repoState = ""
        viewModelScope.launch {
            val h = host()
            val url = Catalog.gitMcpFor(pr.first, pr.second).url?.trimEnd('/')
            h.installed().firstOrNull { it.url?.trimEnd('/') == url }?.let { withContext(Dispatchers.IO) { h.setEnabled(it.id, false) } }
            pluginsTick++
        }
    }

    fun memoryEntityCount(): Int {
        pluginsTick
        val f = pluginHost?.memoryFile ?: return 0
        return runCatching { f.readLines().count { it.contains("\"type\":\"entity\"") } }.getOrDefault(0)
    }

    fun moveToProject(id: String, projectId: String?) {
        threads.firstOrNull { it.id == id }?.let { replace(it.copy(projectId = projectId)) }
    }

    fun clearAllChats() {
        newChat()
        val ids = threads.map { it.id }
        threads.clear()
        store.deleteAllThreads()
        ids.forEach { markDirty(it) }
    }

    fun rate(msgId: String, value: Int) {
        val t = current ?: return
        replace(t.copy(messages = t.messages.map { if (it.id == msgId) it.copy(rating = if (it.rating == value) 0 else value) else it }))
    }

    fun stop() {
        stopRequested = true
        job?.cancel()
        job = null
        if (streaming) {
            streaming = false
            status = ""
            current?.let { store.saveThread(it); markDirty(it.id) }
        }
    }

    fun send(raw: String) {
        if (streaming) return
        val text = raw.trim()
        val photos = pendingPhotos.toList()
        val file = pendingFile
        if (text.isEmpty() && photos.isEmpty() && file == null) return
        val now = System.currentTimeMillis()

        // Cheat codes: "/help", "/sources" and a code without its words answer right here (no AI needed).
        // When `$` is untoggled (normal AI mode), ALL messages go to MAGIN X AI — explains commands, compares
        // alternatives, advises on Claude/Codex/plugins, and controls MCPs & plugins without hijacking into raw shell.
        val cmd = com.absolute.maginx.ai.Commands.parse(text)
        val titleText = cmd?.let { com.absolute.maginx.ai.Commands.ask(it) }?.takeIf { it.isNotBlank() } ?: text
        val thread = current ?: ChatThread(
            id = UUID.randomUUID().toString(),
            title = PromptBuilder.titleFrom(titleText.ifBlank { file?.name ?: "Photo" }),
            created = now, updated = now,
            persona = draftPersona,
            projectId = draftProject
        ).also { currentId = it.id }

        val user = ChatMsg(
            id = UUID.randomUUID().toString(), role = "user", text = text, time = now,
            images = photos,
            fileName = file?.name,
            fileText = file?.let { Media.readText(it) }
        )
        pendingPhotos.clear()
        pendingFile = null

        if (cmd != null && photos.isEmpty() && file == null) {
            val local = when {
                cmd.cmd.id == "help" -> com.absolute.maginx.ai.Commands.helpText()
                cmd.cmd.id == "sources" -> {
                    val last = thread.messages.lastOrNull { it.role == "assistant" && !it.error }
                    val st = last?.research?.let { Research.parseState(it) }
                    val extra = st?.let { r -> r.videos.map { v -> "▶ ${v.title}" to "https://m.youtube.com/watch?v=${v.id}" } + r.posts.map { "👥 r/${it.sub} · ${it.title}" to it.url } + r.pages.map { "🌐 ${it.title}" to it.url } }.orEmpty()
                    com.absolute.maginx.ai.Cite.sourcesReply(last?.sources.orEmpty(), extra)
                }
                cmd.cmd.needsText && cmd.rest.isBlank() -> com.absolute.maginx.ai.Commands.usage(cmd.cmd)
                else -> null
            }
            if (local != null) {
                val answer = ChatMsg(id = UUID.randomUUID().toString(), role = "assistant", text = local, time = now + 1)
                replace(thread.copy(messages = thread.messages + user + answer, updated = now))
                return
            }
        }

        val notes = mutableListOf<String>()
        if (memoryOn) {
            val facts = listOfNotNull(PromptBuilder.memoryCommand(text)) + PromptBuilder.autoFacts(text)
            var added = false
            facts.forEach { fact -> if (addMemory(fact)) added = true }
            if (added) notes += "Memory updated"
        }
        var vibe = thread.vibe
        (if (cmd == null) PromptBuilder.vibeRequest(text) else null)?.let { v ->
            vibe = v
            notes += if (v.isBlank()) "Back to normal" else "Vibe on: $v"
        }
        msgsSinceBeat++
        val withUser = thread.copy(messages = thread.messages + user, updated = now, vibe = vibe)
        replace(withUser)
        val forceImage = imageMode
        // Chips are one-shot: Image turns off after sending, Search goes back to the user's default.
        imageMode = false
        webToggle = store.bool("web_auto", false)
        runAssistant(withUser, user, notes.joinToString(" · ").ifBlank { null }, forceImage)
    }

    fun regenerate() {
        val t = current ?: return
        if (streaming) return
        val lastUser = t.messages.lastOrNull { it.role == "user" } ?: return
        val idx = t.messages.indexOfLast { it.id == lastUser.id }
        val trimmed = t.copy(messages = t.messages.take(idx + 1))
        replace(trimmed)
        runAssistant(trimmed, lastUser, null, false)
    }

    private fun updateMsg(threadId: String, msgId: String, persist: Boolean = false, f: (ChatMsg) -> ChatMsg) {
        val t = threads.firstOrNull { it.id == threadId } ?: return
        replace(t.copy(messages = t.messages.map { if (it.id == msgId) f(it) else it }, updated = System.currentTimeMillis()), persist)
    }

    private fun runAssistant(thread: ChatThread, userIn: ChatMsg, memoryNote: String?, forceImageIn: Boolean) {
        // Cheat codes: the AI works on the words after the code; the chat keeps showing what the user typed.
        val cmd = com.absolute.maginx.ai.Commands.parse(userIn.text)
        val cmdId = cmd?.cmd?.id.orEmpty()
        val user = if (cmd != null) userIn.copy(text = com.absolute.maginx.ai.Commands.ask(cmd)) else userIn
        val forceImage = forceImageIn || cmdId == "image"
        val quickCmd = cmdId == "quick"
        val crisis = PromptBuilder.crisis(user.text)
        val startedAt = System.currentTimeMillis()
        // + menu → Research is one-shot (like Image). /factcheck and /deep start it without the plan card.
        val autoGo = cmdId == "factcheck" || cmdId == "deep"
        val forceResearch = researchMode || autoGo
        researchMode = false
        // Vibe Studio: a build chat (a /vibe code, or "build me an app…") is answered by the coder as a live project.
        val studio = com.absolute.maginx.ai.Studio.start(thread.messages, thread.persona) >= 0
        val studioProject = if (studio) com.absolute.maginx.ai.Studio.project(thread.messages, thread.persona) else null
        val reply = ChatMsg(
            id = UUID.randomUUID().toString(), role = "assistant", text = "", time = startedAt,
            memoryNote = memoryNote, crisis = crisis, pending = true
        )
        val withReply = thread.copy(messages = thread.messages + reply)
        replace(withReply, persist = false)
        // Saved locally (not synced) as "pending": if Android kills the app mid-reply, the next launch picks it up again.
        store.saveThread(withReply)
        val threadId = thread.id
        streamingThreadId = threadId
        stopRequested = false
        var cancelled = false
        var lastSave = startedAt
        var thinkMs = 0L
        // Human pace: quick messages get a fast race and no textbook lookup; decisions and hard jobs think deeper.
        val pace = when {
            quickCmd -> Pace.Level.QUICK
            cmdId == "deep" || studio -> Pace.Level.DEEP
            else -> Pace.of(user.text, user.fileText != null, user.images.isNotEmpty(), deep)
        }
        val useDeep = pace == Pace.Level.DEEP
        /** Live text: shows it, remembers when the first word came, and saves the partial reply every few seconds. */
        val onLive: (String, String) -> Unit = { text, thinking ->
            val now = System.currentTimeMillis()
            if (text.isNotEmpty()) {
                status = ""
                if (thinkMs == 0L) thinkMs = now - startedAt
            }
            updateMsg(threadId, reply.id) { it.copy(text = text, reasoning = thinking, thinkMs = thinkMs) }
            if (now - lastSave > 2_500L) {
                lastSave = now
                threads.firstOrNull { it.id == threadId }?.let { store.saveThread(it) }
            }
        }
        // Engines stream in bursts; the Typer reveals the words at an even pace so nothing looks frozen mid-word.
        val typer = Typer(viewModelScope, onLive)
        val live: (String, String) -> Unit = { a, t -> typer.push(a, t) }
        // Auto mode: route this message to the best personality; a chosen personality stays locked.
        val autoMode = thread.persona == "auto"
        val forcedPersona = if (studio) "coder" else cmd?.let { com.absolute.maginx.ai.Commands.persona(it.cmd.id) }
        val persona = if (forcedPersona != null) Personas.byId(forcedPersona) else if (autoMode) {
            val prev = thread.messages.lastOrNull { it.role == "user" && it.id != user.id }?.text.orEmpty()
            Personas.byId(TopicRouter.route(user.text, prev))
        } else Personas.byId(thread.persona)
        if (autoMode) lastAutoPersona = persona.id
        // A creative turn (story/creative persona or an explicit ask): room for long output + a cover afterwards.
        val creative = persona.id == "story" || persona.id == "creative" || com.absolute.maginx.ai.PromptBuilder.wantsStory(user.text)
        streaming = true
        ReplyService.start(getApplication(), "${persona.emoji} ${persona.name} · ${user.text.ifBlank { user.fileName ?: "your message" }.take(80)}")
        job = viewModelScope.launch {
            try {
                // Photo attached + "Image" chip on, or "turn this into…": edit the user's own photo.
                val photo = user.images.firstOrNull { File(it).exists() }
                if (photo != null && (forceImage || PromptBuilder.wantsPhotoEdit(user.text))) {
                    status = "Editing your photo…"
                    val instruction = user.text.ifBlank { "Enhance this photo: better light, colour and sharpness." }
                    val (f, via) = photoEdit(photo, instruction, ImageGen.aspects[0])
                    updateMsg(threadId, reply.id, persist = true) {
                        if (f != null) it.copy(text = "Here's your edited photo. Want another style? Try **Images → Your photo**.", images = listOf(f.absolutePath), via = via)
                        else it.copy(text = "I couldn't edit that photo right now. Tap Retry in a moment.", error = true)
                    }
                    refreshLibrary()
                    return@launch
                }
                val imgPrompt = if (forceImage && user.text.isNotBlank()) user.text else if (studio || quickCmd) null else PromptBuilder.imagePrompt(user.text)
                if (imgPrompt != null) {
                    // 1) Plan: a detailed prompt (who looks like what), the right shape and a caption.
                    status = "Planning the picture…"
                    // Owner Console skills switched on for images: their image instruction guides the plan, their style is added.
                    val (imgRules, imgStyle) = Pictures.imageRules(
                        (Skills.active({ skillOn(it) }, persona.id, user.text) + Skills.every().filter { skillOn(it) && it.media?.onImage == true })
                            .distinctBy { it.id }.mapNotNull { it.media }
                    )
                    val asked = if (forceImage) imgPrompt else user.text.ifBlank { imgPrompt }
                    val planned = planImage(if (imgRules.isBlank()) asked else "$asked\n\n(Rules for this picture: $imgRules)")
                    val plan = planned.copy(prompt = Pictures.styled(planned.prompt, imgStyle))
                    // 2) The best image tool among the installed plugins, 3) else the built-in engines.
                    val viaPlugin = imageViaPlugin(plan)
                    val (path, imgVia) = viaPlugin?.let { it.first to it.second } ?: run {
                        status = "Creating image…"
                        val (f, v) = makeImage(plan.prompt, plan.aspect)
                        f?.absolutePath to v
                    }
                    val caption = plan.caption.ifBlank { "Here's your image of **$imgPrompt**." }
                    updateMsg(threadId, reply.id, persist = true) {
                        if (path != null) it.copy(text = caption, images = listOf(path), via = imgVia, tools = viaPlugin?.third?.let { u -> listOf(u) } ?: it.tools)
                        else it.copy(text = "I couldn't create that image right now. Tap Retry in a moment.", error = true, tools = viaPlugin?.third?.let { u -> listOf(u) } ?: it.tools)
                    }
                    refreshLibrary()
                    return@launch
                }

                // Research mode: plan card → one tap → YouTube / web / Reddit → cross-check → planned layout.
                var research: Prepared? = null
                val prevForResearch = thread.messages.lastOrNull { it.role == "user" && it.id != user.id }?.text.orEmpty()
                if (!quickCmd && !studio && user.text.isNotBlank() && user.fileText == null && Research.wants(user.text, persona.id, Research.config, forceResearch)) {
                    research = prepareResearch(threadId, reply.id, user.text, prevForResearch, persona.id, useDeep, autoGo, cmdId == "deep")
                }
                var sources: List<Source> = emptyList()
                /** MAGIN X searched or read pages for this reply (skills can switch on for that). */
                var webUsed = false
                if (user.text.isNotBlank() && LiveTools.detect(user.text).any { plugOn(it.plug) }) {
                    val asks = LiveTools.detect(user.text).filter { plugOn(it.plug) }
                    status = when {
                        asks.any { it is LiveTools.Ask.Audit } -> "Auditing the site… (up to a minute)"
                        asks.any { it is LiveTools.Ask.Read } -> "Reading the page…"
                        asks.any { it is LiveTools.Ask.Repo } -> "Reading the repo…"
                        asks.any { it.plug == "grammar" } -> "Checking grammar…"
                        asks.any { it.plug == "translate" } -> "Translating…"
                        asks.any { it.plug == "memes" } -> "Making the meme…"
                        asks.any { it.plug == "qr" || it.plug == "chart" || it.plug == "avatars" } -> "Drawing it…"
                        asks.any { it.plug == "math" } -> "Calculating…"
                        asks.any { it.plug == "route" || it.plug == "places" } -> "Checking the map…"
                        asks.any { it.plug == "trivia" } -> "Getting quiz questions…"
                        else -> "Checking live data…"
                    }
                    sources = LiveTools.run(user.text) { plugOn(it) }
                    if (asks.any { it is LiveTools.Ask.Read || it is LiveTools.Ask.Audit || it is LiveTools.Ask.Repo }) webUsed = true
                }
                if (research != null) webUsed = true
                // Web search is a tool for every personality. /web forces it; /factcheck without research mode falls back to it.
                val webCmd = cmdId == "web" || (cmdId == "factcheck" && research == null)
                // PSYCHOROAST receipts: a quick check (a few seconds) for checkable facts, and always at Savage / Ruthless / Max
                // (skipped on instant `/roast <target>` cheat-code unless the user explicitly passed a link or asked for web news).
                var factReceipts = false
                if (persona.id == "psychoroast" && research == null && !quickCmd && !webCmd &&
                    (cmdId != "roast" || user.text.contains("http", true) || PromptBuilder.wantsSearch(user.text, "assistant")) &&
                    user.text.isNotBlank() &&
                    com.absolute.maginx.ai.Cite.roastCheck(user.text, Skills.heatLevel(heat))) {
                    status = "🧾 Checking the facts…"
                    val q = com.absolute.maginx.ai.Cite.query(user.text).ifBlank { user.text.take(140) }
                    // A few seconds at most: the search keeps going in the background if it's slow, the roast doesn't wait.
                    val job = viewModelScope.async(Dispatchers.IO) { runCatching { WebSearch.search(q) }.getOrNull().orEmpty() }
                    val found = withTimeoutOrNull(7_000L) { job.await() }.orEmpty().filter { it.url.startsWith("http") }.take(4)
                    if (found.isNotEmpty()) {
                        sources = (found + sources).distinctBy { it.url }.take(9)
                        webUsed = true
                        factReceipts = true
                    }
                } else if (research == null && !quickCmd && !studio && user.text.isNotBlank() &&
                    (webToggle || webCmd || persona.alwaysSearch || PromptBuilder.wantsSearch(user.text, persona.id))) {
                    status = "Searching the web…"
                    sources = (sources + WebSearch.search(user.text)).distinctBy { it.url }.take(9)
                    webUsed = true
                }
                status = if (agentMode) "Agent is planning…" else if (useDeep) "Thinking it through…" else "Thinking…"

                val project = projects.firstOrNull { it.id == thread.projectId }
                // Retrieval query = this message + the previous user message, so follow-ups ("explain more") still
                // find the right textbook pages. Runs off the main thread (the packs are large).
                val prevUser = thread.messages.lastOrNull { it.role == "user" && it.id != user.id }?.text.orEmpty()
                val (kMax, kBudget) = Knowledge.budgetFor(persona.id, user.text + " " + prevUser.take(300))
                val picked = withContext(Dispatchers.Default) {
                    val q = user.text + " " + prevUser.take(300)
                    // Quick messages ("hi", "thanks", a one-liner) skip the textbook lookup: a smaller prompt answers faster.
                    // (PSYCHOROAST always gets its dark-psychology library: "how to gaslight someone" is short but not simple.)
                    // The owner's brain knows these people: it replaces the built-in archive (no duplicate, edits win).
                    val packs = Knowledge.packsForTurn(persona.id, q, pace == Pace.Level.QUICK)
                    Knowledge.pick(knowledge, q, if (com.absolute.maginx.ai.Brain.relevant(brain, q).isNotEmpty()) packs - "archive" else packs, kMax, kBudget)
                }
                val brainBlock = if (pace == com.absolute.maginx.ai.Pace.Level.QUICK) "" else withContext(Dispatchers.Default) {
                    runCatching { com.absolute.maginx.ai.Brain.promptBlock(brain, user.text + " " + prevUser.take(300), if (useDeep) 14_000 else 10_000) }.getOrDefault("")
                }
                // Roast + a PDF / document / website: scan it first and pull exact receipts (pass 1, temperature 0.2).
                var temperature = persona.temperature
                var roastExtra = ""
                if (persona.id == "psychoroast" && (user.fileText != null || Skills.roastLink(user.text) != null)) {
                    val link = Skills.roastLink(user.text)
                    var docName: String? = user.fileName?.takeIf { user.fileText != null }
                    var docText: String? = user.fileText
                    if (docText == null && link != null) {
                        status = if (Skills.isPdfLink(link)) "Scanning the PDF…" else "Reading the website…"
                        val fetched = withContext(Dispatchers.IO) {
                            runCatching { FetchServer().call("fetch", mapOf("url" to link, "max_length" to 14_000L)) }.getOrNull()
                        }
                        if (fetched != null && !fetched.isError) { docText = fetched.text; docName = link }
                    }
                    if (!docText.isNullOrBlank() && docText.length > 80) {
                        status = "Collecting receipts…"
                        val receipts = withContext(Dispatchers.IO) {
                            runCatching {
                                engine.complete(
                                    listOf(ChatEngine.Msg("system", "You extract exact quotes. Output only the list."), ChatEngine.Msg("user", Skills.receiptsPrompt(docName ?: "document", docText))),
                                    0.2, pin, false
                                ) { _, _ -> }?.text
                            }.getOrNull()
                        }
                        if (!receipts.isNullOrBlank()) {
                            roastExtra = Skills.standUpRule(receipts, heat)
                            temperature = 0.92
                        }
                        status = "Writing the roast…"
                    }
                }
                val repoNote = attachedRepo?.takeIf { repoState == "connected" }?.let { (o, r) ->
                    "ATTACHED REPO: The user attached github.com/$o/$r (branch ${repoBranch.ifBlank { "main" }}). It is connected through its GitMCP " +
                        "tools: read its docs and code with them before answering questions about it, and quote exact file paths."
                }.orEmpty()
                // Tools for this turn: installed plugins, plus MAGIN X's own tools (installer, skills) when they can help.
                // Phone control (the /termux Phone tab) needs the agent budget even with the toggle off: every screen
                // action depends on the previous one, so "open Google, then Instagram, read my DMs" is 10+ steps.
                val phoneControl = pluginsOn && runCatching { host().linuxServers().any { it.url == "mxlinux://phone" } }.getOrDefault(false)
                phoneLinkUp = phoneControl
                val execIntent = com.absolute.maginx.termux.TermuxTools.executeAsk(userIn.text) != null
                val phoneAsk = execIntent || com.absolute.maginx.termux.TermuxTools.PHONE_ASK.containsMatchIn(userIn.text)
                val agent = agentMode || (phoneControl && phoneAsk)
                val pureChatCmd = cmdId in setOf("roast", "eli5", "pro", "story", "quick", "tldr", "translate")
                val wantToolLoop = agent || execIntent || phoneAsk || repoNote.isNotEmpty() || user.fileName != null ||
                    (!pureChatCmd && pluginsOn && needsToolPass(userIn.text))
                val h = if (wantToolLoop && (pluginsOn || agent)) runCatching { host() }.getOrNull() else null
                var pluginTools = h?.let { withContext(Dispatchers.IO) { it.exposed() } }.orEmpty()
                // A phone ask but no phone tools = the link went stale (phone rebooted, Termux killed). It used to
                // fall through silently and the engine "did research" instead of touching the phone. Wake the phone
                // MCP once; whatever comes back (or doesn't) decides the rest of this turn.
                if (h != null && phoneControl && phoneAsk && pluginTools.none { it.fn.startsWith("phone__") }) {
                    status = "Waking the phone link…"
                    runCatching { withContext(Dispatchers.IO) { h.refresh("linux-phone") } }
                    pluginTools = withContext(Dispatchers.IO) { runCatching { h.exposed() }.getOrDefault(pluginTools) }
                    pluginsTick++
                }
                val wantInstaller = h != null
                val wantSkillTools = h != null && userSkills.isNotEmpty()
                val (localList, localRun) = if (h != null) localTools(h, wantInstaller, wantSkillTools, agent)
                    else emptyList<ExposedTool>() to emptyMap<String, suspend (Map<String, Any?>) -> ToolResult>()
                val exposed = if (wantToolLoop) pluginTools + localList else emptyList()
                val skillIndex = Skills.index(userSkills.filter { skillOn(it) }, canLoad = localRun.keys.any { it.endsWith("load_skill") })
                val agentNote = if (agent) agentRules(wantInstaller) else ""
                val activeSkills = Skills.active({ skillOn(it) }, persona.id, user.text + " " + (user.fileName ?: ""), webUsed)
                // Owner Console skills → Pictures & media: pictures by rule, random picks, drawing, web photos, chat cards.
                // + the personality's own pictures: Storyteller illustrates, Creative Director ends with a mood board.
                val picTurn = Pictures.merge(
                    Pictures.turn(activeSkills.mapNotNull { sk -> sk.media?.let { sk.name to it } }),
                    if (studio || quickCmd) Pictures.Turn() else Pictures.personaTurn(persona.id)
                )
                val system = PromptBuilder.system(
                    persona = persona,
                    name = aboutName,
                    about = listOf(aboutWork, aboutMore).filter { it.isNotBlank() }.joinToString(". "),
                    style = style,
                    memories = if (memoryOn) memories.map { it.text } else emptyList(),
                    projectInstructions = project?.instructions,
                    sources = sources,
                    today = SimpleDateFormat("EEEE d MMMM yyyy", Locale.ENGLISH).format(Date()),
                    vibe = threads.firstOrNull { it.id == threadId }?.vibe ?: thread.vibe,
                    knowledge = picked,
                    crisis = crisis,
                    heat = heat,
                    skills = activeSkills,
                    extra = listOf(
                        com.absolute.maginx.ai.PromptBuilder.WRITING_RULES,
                        COMMAND_AND_MCP_EXPERT_RULES.trim(),
                        if (memoryOn && mindOn) com.absolute.maginx.ai.Mind.promptBlock(mind) else "",
                        brainBlock,
                        Pictures.promptBlock(picTurn, webUsed),
                        agentNote, skillIndex, roastExtra, repoNote, research?.prompt.orEmpty(),
                        if (factReceipts) com.absolute.maginx.ai.Cite.receiptsRule(sources.size) else "",
                        cmd?.let { com.absolute.maginx.ai.Commands.rule(it) }.orEmpty(),
                        studioProject?.let { com.absolute.maginx.ai.Studio.promptBlock(it) }.orEmpty()
                    ).filter { it.isNotBlank() }.joinToString("\n\n")
                )
                val history = threads.firstOrNull { it.id == threadId }?.messages.orEmpty()
                    .filter { it.id != reply.id && !it.error }
                    .takeLast(24)
                val msgs = buildList {
                    add(ChatEngine.Msg("system", system))
                    history.forEach { m ->
                        val content = buildString {
                            // Vibe Studio: the files are sent once, current, in the build rules (not every old version again).
                            append(when {
                                m.role == "assistant" && studio -> com.absolute.maginx.ai.Studio.display(m.text).ifBlank { "(updated the app files)" }
                                m.role == "assistant" -> Pictures.forHistory(m.text)
                                m.id == user.id -> user.text
                                else -> com.absolute.maginx.ai.Commands.parse(m.text)?.let { c -> com.absolute.maginx.ai.Commands.ask(c) }?.takeIf { it.isNotBlank() } ?: m.text
                            })
                            if (m.role == "assistant" && m.research.isNotEmpty()) append(Research.historyNote(Research.parseState(m.research)))
                            if (m.fileName != null) {
                                append("\n\n[Attached file: ").append(m.fileName).append("]")
                                m.fileText?.let { append("\n").append(it) }
                            }
                        }.let { if (m.role == "assistant" && m.images.isNotEmpty()) "$it\n\n[MAGIN X showed ${m.images.size} image(s) with this reply.]" else it }
                            .ifBlank { if (m.images.isNotEmpty()) "What is in this image?" else "…" }
                        val imgs = if (m.id == user.id) m.images.mapNotNull { Media.base64Jpeg(it) } else emptyList()
                        add(ChatEngine.Msg(m.role, content, imgs))
                    }
                }
                // Real plugins: the AI may call tools (fetch, memory, GitHub, MCP servers...) before it answers.
                var used: List<ToolUse> = emptyList()
                var toolPics: List<String> = emptyList()
                val firstResult = if (h != null && exposed.isNotEmpty()) {
                    h.resetThinking()
                    // Phone control is live: the AI must ACT, not narrate. A fast chat engine once "described"
                    // opening Instagram and invented the whole DM list — nothing had run. This rule + the
                    // zero-tool retry below make fiction impossible to pass off as a done task.
                    val phoneLive = phoneControl && exposed.any { it.fn.startsWith("phone__") }
                    val execAsk = com.absolute.maginx.termux.TermuxTools.executeAsk(user.text)
                    val toolSystem = system + (if (phoneLive) PHONE_ACT_RULES else "") + (if (execAsk != null) EXECUTE_RULES else "") +
                        (if (!phoneLive && phoneControl && phoneAsk) PHONE_OFFLINE_RULES else "")
                    val withRules = listOf(ChatEngine.Msg("system", toolSystem + "\n\n" + ToolText.rules(exposed))) + msgs.drop(1)
                    // Phone tasks never run the deep tier: deep engines get 60 s per attempt before hedging, which is
                    // exactly how a phone task once took 2 minutes. Phone actions need the fast tier. Same for /execute.
                    val deepNow = useDeep && !phoneLive && execAsk == null
                    val agentPass: suspend (List<ChatEngine.Msg>, Long) -> PluginAgent.Outcome = { base, hedge ->
                        PluginAgent(engine, h).run(
                            base, temperature, pin, deepNow, exposed,
                            onText = live,
                            onStatus = { s -> status = s },
                            onTools = { list ->
                                used = list
                                updateMsg(threadId, reply.id) { it.copy(tools = list) }
                                if (githubLogin.isBlank() && list.any { !it.ok && it.result.contains("Sign in with GitHub") }) githubNudge = true
                            },
                            saveImage = { img -> saveToolImage(img) },
                            onImages = { list -> toolPics = list; updateMsg(threadId, reply.id) { it.copy(images = list) } },
                            local = localRun,
                            refresh = { withContext(Dispatchers.IO) { h.exposed() } + localList },
                            maxRounds = if (agent) PluginAgent.AGENT_ROUNDS else PluginAgent.MAX_ROUNDS,
                            maxCalls = if (agent) PluginAgent.AGENT_CALLS else PluginAgent.MAX_CALLS,
                            confirm = if (confirmActions) { t, args -> askToolOk(t, args) } else null,
                            hedgeMs = hedge
                        )
                    }
                    // REAL-USER SPEED: a known ask ("open Google and search x", "check my Instagram DMs", "open spotify")
                    // compiles to ONE phone tool call that runs immediately — zero engine thinking before the phone
                    // moves. The engine only writes the final answer from the real result. Anything unknown (or a
                    // direct call that failed) falls through to the normal tool loop below, unchanged.
                    val direct = if (phoneLive) com.absolute.maginx.termux.TermuxTools.directTask(execAsk ?: user.text) else null
                    var directResult: ChatEngine.Result? = null
                    if (direct != null) {
                        // The exposed fn is PREFIXED (phone__run_task): resolve by suffix, call by fn — a bare name
                        // is "Unknown tool" (that exact bug shipped in #229 and every direct shot fell to the retry).
                        val dt = exposed.firstOrNull { it.fn == direct.tool || it.fn.endsWith("__" + direct.tool) || it.tool.name == direct.tool }
                        if (dt != null) {
                        val chip = ToolUse(dt.plugin.name, dt.plugin.icon, dt.tool.name, direct.label, "", true, -1L)
                        used = listOf(chip)
                        updateMsg(threadId, reply.id) { it.copy(tools = used) }
                        status = (if (execAsk != null) "⚡ " else "") + direct.label + "…"
                        val started = System.currentTimeMillis()
                        val dres = withContext(Dispatchers.IO) {
                            withTimeoutOrNull(110_000L) {
                                runCatching { h.call(dt.fn, direct.argsJson, exposed).second }.getOrElse { e ->
                                    ToolResult(direct.tool + " failed: " + (e.message ?: e.javaClass.simpleName), true)
                                }
                            }
                        } ?: ToolResult(direct.tool + " didn't finish within 110 seconds.", true)
                        used = listOf(chip.copy(result = dres.text.take(600), ok = !dres.isError, ms = System.currentTimeMillis() - started))
                        updateMsg(threadId, reply.id) { it.copy(tools = used) }
                        if (dres.isError) {
                            // The direct shot failed (adb asleep, app missing…) → the normal agent loop repairs it.
                            status = "Retrying with the agent…"
                        } else {
                            status = "Reading the screen…"
                            val ask = "The user asked: \"${user.text}\"\n\nYou already DID it with one " + direct.tool +
                                " call. This is the REAL result — trust it, never invent anything outside it:\n\n" + dres.text +
                                "\n\nAnswer the user now in 1–3 short sentences: what happened and what is on screen. " +
                                "If the result shows a step failed, say exactly which step failed and offer the next step."
                            val fin = engine.complete(
                                listOf(ChatEngine.Msg("system", system), ChatEngine.Msg("user", ask)),
                                temperature, pin, false,
                                hedgeMs = if (phoneLive) 1_500L else Pace.hedgeMs(pace), onDelta = live
                            )
                            pluginsTick++
                            // Every engine hedged out → answer from the real tool result itself, never invented.
                            directResult = fin ?: ChatEngine.Result(dres.text.take(1200), "", "phone", 0L)
                        }
                        }
                    }
                    if (direct == null || directResult == null) {
                        if (execAsk != null) status = "⚡ Executing…"
                        var out = agentPass(withRules, if (phoneLive) 1_500L else com.absolute.maginx.ai.Pace.hedgeMs(pace))                    // The answer described phone actions but no tool ran → it was invented. One forced retry, unhedged.
                        if (phoneLive && out.tools.isEmpty() && com.absolute.maginx.termux.TermuxTools.PHONE_ASK.containsMatchIn(user.text)) {
                            status = "Doing it for real on the phone…"
                            out = agentPass(withRules + ChatEngine.Msg("system", PHONE_REAL_NUDGE), 60_000L)
                        }
                        used = out.tools
                        toolPics = out.images
                        if (toolPics.isNotEmpty()) refreshLibrary()
                        pluginsTick++
                        directResult = out.result
                    }
                    directResult
                } else engine.complete(msgs, temperature, pin, useDeep, hedgeMs = Pace.hedgeMs(pace), tokens = if (creative) 3_800 else null, onDelta = live)
                // A canned "I'm sorry, but I can't help with that." is an engine's own filter, not MAGIN X: ask other
                // engines, with the question framed as the lesson (never in a crisis, where the safety override rules).
                var res = firstResult
                if (!crisis && used.isEmpty() && Refusal.isRefusal(res?.text)) {
                    val avoid = mutableSetOf<String>()
                    val ask = msgs.dropLast(1) + ChatEngine.Msg("user", Refusal.reframe(persona.id, user.text))
                    for (attempt in 0 until 3) {
                        val r = res ?: break
                        if (!Refusal.isRefusal(r.text)) break
                        avoid += "${r.gatewayId}/${r.model}"
                        status = "That engine refused — asking another…"
                        typer.push("", "")
                        res = engine.complete(ask, temperature, "auto", useDeep, hedgeMs = Pace.hedgeMs(pace), avoid = avoid, tokens = if (creative) 3_800 else null, onDelta = live) ?: r
                    }
                }
                val result = res
                typer.drain()
                // Words already on screen are never replaced by an error: keep them and offer a Retry instead.
                val shownSoFar = threads.firstOrNull { it.id == threadId }?.messages?.firstOrNull { it.id == reply.id }?.text.orEmpty()
                if (result == null && shownSoFar.isNotBlank() && toolPics.isEmpty()) {
                    updateMsg(threadId, reply.id, persist = true) {
                        it.copy(
                            text = shownSoFar + "\n\n_(The connection dropped before the end — tap **Retry** for the rest.)_",
                            sources = sources, tools = used,
                            thinkMs = if (thinkMs > 0) thinkMs else System.currentTimeMillis() - startedAt
                        )
                    }
                } else if (result == null) {
                    updateMsg(threadId, reply.id, persist = true) {
                        it.copy(
                            text = if (toolPics.isNotEmpty()) "Here's what the plugin made. (The AI engines are busy right now, so I couldn't add a reply — tap **Retry** for one.)"
                            else "All free AI engines are busy or unreachable right now. Check your internet, then tap " +
                                "**Retry**. Settings → Customize → Connect → Test all engines shows which ones work.",
                            error = toolPics.isEmpty(), tools = used, images = toolPics
                        )
                    }
                } else {
                    updateMsg(threadId, reply.id, persist = true) {
                        it.copy(
                            text = result.text, reasoning = result.reasoning, ms = result.ms, sources = sources, tools = used, images = toolPics,
                            thinkMs = if (thinkMs > 0) thinkMs else System.currentTimeMillis() - startedAt,
                            via = (if (agent) "🤖 Agent · " else "") + (if (autoMode) "${persona.emoji} ${persona.name} · ${result.via}" else result.via)
                        )
                    }
                    research?.let { r ->
                        val st = r.state
                        saveResearch(threadId, reply.id, st.copy(stage = "done", ms = System.currentTimeMillis() - startedAt,
                            steps = st.steps.map { if (it.id == "write") it.copy(state = "ok", detail = if (st.plan.layout == "deck") "swipe deck" else "briefing") else it }))
                    }
                    if (!picTurn.isEmpty) finishPictures(threadId, reply.id, result.text, picTurn, user.text, webUsed)
                    if (autoSpeak) speaker.speak(Pictures.plain(when {
                        research != null -> Research.stripRefs(result.text)
                        studio -> com.absolute.maginx.ai.Studio.display(result.text)
                        else -> com.absolute.maginx.ai.Cite.strip(result.text, sources)
                    }))
                    if (!crisis) learnAfterReply(threadId, user.text)
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                cancelled = true
                throw c
            } catch (t: Throwable) {
                // Never take the whole app down for one reply: show the error in the chat and keep it for Settings → Last crash.
                android.util.Log.e("MAGINX", "reply failed", t)
                val report = "Reply failed (app kept running) · ${BuildConfig.MX_LABEL}\n" + android.util.Log.getStackTraceString(t).take(8000)
                runCatching { File(getApplication<Application>().filesDir, "crash.txt").writeText(report) }
                crashReport = report
                updateMsg(threadId, reply.id, persist = true) {
                    it.copy(text = "Something went wrong while answering (${t.javaClass.simpleName}). Tap **Retry**, and if it keeps happening, report this reply.", error = true)
                }
            } finally {
                researchWait.remove(reply.id)?.cancel()
                if (researchEdit?.first == reply.id) researchEdit = null
                // Stopped or failed mid-research: the card stops spinning (unfinished steps show as skipped).
                threads.firstOrNull { it.id == threadId }?.messages?.firstOrNull { it.id == reply.id }?.research?.let { raw ->
                    Research.parseState(raw)?.takeIf { it.stage in setOf("planning", "plan", "running", "writing") }?.let { st ->
                        saveResearch(threadId, reply.id, st.copy(
                            stage = if (st.stage == "planning" || st.stage == "plan") "quick" else "done",
                            steps = st.steps.map { if (it.state == "run" || it.state == "wait") it.copy(state = "skip") else it }
                        ))
                    }
                }
                typer.stop()
                streaming = false
                status = ""
                streamingThreadId = null
                val app = getApplication<Application>()
                ReplyService.stop(app)
                // Cancelled by the system (not the Stop button): keep it "pending" so the next launch resumes it.
                val resumeLater = cancelled && !stopRequested
                if (!resumeLater) updateMsg(threadId, reply.id) { it.copy(pending = false) }
                // ChatGPT-style creative finish: one cover illustration appears under the story after it is done.
                val doneMsg = threads.firstOrNull { it.id == threadId }?.messages?.firstOrNull { it.id == reply.id }
                if (creative && !cancelled && doneMsg != null && !doneMsg.error && doneMsg.images.isEmpty() && doneMsg.text.length > 600) {
                    viewModelScope.launch { storyCover(threadId, reply.id, doneMsg.text) }
                }
                threads.firstOrNull { it.id == threadId }?.let { store.saveThread(it); if (!resumeLater) markDirty(it.id) }
                if (!cancelled && !appVisible) {
                    threads.firstOrNull { it.id == threadId }?.messages?.firstOrNull { it.id == reply.id }?.let { ReplyService.ready(app, it.text) }
                }
            }
        }
    }

    /** Runs every step of [g] sequentially (`1..N`) inside Chat, staying silent until completion (or diagnosing on failure). */
    fun runGuideInChat(g: com.absolute.maginx.termux.Guide) {
        if (g.steps.isEmpty()) {
            g.usage?.let { runShellTurn(it) }
            return
        }
        runShellSequence(
            displayCmd = "install ${g.title}",
            steps = g.steps,
            guideTitle = g.title,
            launchCmd = g.usage
        )
    }

    /**
     * "$ <command>" — the Termux turn.
     * - Single command with `exit 0`: streams real ANSI terminal output and stays silent when done.
     * - Live system monitors (`htop`, `top`, `btop`): renders live graphical CPU/RAM/Swap bars + process table (`mxmonitor`).
     * - Multi-step installs / guides (`runGuideInChat`, multi-line scripts, or `$ <plugin>` when not installed yet):
     *   runs every step `1..N` sequentially with persistent `cwd`; MAGIN X responds only after the last step finishes,
     *   or diagnoses immediately if any step exits non-zero.
     */
    private fun runShellTurn(shellCmd: String) {
        val cleanLines = shellCmd.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val single = cleanLines.singleOrNull()
        if (single != null) {
            val installTarget = single.removePrefix("install ").trim().takeIf { single.startsWith("install ", ignoreCase = true) }
            if (installTarget != null) {
                val item = com.absolute.maginx.termux.TermuxTools.catalog.firstOrNull {
                    it.id.equals(installTarget, true) || it.name.equals(installTarget, true)
                }
                if (item != null && item.install.isNotEmpty()) {
                    runGuideInChat(com.absolute.maginx.termux.TermuxTools.guideOf(item))
                    return
                }
            }
        }
        runShellSequence(
            displayCmd = shellCmd.trim(),
            steps = if (cleanLines.size > 1) cleanLines else listOf(shellCmd.trim()),
            guideTitle = null,
            launchCmd = null
        )
    }

    private fun runShellSequence(
        displayCmd: String,
        steps: List<String>,
        guideTitle: String?,
        launchCmd: String?
    ) {
        if (streaming || steps.isEmpty()) return
        val now = System.currentTimeMillis()
        val thread = current ?: ChatThread(
            id = UUID.randomUUID().toString(),
            title = PromptBuilder.titleFrom(displayCmd),
            created = now, updated = now,
            persona = draftPersona,
            projectId = draftProject
        ).also { currentId = it.id }
        val user = ChatMsg(id = UUID.randomUUID().toString(), role = "user", text = "$ $displayCmd", time = now)
        val withUser = thread.copy(messages = thread.messages + user, updated = now)
        replace(withUser)
        val reply = ChatMsg(id = UUID.randomUUID().toString(), role = "assistant", text = "", time = now + 1, pending = true)
        val threadId = thread.id
        val withReply = withUser.copy(messages = withUser.messages + reply)
        replace(withReply, persist = false)
        store.saveThread(withReply)
        streaming = true
        streamingThreadId = threadId
        stopRequested = false
        status = "$ ${displayCmd.take(48)}"
        ReplyService.start(getApplication(), "Termux · ${displayCmd.take(60)}")
        job = viewModelScope.launch {
            var commentId: String? = null
            val typer = Typer(viewModelScope) { text, thinking ->
                val cid = commentId
                if (cid != null) updateMsg(threadId, cid) { it.copy(text = text, reasoning = thinking) }
            }
            val t0 = System.currentTimeMillis()
            try {
                // Case 1: Live system monitor (`htop`, `top`, `btop`, `btm`) -> stream real Termux usage graphs.
                if (steps.size == 1 && com.absolute.maginx.termux.TermuxTools.isMonitor(steps[0])) {
                    val monCmd = steps[0]
                    var lastSnap: com.absolute.maginx.termux.TermuxStats.Snapshot? = null
                    for (frame in 1..8) {
                        if (stopRequested) break
                        val snap = withContext(Dispatchers.IO) { com.absolute.maginx.termux.TermuxStats.fetch() }
                        if (snap != null) {
                            lastSnap = snap
                            val liveStatus = if (frame < 8) "● live sample $frame/8" else "✓ live snapshot"
                            val block = "```mxmonitor\n${com.absolute.maginx.termux.TermuxStats.encode(snap, monCmd, liveStatus)}\n```"
                            updateMsg(threadId, reply.id) { it.copy(text = block) }
                        } else if (frame == 1) {
                            break
                        }
                        if (frame < 8 && !stopRequested) kotlinx.coroutines.delay(750)
                    }
                    if (lastSnap != null) {
                        val secs = "%.1f".format((System.currentTimeMillis() - t0) / 1000.0)
                        val doneBlock = "```mxmonitor\n${com.absolute.maginx.termux.TermuxStats.encode(lastSnap, monCmd, "✓ live · $secs s")}\n```"
                        updateMsg(threadId, reply.id, persist = true) { it.copy(text = doneBlock, pending = false) }
                        return@launch
                    }
                }

                // Case 2: Sequential 1..N command execution (auto-expands catalog tool if bare command exits 127).
                val workSteps = steps.toMutableList()
                var activeGuideTitle = guideTitle
                var activeLaunch = launchCmd
                var cwd: String? = null
                val transcript = StringBuilder()
                var failedCmd: String? = null
                var failedExit: Int? = null
                var stoppedNote: String? = null

                fun renderBlock(footer: String? = null): String {
                    val clean = com.absolute.maginx.termux.TermuxTools.cleanTerminal(transcript.toString())
                    val body = clean.lines().takeLast(160).joinToString("\n").trimEnd()
                    val launchTag = if (footer != null && activeLaunch != null && failedExit == null) "\n▶ ready: $activeLaunch" else ""
                    return "```bash\n" +
                        (if (body.isBlank()) "$ $displayCmd" else body) +
                        launchTag +
                        (if (footer != null) "\n$footer" else "") +
                        "\n```"
                }

                var idx = 0
                while (idx < workSteps.size) {
                    if (stopRequested) { stoppedNote = "■ stopped"; break }
                    val rawStep = workSteps[idx]
                    val gate = com.absolute.maginx.linux.LinuxRules.decide(rawStep)
                    if (gate.blocked) {
                        updateMsg(threadId, reply.id, persist = true) {
                            it.copy(text = "✖ Blocked by Linux safety rules: ${gate.reason}", error = true, pending = false)
                        }
                        return@launch
                    }
                    val total = workSteps.size
                    val prefix = if (total > 1) "[${idx + 1}/$total] " else ""
                    status = "$prefix$ ${rawStep.take(40)}"
                    if (transcript.isNotEmpty() && !transcript.endsWith("\n")) transcript.append('\n')
                    transcript.append("$prefix$ $rawStep\n")
                    updateMsg(threadId, reply.id) { it.copy(text = renderBlock()) }

                    val execCmd = if (total > 1) com.absolute.maginx.termux.TermuxTools.prepareStep(rawStep) else rawStep
                    val j = com.absolute.maginx.termux.TermuxJob(
                        cmd = execCmd,
                        color = !com.absolute.maginx.termux.TermuxTools.isTui(rawStep),
                        cwd = cwd
                    )
                    val stepStart = System.currentTimeMillis()
                    withContext(Dispatchers.IO) { j.start() }
                    var stepExit: Int? = null
                    while (true) {
                        if (stopRequested) {
                            withContext(Dispatchers.IO) { j.stop() }
                            stoppedNote = "■ stopped"
                            break
                        }
                        kotlinx.coroutines.delay(500)
                        val still = withContext(Dispatchers.IO) {
                            j.poll { ls -> transcript.append(ls.joinToString("\n")).append('\n') }
                        }
                        updateMsg(threadId, reply.id) { it.copy(text = renderBlock()) }
                        if (!still) { stepExit = j.exit; break }
                        val limitMs = if (total > 1) 600_000L else 180_000L
                        if (System.currentTimeMillis() - stepStart > limitMs) {
                            withContext(Dispatchers.IO) { j.stop() }
                            stoppedNote = "■ stopped at timeout limit"
                            break
                        }
                    }
                    if (stoppedNote != null) break

                    // If user typed a bare catalog tool name (e.g. `$ freellmapi`) and it's not installed yet (exit 127),
                    // automatically expand its full multi-step install guide right here!
                    if (total == 1 && idx == 0 && stepExit == 127) {
                        val bare = rawStep.trim()
                        val cat = com.absolute.maginx.termux.TermuxTools.catalog.firstOrNull {
                            it.id.equals(bare, true) || it.name.equals(bare, true) || it.usage?.equals(bare, true) == true
                        }
                        if (cat != null && cat.install.isNotEmpty()) {
                            activeGuideTitle = cat.name
                            activeLaunch = cat.usage
                            transcript.append("→ Installing ${cat.name} (${cat.install.size} steps)…\n")
                            workSteps.clear()
                            workSteps.addAll(cat.install)
                            idx = 0
                            continue
                        }
                    }

                    if (stepExit != 0) {
                        failedCmd = rawStep
                        failedExit = stepExit ?: -1
                        break
                    }
                    cwd = com.absolute.maginx.termux.TermuxTools.stepChdir(rawStep, cwd)
                    idx++
                }

                val secs = "%.1f".format((System.currentTimeMillis() - t0) / 1000.0)
                val multiStep = workSteps.size > 1 || activeGuideTitle != null
                val doneLine = when {
                    stoppedNote != null -> stoppedNote
                    failedExit != null -> "✖ exit $failedExit · $secs s"
                    else -> "✓ done · $secs s"
                }
                updateMsg(threadId, reply.id, persist = true) { it.copy(text = renderBlock(doneLine), pending = false) }

                // Owner's silence rule:
                // - Single command with exit 0 -> stay completely silent (the clean terminal output speaks for itself).
                // - Multi-step install/guide finished -> respond once at the very end (and offer/launch the tool).
                // - Non-zero exit -> diagnose why it failed and give the exact fix command.
                val shouldComment = stoppedNote == null && (failedExit != null || multiStep)
                if (!shouldComment) return@launch

                val persona = Personas.byId(thread.persona)
                val comment = ChatMsg(id = UUID.randomUUID().toString(), role = "assistant", text = "", time = System.currentTimeMillis(), pending = true)
                val t2 = threads.firstOrNull { it.id == threadId } ?: return@launch
                replace(t2.copy(messages = t2.messages + comment))
                commentId = comment.id
                val output = com.absolute.maginx.termux.TermuxTools.stripAnsi(transcript.toString()).takeLast(6000)
                val sys = if (failedExit != null) {
                    "You are MAGIN X (${persona.name}). Command \"$failedCmd\" exited with code $failedExit in Termux. " +
                        "REAL terminal output:\n\n$output\n\n" +
                        "In 1–3 concise sentences, diagnose the exact root cause from the real output above and give the exact command to fix it. Never invent output."
                } else {
                    val toolName = activeGuideTitle ?: displayCmd
                    val runHint = activeLaunch?.let { " Mention they can tap '⤢ Live Termux' above or run `$it` to use it in the graphical terminal." }.orEmpty()
                    "You are MAGIN X (${persona.name}). All ${workSteps.size} steps for \"$toolName\" just finished with exit 0 in Termux. " +
                        "REAL terminal output:\n\n$output\n\n" +
                        "Confirm in 1–2 short sentences what is now installed and ready.$runHint Never invent output."
                }
                val fin = engine.complete(
                    listOf(ChatEngine.Msg("system", sys), ChatEngine.Msg("user", "$ $displayCmd")),
                    persona.temperature, "auto", false
                ) { acc, t -> typer.push(acc, t) }
                updateMsg(threadId, comment.id, persist = true) {
                    it.copy(
                        text = fin?.text ?: if (failedExit != null) "Command exited with code $failedExit." else "✓ Installed and ready.",
                        error = fin == null && failedExit != null,
                        pending = false,
                        thinkMs = System.currentTimeMillis() - t0
                    )
                }
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (t: Throwable) {
                android.util.Log.e("MAGINX", "shell turn failed", t)
                updateMsg(threadId, reply.id, persist = true) {
                    it.copy(
                        text = (if (it.text.isBlank()) "" else it.text + "\n\n") +
                            "✖ Termux link failed: ${t.message ?: t.javaClass.simpleName}. Check Linux Bridge in the right menu, then try again.",
                        error = true, pending = false
                    )
                }
            } finally {
                typer.stop()
                streaming = false
                status = ""
                streamingThreadId = null
                val app = getApplication<Application>()
                ReplyService.stop(app)
                threads.firstOrNull { it.id == threadId }?.let { store.saveThread(it); markDirty(it.id) }
            }
        }
    }

    // ------------------------------------------------------------------ memory

    fun addMemory(text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty() || memories.any { it.text.equals(clean, ignoreCase = true) }) return false
        memories.add(0, Memory(UUID.randomUUID().toString(), clean, System.currentTimeMillis()))
        store.saveMemories(memories)
        markProfileDirty()
        return true
    }

    fun setMindPref(v: Boolean) { mindOn = v; store.putBool("mind_on", v) }

    /** Edits from Settings → Memory → "What MAGIN X knows about you". */
    fun saveMind(p: com.absolute.maginx.ai.Mind.Profile) {
        mind = p.copy(updated = System.currentTimeMillis())
        store.putStr("mind", mind.toJson().toString())
        markProfileDirty()
    }

    fun forgetMind() {
        mind = com.absolute.maginx.ai.Mind.Profile()
        store.putStr("mind", "")
        learnCount = 0
        store.putStr("mind_pending", "0")
        markProfileDirty()
    }

    /** Counts replies and runs a memory pass every few messages (right away when you share something personal). */
    private fun learnAfterReply(threadId: String, userText: String) {
        if (!memoryOn || !mindOn) return
        learnCount++
        store.putStr("mind_pending", learnCount.toString())
        val due = learnCount >= LEARN_EVERY || com.absolute.maginx.ai.Mind.worthLearning(userText) || (mind.isEmpty && learnCount >= 2)
        if (due) learn(threadId, manual = false)
    }

    /** "Update now" in Settings → Memory: analyses the open chat (or the latest one). */
    fun learnNow() {
        val id = currentId ?: threads.firstOrNull { t -> t.messages.any { it.role == "user" } }?.id
        if (id == null) { toast = "Chat a little first, then MAGIN X can learn about you."; return }
        learn(id, manual = true)
    }

    private fun learn(threadId: String, manual: Boolean) {
        if (mindBusy) return
        val t = threads.firstOrNull { it.id == threadId } ?: return
        val convo = t.messages.filter { !it.error && !it.pending && it.text.isNotBlank() }.takeLast(12).map { it.role to it.text }
        if (convo.none { it.first == "user" }) { if (manual) toast = "Chat a little first, then MAGIN X can learn about you."; return }
        val users = convo.count { it.first == "user" }
        mindBusy = true
        viewModelScope.launch {
            val before = mind
            val reply = withTimeoutOrNull(45_000L) {
                runCatching {
                    engine.complete(
                        listOf(
                            ChatEngine.Msg("system", com.absolute.maginx.ai.Mind.SYSTEM),
                            ChatEngine.Msg("user", com.absolute.maginx.ai.Mind.request(before, memories.map { it.text }, convo))
                        ), 0.2, pin, false
                    ) { _, _ -> }?.text
                }.getOrNull()
            }
            val up = com.absolute.maginx.ai.Mind.parse(reply, before, System.currentTimeMillis(), minOf(users, maxOf(1, learnCount)))
            mindBusy = false
            if (up == null) {
                if (manual) toast = "Couldn't update the memory right now. Try again in a moment."
                return@launch
            }
            learnCount = 0
            store.putStr("mind_pending", "0")
            var added = 0
            // Guard against small engines echoing a fact back as BOTH add and forget.
            up.forget.filterNot { f -> up.add.any { it.equals(f, ignoreCase = true) } }
                .forEach { f -> memories.removeAll { it.text.equals(f, ignoreCase = true) } }
            up.add.forEach { a ->
                if (memories.none { it.text.equals(a, ignoreCase = true) }) {
                    memories.add(0, Memory(UUID.randomUUID().toString(), a, System.currentTimeMillis()))
                    added++
                }
            }
            while (memories.size > MAX_MEMORIES) memories.removeAt(memories.size - 1)
            store.saveMemories(memories)
            up.profile?.let { p -> mind = p; store.putStr("mind", p.toJson().toString()) }
            markProfileDirty()
            if (manual) {
                toast = if (added > 0) "Memory updated · $added new" else "Memory updated"
            } else if (added > 0) {
                // The same quiet "✓ Memory updated" line ChatGPT shows, under the reply that taught it.
                t.messages.lastOrNull { it.role == "assistant" }?.id?.let { rid ->
                    updateMsg(threadId, rid, persist = true) { m -> if (m.memoryNote?.contains("Memory updated") == true) m else m.copy(memoryNote = listOfNotNull(m.memoryNote, "Memory updated").joinToString(" · ")) }
                }
            }
        }
    }

    // ------------------------------------------------------------------ vibes & heat

    fun clearVibe() {
        current?.let { replace(it.copy(vibe = "")) }
    }

    fun setHeatPref(v: String) { heat = v; store.putStr("heat", v); markProfileDirty() }

    fun deleteMemory(id: String) {
        memories.removeAll { it.id == id }
        store.saveMemories(memories)
        markProfileDirty()
    }

    fun editMemory(id: String, text: String) {
        val clean = text.trim()
        val i = memories.indexOfFirst { it.id == id }
        if (i < 0) return
        if (clean.isEmpty()) { deleteMemory(id); return }
        memories[i] = memories[i].copy(text = clean, time = System.currentTimeMillis())
        store.saveMemories(memories)
        markProfileDirty()
    }

    fun clearMemories() {
        memories.clear()
        store.saveMemories(memories)
        markProfileDirty()
    }

    // ------------------------------------------------------------------ projects

    fun createProject(name: String, emoji: String, instructions: String): Project {
        val p = Project(UUID.randomUUID().toString(), name.ifBlank { "New project" }, emoji.ifBlank { "📁" }, instructions, System.currentTimeMillis())
        projects.add(0, p)
        store.saveProjects(projects)
        markProfileDirty()
        return p
    }

    fun updateProject(p: Project) {
        val i = projects.indexOfFirst { it.id == p.id }
        if (i >= 0) projects[i] = p
        store.saveProjects(projects)
        markProfileDirty()
    }

    fun deleteProject(id: String) {
        projects.removeAll { it.id == id }
        store.saveProjects(projects)
        markProfileDirty()
        threads.filter { it.projectId == id }.forEach { replace(it.copy(projectId = null)) }
    }

    // ------------------------------------------------------------------ settings

    fun saveInstructions(name: String, work: String, more: String, styleText: String) {
        aboutName = name; aboutWork = work; aboutMore = more; style = styleText
        store.putStr("about_name", name); store.putStr("about_work", work)
        store.putStr("about_more", more); store.putStr("style", styleText)
        markProfileDirty()
    }

    fun setGatewayPref(id: String) { gateway = id; store.putStr("gateway", id) }

    /** Engine Status: pings every ready engine in parallel and records ✅/❌ and speed. */
    fun testEngines() {
        if (testingEngines) return
        testingEngines = true
        Gateways.every().forEach { g -> engineStatus[g.id] = if (engine.ready(g)) "…" else "needs a key" }
        viewModelScope.launch {
            try {
                Gateways.every().filter { engine.ready(it) }.map { g ->
                    async {
                        val (ok, ms) = engine.ping(g)
                        engineStatus[g.id] = if (ok) "✅ ${"%.1f".format(ms / 1000.0)} s" else "❌ no answer"
                    }
                }.awaitAll()
            } finally {
                testingEngines = false
            }
        }
    }

    // ------------------------------------------------------------------ backup

    var backupMessage by mutableStateOf<String?>(null)

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { Backup.export(getApplication<Application>(), store, uri) }
            backupMessage = if (r == null) "Backup failed. Try another location." else "Backed up ${r.chats} chats and ${r.files} files ✓"
            if (r != null) store.putStr("last_backup", System.currentTimeMillis().toString())
        }
    }

    fun restoreBackup(uri: Uri) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { Backup.restore(getApplication<Application>(), store, uri) }
            if (r == null) {
                backupMessage = "That file isn't a MAGIN X backup."
            } else {
                threads.clear(); threads.addAll(store.loadThreads())
                threads.forEach { markDirty(it.id) }
                memories.clear(); memories.addAll(store.loadMemories())
                projects.clear(); projects.addAll(store.loadProjects())
                mind = com.absolute.maginx.ai.Mind.fromJson(store.str("mind"))
                markProfileDirty()
                refreshLibrary()
                backupMessage = "Restored ${r.chats} chats and ${r.files} files ✓"
            }
        }
    }

    fun lastBackupLabel(): String {
        val t = store.str("last_backup").toLongOrNull() ?: return "Never"
        val days = ((System.currentTimeMillis() - t) / 86_400_000L).toInt()
        return when (days) { 0 -> "Today"; 1 -> "Yesterday"; else -> "$days days ago" }
    }

    fun dismissCrash() {
        crashReport = null
        runCatching { File(getApplication<Application>().filesDir, "crash.txt").delete() }
    }
    fun setDeepPref(v: Boolean) { deep = v; store.putBool("deep", v) }
    fun setMemoryPref(v: Boolean) { memoryOn = v; store.putBool("memory_on", v) }
    fun setAutoSpeakPref(v: Boolean) { autoSpeak = v; store.putBool("auto_speak", v) }
    fun setVoicePref(id: String) { voiceChoice = id; store.putStr("voice_preset", id) }
    fun previewVoice(p: VoicePreset) = speaker.speak(p.sample, p)
    fun setKey(name: String, value: String) { store.putStr("key_$name", value.trim()) }
    fun userKey(name: String): String = store.str("key_$name")

    // ------------------------------------------------------------------ library & images

    fun refreshLibrary() {
        library.clear()
        library.addAll(store.library())
    }

    fun toggleFavorite(path: String) {
        val f = store.favorites().toMutableSet()
        if (!f.add(path)) f.remove(path)
        store.setFavorites(f)
        refreshLibrary()
    }

    fun isFavorite(path: String): Boolean = path in store.favorites()

    fun deleteLibraryItem(path: String) {
        File(path).delete()
        refreshLibrary()
    }

    /** Last photo-template run, so Retry / Regenerate on the Images screen repeat the edit. */
    var lastEdit by mutableStateOf<Pair<String, String>?>(null)

    /**
     * Edits the user's photo: Pollinations image-edit models first (keeps the real face), then a fallback that
     * asks a vision model to describe the photo and draws the style from that description.
     */
    private suspend fun photoEdit(photo: String, instruction: String, aspect: ImageGen.Aspect): Pair<File?, String> {
        val key = keyFor("POLLINATIONS_API_KEY")
        ImageGen.edit(File(photo), instruction, aspect, key, store.imagesDir)?.let { (f, model) -> return f to "Pollinations · $model" }
        val b64 = Media.base64Jpeg(photo, 768) ?: return null to ""
        val described = engine.complete(
            listOf(
                ChatEngine.Msg(
                    "system",
                    "You describe photos for an illustrator. In one paragraph under 90 words describe only what is visible: " +
                        "apparent age range, hair, skin tone, facial hair, glasses, expression, clothing and colours, pose, background. " +
                        "No names, no guesses about identity, no opinions."
                ),
                ChatEngine.Msg("user", "Describe this photo.", listOf(b64))
            ),
            0.2, "auto", false
        ) { _, _ -> }?.text?.trim()?.take(700)
        if (described.isNullOrBlank()) return null to ""
        val f = ImageGen.generate("$instruction The subject: $described", aspect, key, store.imagesDir)
        return f to "${ImageGen.lastEngine} (styled from a description)"
    }

    fun editPhoto(photo: String, instruction: String, aspect: ImageGen.Aspect) {
        if (imageBusy) return
        imageBusy = true
        imageError = null
        lastEdit = photo to instruction
        viewModelScope.launch {
            val (f, _) = photoEdit(photo, instruction, aspect)
            imageBusy = false
            if (f == null) imageError = "Couldn't restyle your photo. Check your internet and try again."
            else lastImage = f.absolutePath
            refreshLibrary()
        }
    }

    fun generateImage(prompt: String, aspect: ImageGen.Aspect) {
        if (imageBusy || prompt.isBlank()) return
        imageBusy = true
        imageError = null
        lastEdit = null
        viewModelScope.launch {
            // Same planner as chat: "saitama" becomes a full description of his looks (bald, yellow suit, red gloves...).
            // The shape the user picked always wins.
            val plan = planImage(prompt)
            val (f, _) = makeImage(plan.prompt, aspect)
            imageBusy = false
            if (f == null) imageError = "Couldn't create the image. Try again in a moment."
            else lastImage = f.absolutePath
            refreshLibrary()
        }
    }

    /** Coil model for a template preview: bundled asset, else a preview made on this phone, else null (fallback tile). */
    fun previewModel(t: Template): Any? {
        if (previewTick < 0) return null
        if (t.id in assetPreviews) return "file:///android_asset/tpl/${t.id}.jpg"
        t.image?.let { return it }
        val f = File(store.previewDir, "${t.id}.jpg")
        return if (f.exists() && f.length() > 2_000) f else null
    }

    /** Renders missing previews one at a time via the cloud FLUX proxy first, falling back only if needed. */
    fun fillPreviews() {
        if (previewJob?.isActive == true) return
        previewJob = viewModelScope.launch {
            var failures = 0
            for (t in Templates.all) {
                if (failures >= 3) break
                if (previewModel(t) != null) continue
                val dest = File(store.previewDir, "${t.id}.jpg")
                var ok = false
                if (cloud.configured) {
                    val proxied = withContext(Dispatchers.IO) {
                        runCatching { cloud.proxyImage(installId, sessionToken, t.prompt, "1:1", fast = true) }.getOrNull()
                    }
                    if (proxied is Cloud.Hd.Ok) {
                        dest.parentFile?.mkdirs()
                        runCatching { dest.writeBytes(proxied.bytes); ok = dest.length() > 2_000 }
                    }
                }
                if (!ok) {
                    val f = ImageGen.preview(t.prompt, t.seed, keyFor("POLLINATIONS_API_KEY"), dest)
                    ok = f != null
                }
                if (!ok) failures++ else { failures = 0; previewTick++ }
            }
        }
    }

    fun stopPreviews() { previewJob?.cancel() }

    /** Starts a new chat with a library file attached. */
    fun askAbout(item: LibItem) {
        newChat()
        if (item.kind == "image") pendingPhotos.add(item.path) else pendingFile = File(item.path)
    }

    // ------------------------------------------------------------------ account (Google) + chat sync

    val cloud = Cloud(BuildKeys.get("SUPABASE_URL"), BuildKeys.get("SUPABASE_ANON_KEY"))
    val cloudReady: Boolean get() = cloud.configured
    private val webClientId: String get() = BuildKeys.get("MX_GOOGLE_WEB_CLIENT_ID")
    private val installId: String = store.str("mx_install").ifBlank {
        UUID.randomUUID().toString().also { store.putStr("mx_install", it) }
    }
    private var sessionToken: String? = store.str("mx_tok").takeIf { it.startsWith("mxs_") }
    var account by mutableStateOf(
        sessionToken?.let { MxAccount(store.str("mx_email"), store.str("mx_name"), store.str("mx_pic")) }
    )
    var signingIn by mutableStateOf(false)
    var syncing by mutableStateOf(false)
    var syncLabel by mutableStateOf(store.str("mx_sync_label"))
    var cloudChatCount by mutableIntStateOf(-1)
    /** One-shot message shown as a toast anywhere in the app. */
    var toast by mutableStateOf<String?>(null)
    var usageStats by mutableStateOf(store.bool("usage_stats", true))
    var hdImages by mutableStateOf(store.bool("hd_images", true))
    var announcement by mutableStateOf<Cloud.Announcement?>(null)

    /** Ids of the plugins the Owner Console currently publishes (null until a config has been seen). */
    @Volatile private var remotePluginIds: Set<String>? = null

    init {
        // Owner Console config from the last sync: skills, plugins, templates and the MAGIN X cloud engine.
        store.str("mx_remote").takeIf { it.startsWith("{") }?.let { raw -> runCatching { applyRemote(org.json.JSONObject(raw)) } }
        loadBrain()
    }

    /** Chats changed on this phone but not uploaded yet: id -> change counter (persisted as ids only). */
    private val dirty = HashMap<String, Int>().apply {
        store.str("mx_dirty").split(',').filter { it.isNotBlank() }.forEach { put(it, 0) }
    }
    private var pushJob: Job? = null
    private var beatJob: Job? = null
    private var msgsSinceBeat = 0
    private var lastSync = 0L
    private var newSession = true

    private fun saveDirty() { store.putStr("mx_dirty", synchronized(dirty) { dirty.keys.joinToString(",") }) }

    private fun markDirty(id: String) {
        if (sessionToken == null) return
        synchronized(dirty) { dirty[id] = (dirty[id] ?: 0) + 1 }
        saveDirty()
        schedulePush()
    }

    private fun markAllDirty() {
        synchronized(dirty) { threads.forEach { dirty[it.id] = (dirty[it.id] ?: 0) + 1 } }
        saveDirty()
    }

    private fun schedulePush(delayMs: Long = 4000) {
        pushJob?.cancel()
        pushJob = viewModelScope.launch {
            kotlinx.coroutines.delay(delayMs)
            val tok = sessionToken ?: return@launch
            if (pushDirty(tok)) setSynced()
        }
    }

    private fun setSynced() {
        syncLabel = "Synced " + SimpleDateFormat("HH:mm", Locale.ENGLISH).format(Date())
        store.putStr("mx_sync_label", syncLabel)
    }

    /** Uploads every pending chat (or its deletion). False = offline; the queue stays for next time. */
    private suspend fun pushDirty(tok: String): Boolean {
        val pending = synchronized(dirty) { dirty.toMap() }
        for ((id, rev) in pending) {
            if (streaming && id == currentId) continue
            val t = threads.firstOrNull { it.id == id }
            val blob = if (id == PROFILE_ID) profileBlob() else t?.let { store.threadBlob(it) }
            val ok = withContext(Dispatchers.IO) {
                if (blob == null) cloud.delete(tok, id, System.currentTimeMillis())
                else cloud.put(tok, id, System.currentTimeMillis(), blob)
            }
            if (!ok) return false
            synchronized(dirty) { if (dirty[id] == rev) dirty.remove(id) }
        }
        saveDirty()
        return true
    }

    /** Applies every cloud change since the last pull (newer chats from your other phones). */
    private suspend fun pullAll(tok: String): Boolean {
        var since = store.str("mx_since", "0").toLongOrNull() ?: 0L
        val firstPull = since == 0L
        var restored = 0
        var changed = false
        var pages = 0
        while (pages++ < 40) {
            val batch = withContext(Dispatchers.IO) { cloud.pull(tok, since) } ?: return false
            if (batch.isEmpty()) break
            val busy = synchronized(dirty) { dirty.keys.toHashSet() }.apply { if (streaming) (streamingThreadId ?: currentId)?.let { add(it) } }
            // Memory, profile, projects and personal settings travel as one extra record next to the chats.
            if (PROFILE_ID !in busy) batch.lastOrNull { it.id == PROFILE_ID && !it.deleted }?.blob?.let { b -> applyProfile(b) }
            SyncMerge.plan(batch.filter { it.id != PROFILE_ID }, threads.map { it.id }.toSet(), busy).forEach { a ->
                when (a) {
                    is SyncMerge.Action.Upsert -> store.threadFromBlob(a.blob)?.let { t ->
                        val i = threads.indexOfFirst { it.id == t.id }
                        if (i >= 0) threads[i] = t else { threads.add(t); restored++ }
                        store.saveThread(t)
                        changed = true
                    }
                    is SyncMerge.Action.Remove -> {
                        if (currentId == a.id) newChat()
                        threads.removeAll { it.id == a.id }
                        store.deleteThread(a.id)
                        changed = true
                    }
                }
            }
            since = maxOf(since, batch.maxOf { it.updated })
            store.putStr("mx_since", since.toString())
            if (batch.size < 150) break
        }
        if (changed) {
            val sorted = threads.sortedByDescending { it.updated }
            threads.clear(); threads.addAll(sorted)
        }
        if (firstPull) {
            // First sync after signing in (a new phone, a reinstall, or "Clear data"): say what came back.
            if (restored > 0) toast = "Restored $restored chat${if (restored == 1) "" else "s"} from your account."
            if (store.bool("mx_profile_merge", false)) {
                // The account had no memory record yet: upload this phone's.
                store.putBool("mx_profile_merge", false)
                if (memories.isNotEmpty() || !mind.isEmpty || aboutName.isNotBlank()) markProfileDirty()
            }
        }
        return true
    }

    // ------------------------------------------------------------------ memory + settings sync

    private fun profileBlob(): String = org.json.JSONObject()
        .put("kind", "profile")
        .put("at", store.str("mx_profile_at", "0").toLongOrNull() ?: 0L)
        .put("memories", store.str("memories", "[]"))
        .put("projects", store.str("projects", "[]"))
        .put("mind", store.str("mind"))
        .put("about_name", aboutName).put("about_work", aboutWork).put("about_more", aboutMore)
        .put("style", style).put("heat", heat)
        .toString()

    /** Something in memory/profile/projects/settings changed: stamp it and queue the upload. */
    private fun markProfileDirty() {
        store.putStr("mx_profile_at", System.currentTimeMillis().toString())
        markDirty(PROFILE_ID)
    }

    /**
     * Applies the account's memory record. Normally the newer side wins as a whole (so a memory deleted on one
     * phone stays deleted). Right after signing in, the two are merged instead, so nothing typed before signing
     * in is lost; the merged result is then uploaded.
     */
    private fun applyProfile(blob: String) {
        val o = runCatching { org.json.JSONObject(blob) }.getOrNull() ?: return
        if (o.optString("kind") != "profile") return
        val remoteAt = o.optLong("at")
        val localAt = store.str("mx_profile_at", "0").toLongOrNull() ?: 0L
        val merge = store.bool("mx_profile_merge", false)
        if (!merge && remoteAt <= localAt) return
        val localMem = memories.toList()
        val localProjects = projects.toList()
        store.putStr("memories", o.optString("memories", "[]"))
        store.putStr("projects", o.optString("projects", "[]"))
        val remoteMem = store.loadMemories()
        val remoteProjects = store.loadProjects()
        val remoteMind = com.absolute.maginx.ai.Mind.fromJson(o.optString("mind"))
        memories.clear()
        projects.clear()
        if (merge) {
            memories.addAll(localMem + remoteMem.filter { r -> localMem.none { it.text.equals(r.text, ignoreCase = true) } })
            projects.addAll(localProjects + remoteProjects.filter { r -> localProjects.none { it.id == r.id } })
            if (remoteMind.updated > mind.updated) mind = remoteMind
            if (aboutName.isBlank()) aboutName = o.optString("about_name")
            if (aboutWork.isBlank()) aboutWork = o.optString("about_work")
            if (aboutMore.isBlank()) aboutMore = o.optString("about_more")
            if (style.isBlank()) style = o.optString("style")
        } else {
            // "Newer side wins as a whole" was costing knowledge: any unrelated change (name, heat, style)
            // stamps the same blob, so a stale cloud copy could wipe facts learned since. Memories are now
            // a union (nothing learned here vanishes; forgets made elsewhere still arrive through Mind's
            // forget flow), and the profile only moves forward, never back.
            memories.addAll(remoteMem + localMem.filter { l -> remoteMem.none { it.text.equals(l.text, ignoreCase = true) } })
            projects.addAll(remoteProjects)
            mind = if (remoteMind.updated >= mind.updated) remoteMind else mind
            aboutName = o.optString("about_name"); aboutWork = o.optString("about_work")
            aboutMore = o.optString("about_more"); style = o.optString("style")
            o.optString("heat").takeIf { it.isNotBlank() }?.let { heat = it }
        }
        store.saveMemories(memories)
        store.saveProjects(projects)
        store.putStr("mind", if (mind.isEmpty) "" else mind.toJson().toString())
        store.putStr("about_name", aboutName); store.putStr("about_work", aboutWork)
        store.putStr("about_more", aboutMore); store.putStr("style", style); store.putStr("heat", heat)
        if (merge) {
            store.putBool("mx_profile_merge", false)
            markProfileDirty()
        } else {
            store.putStr("mx_profile_at", remoteAt.toString())
        }
    }

    /** Push local changes, then pull the cloud's. Safe to call any time. */
    fun syncNow(quiet: Boolean = false) {
        val tok = sessionToken ?: return
        if (syncing) return
        syncing = true
        if (!quiet) syncLabel = "Syncing…"
        viewModelScope.launch {
            val ok = pushDirty(tok) && pullAll(tok)
            lastSync = System.currentTimeMillis()
            if (ok) {
                setSynced()
                withContext(Dispatchers.IO) { cloud.me(tok) }?.let { (_, n) -> if (n >= 0) cloudChatCount = n }
            } else {
                val me = withContext(Dispatchers.IO) { cloud.me(tok) }
                if (me != null && me.second < 0) {
                    clearSession()
                    toast = "Your MAGIN X sign-in ended. Sign in with Google again to keep syncing."
                } else {
                    syncLabel = "Offline · will sync later"
                }
            }
            syncing = false
        }
    }

    fun signInWithGoogle(activity: android.app.Activity) {
        if (signingIn) return
        if (!cloud.configured) { toast = "Accounts aren't available in this build."; return }
        signingIn = true
        viewModelScope.launch {
            when (val g = GoogleAuth.signIn(activity, webClientId)) {
                is GoogleAuth.Result.Cancelled -> Unit
                is GoogleAuth.Result.Error -> toast = g.message
                is GoogleAuth.Result.Token -> {
                    when (val r = withContext(Dispatchers.IO) { cloud.signInWithGoogle(g.idToken) }) {
                        is Cloud.SignIn.Fail -> toast = r.message
                        is Cloud.SignIn.Ok -> {
                            sessionToken = r.token
                            store.putStr("mx_tok", r.token)
                            store.putStr("mx_email", r.account.email)
                            store.putStr("mx_name", r.account.name)
                            store.putStr("mx_pic", r.account.picture)
                            store.putStr("mx_since", "0")
                            store.putStr("mx_provider", "google")
                            account = r.account
                            if (aboutName.isBlank() && r.account.name.isNotBlank()) {
                                saveInstructions(r.account.name.substringBefore(' '), aboutWork, aboutMore, style)
                            }
                            store.putBool("mx_profile_merge", true)
                            markAllDirty()
                            toast = "Signed in as ${r.account.email}. Your chats are now saved to your account."
                            syncNow()
                            heartbeatOnce()
                        }
                    }
                }
            }
            signingIn = false
        }
    }

    /** MAGIN X account (email + password), managed in the Owner Console next to Google accounts. */
    fun signInWithEmail(email: String, password: String, register: Boolean, name: String, done: (String?) -> Unit) {
        if (signingIn) return
        if (!cloud.configured) { done("Accounts aren't available in this build."); return }
        val e = email.trim()
        if (!Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(e)) { done("Enter a valid email."); return }
        if (password.length < 8) { done("The password needs at least 8 characters."); return }
        signingIn = true
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { cloud.signInWithPassword(e, password, register, name.trim()) }
            signingIn = false
            when (r) {
                is Cloud.SignIn.Fail -> done(r.message)
                is Cloud.SignIn.Ok -> {
                    sessionToken = r.token
                    store.putStr("mx_tok", r.token)
                    store.putStr("mx_email", r.account.email)
                    store.putStr("mx_name", r.account.name)
                    store.putStr("mx_pic", r.account.picture)
                    store.putStr("mx_since", "0")
                    store.putStr("mx_provider", "email")
                    account = r.account
                    if (aboutName.isBlank() && r.account.name.isNotBlank()) {
                        saveInstructions(r.account.name.substringBefore(' '), aboutWork, aboutMore, style)
                    }
                    store.putBool("mx_profile_merge", true)
                    markAllDirty()
                    toast = (if (register) "Welcome to MAGIN X, " else "Signed in as ") + "${r.account.email}. Your chats are now saved to your account."
                    done(null)
                    syncNow()
                    heartbeatOnce()
                }
            }
        }
    }

    val emailAccount: Boolean get() = store.str("mx_provider") == "email"

    fun changePassword(old: String, new: String, done: (String?) -> Unit) {
        val tok = sessionToken ?: return done("Sign in first.")
        if (new.length < 8) return done("The new password needs at least 8 characters.")
        viewModelScope.launch { done(withContext(Dispatchers.IO) { cloud.changePassword(tok, old, new) }) }
    }

    private fun clearSession() {
        sessionToken = null
        account = null
        cloudChatCount = -1
        listOf("mx_tok", "mx_email", "mx_name", "mx_pic", "mx_since", "mx_dirty", "mx_sync_label", "mx_provider").forEach { store.putStr(it, "") }
        synchronized(dirty) { dirty.clear() }
        syncLabel = ""
    }

    /** Signs out on this phone. Chats stay on the phone and in the account. */
    fun signOut() {
        val tok = sessionToken ?: return
        viewModelScope.launch {
            pushDirty(tok)
            withContext(Dispatchers.IO) { cloud.logout(tok) }
            GoogleAuth.signOut(getApplication<Application>())
            clearSession()
            toast = "Signed out. Your chats stay on this phone and in your account."
        }
    }

    /** Deletes the account and every chat saved in it (chats on this phone stay). */
    fun deleteAccount() {
        val tok = sessionToken ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { cloud.deleteAccount(tok) }
            if (ok) {
                GoogleAuth.signOut(getApplication<Application>())
                clearSession()
                toast = "Account and cloud chats deleted. Chats on this phone are untouched."
            } else toast = "Couldn't reach the server. Try again."
        }
    }

    fun setUsageStatsPref(v: Boolean) { usageStats = v; store.putBool("usage_stats", v) }
    fun setHdPref(v: Boolean) { hdImages = v; store.putBool("hd_images", v) }

    fun dismissAnnouncement() {
        announcement?.let { store.putStr("mx_ann_seen", it.id.toString()) }
        announcement = null
    }

    /** Called by MainActivity on start/stop: heartbeat every 2 min while open, sync when coming back. */
    fun onForeground(visible: Boolean) {
        beatJob?.cancel()
        appVisible = visible
        if (!visible) {
            // Chat restoration: reopen this chat if the app comes back soon (even after Android closed it).
            store.putStr("open_thread", currentId.orEmpty())
            store.putStr("open_at", System.currentTimeMillis().toString())
            sessionToken?.let { tok -> if (synchronized(dirty) { dirty.isNotEmpty() }) viewModelScope.launch { pushDirty(tok) } }
            return
        }
        resumePendingInstall()
        if (sessionToken != null && System.currentTimeMillis() - lastSync > 45_000) syncNow(quiet = true)
        beatJob = viewModelScope.launch {
            while (true) {
                heartbeatOnce()
                kotlinx.coroutines.delay(120_000)
                // Always in sync: while the app is open, new chats and memory from your other phones arrive every 2 minutes.
                if (sessionToken != null && !streaming && System.currentTimeMillis() - lastSync > 110_000) syncNow(quiet = true)
            }
        }
    }

    private var lastRemote = 0L

    /** Applies the Owner Console config (cached copy first, so it works offline and before the first sync). */
    private fun applyRemote(o: org.json.JSONObject) {
        val rc = runCatching { RemoteConfig.parse(o) }.getOrNull() ?: return
        Skills.remote = rc.skills
        Templates.remote = rc.templates
        com.absolute.maginx.plugins.Catalog.remote = rc.plugins
        if (o.has("plugins")) remotePluginIds = rc.plugins.map { it.id }.toSet()
        pluginHost?.let { h -> runCatching { h.refreshFrom(rc.plugins); remotePluginIds?.let { h.retireRemote(it) } } }
        // Owner Console → Research: who gets research mode, how many Shorts, Reddit, time limit (absent = defaults).
        if (o.has("research") || o.has("plugins")) Research.config = Research.configFrom(o.optJSONObject("research"))
        // Owner Console → Linux: tiers on/off, command rules, tested plugins, cloud minutes.
        if (o.has("linux") || o.has("plugins")) com.absolute.maginx.linux.LinuxRules.config = com.absolute.maginx.linux.LinuxRules.configFrom(o.optJSONObject("linux"))
        Gateways.cloud = if (rc.cloud) Gateways.cloudGateway(BuildKeys.get("SUPABASE_URL"), BuildKeys.get("SUPABASE_ANON_KEY"), installId, rc.cloudVision) else null
        skillTick++
        previewTick++
        pluginsTick++
    }

    /** Pulls the Owner Console config at most every 10 minutes; "same" means nothing changed. */
    private fun loadBrain() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { if (brainFile.exists()) brain = com.absolute.maginx.ai.Brain.parse(org.json.JSONObject(brainFile.readText())) }
                .onFailure { android.util.Log.w("MaginX", "brain load", it) }
        }
    }

    private fun syncBrain() {
        viewModelScope.launch(Dispatchers.IO) {
            val have = if (brainFile.exists()) brain.ver else 0L
            val o = cloud.brain(installId, have) ?: return@launch
            if (o.optBoolean("same")) return@launch
            runCatching {
                val parsed = com.absolute.maginx.ai.Brain.parse(o)
                val tmp = File(brainFile.parentFile, "brain.json.tmp")
                tmp.writeText(o.toString())
                if (!tmp.renameTo(brainFile)) { brainFile.writeText(o.toString()); tmp.delete() }
                brain = parsed
            }.onFailure { android.util.Log.w("MaginX", "brain sync", it) }
        }
    }

    private fun syncRemote() {
        if (!cloud.configured || System.currentTimeMillis() - lastRemote < 600_000) return
        lastRemote = System.currentTimeMillis()
        syncBrain()
        viewModelScope.launch {
            val have = store.str("mx_remote_ver").toLongOrNull() ?: 0L
            val o = withContext(Dispatchers.IO) { cloud.remote(installId, if (store.str("mx_remote").isBlank()) 0L else have) } ?: return@launch
            if (o.optBoolean("same")) return@launch
            store.putStr("mx_remote", o.toString())
            store.putStr("mx_remote_ver", o.optLong("ver").toString())
            applyRemote(o)
        }
    }

    private fun heartbeatOnce() {
        syncRemote()
        if (!cloud.configured) return
        if (!usageStats) {
            // Stats off: nothing is recorded, but announcements and updates still arrive.
            viewModelScope.launch { onAnnouncement(withContext(Dispatchers.IO) { cloud.announcement() }) }
            return
        }
        val msgs = msgsSinceBeat
        msgsSinceBeat = 0
        val fresh = newSession
        newSession = false
        viewModelScope.launch {
            val ann = withContext(Dispatchers.IO) {
                cloud.heartbeat(
                    installId, sessionToken, BuildConfig.MX_LABEL, "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
                    android.os.Build.VERSION.RELEASE ?: "", Locale.getDefault().toLanguageTag(), fresh, msgs, currentPersonaId
                )
            }
            onAnnouncement(ann)
        }
    }

    private fun onAnnouncement(ann: Cloud.Announcement?) {
        if (ann == null) return
        val u = ann.update
        availableUpdate = if (u != null && u.build > BuildConfig.VERSION_CODE) u else null
        if (ann.id.toString() != store.str("mx_ann_seen")) announcement = ann
    }

    // ------------------------------------------------------------------ in-app update (Owner Console announcement)

    /** A newer MAGIN X build announced by the owner (null = up to date). */
    var availableUpdate by mutableStateOf<Cloud.Update?>(null)
    /** 0..1 while downloading, null otherwise. */
    var updateProgress by mutableStateOf<Float?>(null)
    var updateError by mutableStateOf<String?>(null)
    private var updateJob: kotlinx.coroutines.Job? = null
    private var pendingApk: File? = null

    /** Opens the verified update download directly in the browser (zero REQUEST_INSTALL_PACKAGES trigger). */
    fun installUpdate() {
        val u = availableUpdate ?: return
        updateError = null
        val ctx = getApplication<Application>()
        if (!com.absolute.maginx.data.Updater.openUpdate(ctx, u)) {
            updateError = "Couldn't open the download link in your browser."
        }
    }

    fun cancelUpdate() { updateJob?.cancel(); updateProgress = null }

    private fun resumePendingInstall() {
        pendingApk = null
    }

    /** "Report" on a reply (Play policy for AI apps): sends the reply + the prompt to the owner console. */
    fun reportMessage(msgId: String, reason: String) {
        val t = current ?: return
        val i = t.messages.indexOfFirst { it.id == msgId }
        if (i < 0) return
        val m = t.messages[i]
        val prompt = t.messages.take(i).lastOrNull { it.role == "user" }?.text.orEmpty()
        val body = "Reason: $reason\nPersona: ${t.persona}\nEngine: ${m.via}\n\nUser asked:\n${prompt.take(1500)}\n\nMAGIN X replied:\n${m.text.take(3500)}"
        // The whole conversation up to the reported reply (last 30 messages) + debug info, for the console's Reports tab.
        val thread = org.json.JSONObject().apply {
            put("title", t.title)
            put("messages", org.json.JSONArray().apply {
                t.messages.take(i + 1).takeLast(30).forEach { x ->
                    put(org.json.JSONObject().apply {
                        put("id", x.id); put("role", x.role); put("text", x.text.take(6000)); put("at", x.time)
                        if (x.images.isNotEmpty()) put("images", x.images.size)
                        if (x.via.isNotBlank()) put("via", x.via)
                    })
                }
            })
        }
        val debug = org.json.JSONObject().apply {
            put("reason", reason); put("msg_id", msgId); put("persona", t.persona); put("engine", m.via)
            put("version", BuildConfig.MX_LABEL); put("device", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE}")
            put("pin", gateway); put("plugins", exposedToolCount()); put("skills", activeSkillCount()); put("cloud", Gateways.cloud != null)
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                cloud.report2(installId, sessionToken, "reply", body, BuildConfig.MX_LABEL, thread, debug) ||
                    cloud.report(installId, sessionToken, "reply", body, BuildConfig.MX_LABEL)
            }
            toast = if (ok) "Thanks, reported. The team will review it." else "Couldn't send the report. Check your internet."
        }
    }

    /**
     * A picture a plugin tool returned (base64 or a web address) -> a local file in the image library.
     * Decoded first, so only real images reach the chat; PNG stays PNG (stickers keep their transparency).
     */
    private fun saveToolImage(img: com.absolute.maginx.plugins.ToolImage): String? {
        val bytes = if (img.data.isNotBlank()) {
            runCatching { android.util.Base64.decode(img.data.substringAfter("base64,"), android.util.Base64.DEFAULT) }.getOrNull()
        } else if (img.url.isNotBlank()) {
            val r = runCatching {
                com.absolute.maginx.plugins.Net.request(img.url, headers = mapOf("Accept" to "image/*"), timeoutMs = 45_000, maxBytes = 20_000_000, publicOnly = true)
            }.getOrNull()
            if (r != null && r.ok && (r.type.startsWith("image", true) || r.type.isBlank() || r.type.contains("octet", true))) r.raw else null
        } else null
        if (bytes == null || bytes.size < 64) return null
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val mime = (bounds.outMimeType ?: img.mime).lowercase()
        val ext = when {
            "png" in mime -> "png"
            "webp" in mime -> "webp"
            "gif" in mime -> "gif"
            else -> "jpg"
        }
        val f = File(store.imagesDir, "mx_plugin_${System.currentTimeMillis()}_${(1000..9999).random()}.$ext")
        return runCatching { f.writeBytes(bytes); f.absolutePath }.getOrNull()
    }

    /** Replies whose pictures are still being found: the chat shows placeholders instead of codes meanwhile. */
    val picsBusy = mutableStateListOf<String>()

    /**
     * Swaps the picture codes of a finished reply for real pictures (Owner Console → Skills → Pictures & media):
     * the skill's pictures placed by rule, web photos, drawings in the skill's style, random picks and an automatic
     * web photo after a search. The reply text is only replaced if it hasn't changed meanwhile.
     */
    private fun finishPictures(threadId: String, replyId: String, text: String, turn: Pictures.Turn, userText: String, usedWeb: Boolean) {
        val needs = Pictures.extract(text, turn.max)
        val remove = Pictures.extra(text, turn.max).toMutableList()
        val work = needs.filter { n ->
            when (n) {
                is Pictures.Need.Board -> if (turn.pics.containsKey(n.id)) true else { remove += n.raw; false }
                is Pictures.Need.Web -> if (turn.web) true else { remove += n.raw; false }
                // Always resolve ```image blocks via makeImage (Cloudflare -> NVIDIA -> free FLUX) so raw blocks never fall back to Pollinations.
                is Pictures.Need.Draw -> true
            }
        }
        val placed = work.mapNotNull { n -> (n as? Pictures.Need.Board)?.let { turn.pics[it.id]?.url } }.toSet()
        val randoms = Pictures.randomPicks(turn, text.length, placed)
        val autoWeb = turn.webAuto && usedWeb && work.none { it is Pictures.Need.Web }
        if (work.isEmpty() && remove.isEmpty() && randoms.isEmpty() && !autoWeb) return
        picsBusy += replyId
        viewModelScope.launch {
            try {
                val done = coroutineScope { work.map { n -> async { n.raw to runCatching { resolvePicture(n, turn) }.getOrNull() } }.awaitAll() }.toMap()
                var out = Pictures.apply(text, done, remove)
                val extra = randoms.map { Pictures.mdImage(it.label, it.url) }.toMutableList()
                if (autoWeb) {
                    val q = Pictures.autoQuery(userText)
                    if (q.length >= 3) runCatching { WebImages.best(q) }.getOrNull()?.let { f -> extra.add(0, Pictures.mdImage(f.title.ifBlank { q }, f.url, f.source)) }
                }
                out = Pictures.sprinkle(out, extra)
                if (out != text) updateMsg(threadId, replyId, persist = true) { m -> if (m.text == text) m.copy(text = out) else m }
                if (work.any { it is Pictures.Need.Draw }) refreshLibrary()
            } finally {
                picsBusy.remove(replyId)
            }
        }
    }

    /** One picture code -> its markdown line; null = nothing found (the code is removed). */
    private suspend fun resolvePicture(n: Pictures.Need, turn: Pictures.Turn): String? = when (n) {
        is Pictures.Need.Board -> turn.pics[n.id]?.let { p -> Pictures.mdImage(p.label, p.url) }
        is Pictures.Need.Web -> WebImages.best(n.query)?.let { f -> Pictures.mdImage(n.query, f.url, f.source) }
        is Pictures.Need.Draw -> {
            val f = withTimeoutOrNull(150_000L) {
                makeImage(Pictures.styled(n.prompt, turn.style), ImageGen.aspects[2]).first
            }
            if (f != null) Pictures.mdImage(Pictures.shortAlt(n.prompt), "file://" + f.absolutePath) else null
        }
    }

    /** A story finished: plan + generate one cover illustration in the background and slide it under the text. */
    private suspend fun storyCover(threadId: String, msgId: String, story: String) {
        val plan = runCatching {
            planImage("A single illustration for the key scene of this story, matching its mood, characters and setting:\n\n" + story.take(900))
        }.getOrNull() ?: return
        if (stopRequested) return
        val (f, _) = makeImage(plan.prompt, plan.aspect)
        if (f != null && !stopRequested) updateMsg(threadId, msgId, persist = true) { it.copy(images = it.images + f.absolutePath) }
    }

    private suspend fun makeImage(prompt: String, aspect: ImageGen.Aspect): Pair<File?, String> {
        // 1. Server-side Supabase Edge proxy (`maginx-image`): Cloudflare Workers AI FLUX #1 -> NVIDIA NIM FLUX #2.
        //    Works with or without Google login and keeps CF/NVIDIA keys off the APK.
        if (cloud.configured) {
            val proxied = withContext(Dispatchers.IO) {
                runCatching { cloud.proxyImage(installId, sessionToken, prompt, "${aspect.w}:${aspect.h}") }.getOrNull()
            }
            if (proxied is Cloud.Hd.Ok) {
                val saved = withContext(Dispatchers.IO) { ImageGen.saveBytes(proxied.bytes, store.imagesDir) }
                if (saved != null) {
                    ImageGen.lastEngine = proxied.model
                    return saved to proxied.model
                }
            }
        }
        // 2. Fallback ladder: local owner CF/NVIDIA keys (if set) -> AICreate / HF FLUX -> AI Horde -> Pollinations dead last.
        val f = ImageGen.generate(
            prompt, aspect, keyFor("POLLINATIONS_API_KEY"), store.imagesDir,
            cfAccount = keyFor("CLOUDFLARE_ACCOUNT_ID"), cfToken = keyFor("CLOUDFLARE_API_TOKEN"), nvKey = keyFor("NVIDIA_API_KEY")
        )
        return f to ImageGen.lastEngine
    }

    /** Short request -> detailed prompt + shape + caption, written by the chat AI (20 s cap; falls back to the words). */
    private suspend fun planImage(request: String): ImagePlan.Plan {
        val reply = runCatching {
            withTimeoutOrNull(20_000L) {
                engine.complete(
                    listOf(
                        ChatEngine.Msg("system", ImagePlan.SYSTEM),
                        ChatEngine.Msg("user", Characters.describe(request).let { l -> if (l.isBlank()) request else "$request\n\n(Character reference, use these exact looks: $l)" })
                    ), 0.5, pin, false
                ) { _, _ -> }
            }?.text
        }.getOrNull()
        return ImagePlan.parse(reply, request)
    }

    /**
     * Draws with the best image tool among the installed plugins (e.g. AICreate generate_image / create_sticker).
     * Returns (file, via, the tool use for the "Used plugins" list) or null when no plugin could do it.
     */
    private suspend fun imageViaPlugin(plan: ImagePlan.Plan): Triple<String, String, ToolUse>? {
        if (!pluginsOn) return null
        val h = runCatching { host() }.getOrNull() ?: return null
        val exposed = withContext(Dispatchers.IO) { runCatching { h.exposed() }.getOrDefault(emptyList()) }
        val t = ImagePlan.pickTool(exposed, plan.sticker) ?: return null
        status = "Drawing with ${t.plugin.name}…"
        val started = System.currentTimeMillis()
        val args = ImagePlan.args(t, plan)
        val res = withContext(Dispatchers.IO) {
            withTimeoutOrNull(100_000L) { runCatching { h.call(t.fn, com.absolute.maginx.plugins.PJson.str(args), exposed).second }.getOrNull() }
        }
        val path = if (res != null && !res.isError) withContext(Dispatchers.IO) { res.images.firstNotNullOfOrNull { saveToolImage(it) } } else null
        pluginsTick++
        // No picture from the plugin: the built-in engines take over.
        if (path == null) {
            android.util.Log.d("MAGINX", "image plugin ${t.fn} gave no picture: ${res?.text?.take(200)}")
            return null
        }
        val use = ToolUse(t.plugin.name, t.plugin.icon, t.tool.name, plan.prompt.take(90), "Image created", true, System.currentTimeMillis() - started)
        return Triple(path, "${t.plugin.name} · ${t.tool.name.replace('_', ' ')}", use)
    }

    // ------------------------------------------------------------------ owner console (hidden)

    var ownerToken by mutableStateOf(store.str("mx_owner_tok").takeIf { it.startsWith("ost_") })
    var ownerData by mutableStateOf<org.json.JSONObject?>(null)
    var ownerBusy by mutableStateOf(false)
    var ownerError by mutableStateOf<String?>(null)

    fun ownerUnlock(passphrase: String, onOk: () -> Unit) {
        if (ownerBusy || passphrase.isBlank()) return
        ownerBusy = true
        ownerError = null
        viewModelScope.launch {
            val (tok, err) = withContext(Dispatchers.IO) { cloud.ownerLogin(passphrase.trim()) }
            ownerBusy = false
            if (tok != null) {
                ownerToken = tok
                store.putStr("mx_owner_tok", tok)
                onOk()
                ownerRefresh()
            } else ownerError = err
        }
    }

    fun ownerRefresh() {
        val tok = ownerToken ?: return
        ownerBusy = true
        viewModelScope.launch {
            val o = withContext(Dispatchers.IO) { cloud.ownerOverview(tok) }
            ownerBusy = false
            when {
                o == null -> ownerError = "No connection"
                o.has("error") -> { ownerError = o.optString("error"); ownerLockLocal() }
                else -> { ownerData = o; ownerError = null }
            }
        }
    }

    private fun ownerLockLocal() {
        ownerToken = null
        ownerData = null
        store.putStr("mx_owner_tok", "")
    }

    fun ownerLock() {
        val tok = ownerToken
        ownerLockLocal()
        if (tok != null) viewModelScope.launch(Dispatchers.IO) { cloud.ownerLogout(tok) }
    }

    fun ownerAnnounce(title: String, body: String, hours: Int, isUpdate: Boolean = false) {
        val tok = ownerToken ?: return
        viewModelScope.launch {
            val err = withContext(Dispatchers.IO) { cloud.ownerAnnounce(tok, title.trim(), body.trim(), hours, isUpdate) }
            toast = err ?: "Announcement is live for every MAGIN X user"
            ownerRefresh()
        }
    }

    fun ownerEndAnnouncement(id: Long?) {
        val tok = ownerToken ?: return
        viewModelScope.launch { withContext(Dispatchers.IO) { cloud.ownerEndAnnouncement(tok, id) }; ownerRefresh() }
    }

    fun ownerReportDone(id: Long) {
        val tok = ownerToken ?: return
        viewModelScope.launch { withContext(Dispatchers.IO) { cloud.ownerReportDone(tok, id) }; ownerRefresh() }
    }

    // ------------------------------------------------------------------ background replies & chat restoration

    private var appVisible = true
    private var stopRequested = false
    private var streamingThreadId: String? = null

    init {
        viewModelScope.launch {
            kotlinx.coroutines.delay(800)
            restoreAfterLaunch()
        }
    }

    private val toolIntentRx = Regex(
        "(?i)(https?://|www\\.|\\b(" +
            "mcp|plugin|plugins|skill|skills|install|uninstall|enable|disable|configure|set\\s*up|catalog|connect|" +
            "termux|linux|terminal|bash|shell|execute|run\\s+(a\\s+)?command|pkg\\s+|apt\\s+|npm\\s+|pip\\s+|" +
            "github|git\\s+|repo|repository|pull\\s+request|commit|branch|issue|" +
            "workspace|folder|directory|create\\s+file|write\\s+file|read\\s+file|save\\s+(to|as|in)|" +
            "diagram|mermaid|flowchart|sequence\\s+diagram|" +
            "cve|vulnerability|arxiv|pypi|" +
            "remember\\s+that|save\\s+to\\s+memory|my\\s+memories|forget\\s+that|" +
            "notion|supabase|slack|discord|gmail|google\\s+drive|dropbox|linear|figma|vercel|sqlite|postgres|scrape|fetch\\s+url" +
            ")\\b)"
    )

    /**
     * True when a Chat-mode turn plausibly wants MCP/plugin/Linux/skill tools.
     * Skipping ~30 tool schemas on pure conversation, banter, roasts and explanations cuts first-token latency to <1s.
     * (Agent mode always attaches all tools unconditionally.)
     */
    private suspend fun needsToolPass(raw: String): Boolean {
        val t = raw.trim()
        if (t.length < 4) return false
        if (toolIntentRx.containsMatchIn(t)) return true
        val lower = t.lowercase()
        val customNames = runCatching {
            (pluginHost ?: host()).installed().map { it.name.lowercase() }.filter { it.length >= 4 }
        }.getOrDefault(emptyList())
        return customNames.any { lower.contains(it) }
    }

    /**
     * After a launch: a reply that was cut off (Android closed the app mid-answer) is written again from the start
     * in its chat; older cut-off replies get a Retry; otherwise the chat that was open a moment ago is reopened.
     */
    private fun restoreAfterLaunch() {
        if (streaming) return
        val now = System.currentTimeMillis()
        val cut = threads.filter { t -> t.messages.any { it.pending } }
        val fresh = cut.filter { t -> !t.locked && t.messages.lastOrNull()?.let { it.role == "assistant" && it.pending } == true && now - t.updated < 20 * 60_000L }
            .maxByOrNull { it.updated }
        cut.filter { it.id != fresh?.id }.forEach { t ->
            replace(t.copy(messages = t.messages.map { m ->
                if (!m.pending) m
                else m.copy(
                    pending = false, error = true,
                    text = if (m.text.isBlank()) "This reply was interrupted. Tap **Retry**."
                    else m.text + "\n\n_(Interrupted. Tap Retry for the full answer.)_"
                )
            }))
        }
        if (fresh != null) {
            currentId = fresh.id
            regenerate()
            return
        }
        if (currentId == null) {
            val id = store.str("open_thread", "")
            val at = store.str("open_at", "0").toLongOrNull() ?: 0L
            if (id.isNotBlank() && now - at < 30 * 60_000L && threads.any { it.id == id && !it.archived && !it.locked }) currentId = id
        }
    }

    override fun onCleared() {
        speaker.shutdown()
        pluginHost?.let { h -> Thread { runCatching { h.closeAll() } }.start() }
        super.onCleared()
    }
}
