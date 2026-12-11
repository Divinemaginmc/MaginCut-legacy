package com.absolute.maginx.linux

import android.app.Application
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.absolute.maginx.data.Store
import com.absolute.maginx.data.Updater
import com.absolute.maginx.plugins.Catalog
import com.absolute.maginx.plugins.Net
import com.absolute.maginx.plugins.PJson
import com.absolute.maginx.plugins.PluginDef
import com.absolute.maginx.plugins.PluginHost
import com.absolute.maginx.plugins.asObj
import com.absolute.maginx.plugins.list
import com.absolute.maginx.plugins.str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Settings → Linux: sets up and keeps alive the AI's Linux (Termux / the user's Codespace / the owner's cloud),
 * and wakes it when a tool needs it ([Linux.wake]). UI state lives here so MxViewModel stays small.
 */
class LinuxController(
    private val app: Application,
    private val store: Store,
    private val scope: CoroutineScope,
    private val installId: () -> String,
    private val host: suspend () -> PluginHost,
    private val githubToken: () -> String,
    private val githubLogin: () -> String,
    private val toast: (String) -> Unit
) {
    var tier by mutableStateOf(store.str("linux_tier"))
        private set
    var connected by mutableStateOf(false)
    /** "node v22.12.0 · aarch64 · bridge 1.0.0". */
    var info by mutableStateOf("")
    /** What's running right now ("" = idle). */
    var busy by mutableStateOf("")
    var message by mutableStateOf("")
    var log by mutableStateOf("")
    var testOutput by mutableStateOf("")

    var txInstalled by mutableStateOf(false)
    var txVersion by mutableStateOf("")
    var txSource by mutableStateOf("")
    var txPermission by mutableStateOf(false)
    /** false = this Termux (the Google Play build) can't take commands from apps: paste mode or switch to GitHub Termux. */
    var txCanRun by mutableStateOf(true)
    var txAllowed by mutableStateOf(store.bool("linux_tx_allowed", false))
    var txSetup by mutableStateOf(store.str("linux_tx_bridge").isNotBlank())
    var download by mutableFloatStateOf(-1f)

    var csName by mutableStateOf(store.str("linux_cs_name"))
    var csState by mutableStateOf("")
    var csWeb by mutableStateOf(store.str("linux_cs_web"))
    /** false = the GitHub sign-in lacks the "codespace" permission; null = unknown. */
    var csScopeOk by mutableStateOf<Boolean?>(null)

    var cloudLeft by mutableIntStateOf(-1)
    var servers by mutableStateOf<List<PluginDef>>(emptyList())

    private var job: Job? = null
    private var attached = false

    /** The bridge key, made once on this phone. */
    val secret: String = store.str("linux_secret").ifBlank {
        val b = ByteArray(24).also { SecureRandom().nextBytes(it) }
        b.joinToString("") { "%02x".format(it) }.also { store.putStr("linux_secret", it) }
    }

    private fun termuxLink() = LinuxLink(Linux.TERMUX, "http://127.0.0.1:${Linux.TERMUX_PORT}", secret, "Termux on this phone")

    private fun ui(block: () -> Unit) { scope.launch(Dispatchers.Main.immediate) { block() } }

    // ------------------------------------------------------------------ start-up

    /** Hooks the Linux into the plugin host (called once the host exists). Restores the last link. */
    fun attach(h: PluginHost) {
        if (attached) return
        attached = true
        Linux.tier = tier
        Linux.wake = { wakeBlocking() }
        Linux.onLinkChanged = { h.dropLinux() }
        Linux.connect(savedLink())
        servers = h.linuxServers()
    }

    private fun savedLink(): LinuxLink? = when (tier) {
        Linux.TERMUX -> termuxLink()
        Linux.CODESPACE -> store.str("linux_cs_url").takeIf { it.startsWith("https://") }?.let { LinuxLink(Linux.CODESPACE, it, secret, "Your Codespace") }
        Linux.CLOUD -> store.str("linux_cloud_url").takeIf { it.startsWith("https://") }?.let { LinuxLink(Linux.CLOUD, it, store.str("linux_cloud_key"), "MAGIN X cloud") }
        else -> null
    }

    fun choose(t: String) {
        if (t == tier) return
        tier = t
        store.putStr("linux_tier", t)
        Linux.tier = t
        Linux.connect(savedLink())
        connected = false
        info = ""
        message = ""
        refresh()
    }

    /** Google Play Termux is installed: MAGIN X can't send it commands, so the user pastes the setup line instead. */
    val pasteMode: Boolean get() = txInstalled && !txCanRun

    private fun readPackages() {
        txInstalled = Termux.installed(app)
        txVersion = Termux.version(app).orEmpty()
        txSource = if (txInstalled) Termux.source(app) else ""
        txCanRun = !txInstalled || Termux.canRunCommands(app)
        txPermission = txInstalled && txCanRun && Termux.hasPermission(app)
    }

    /**
     * Called every few seconds while Settings → Linux is open: notices Termux being uninstalled / installed, and in
     * paste mode connects as soon as the bridge the user started in Termux answers (no button needed).
     */
    fun poll() {
        readPackages()
        if (tier != Linux.TERMUX || !pasteMode || connected || busy.isNotEmpty() || job?.isActive == true) return
        scope.launch {
            val l = termuxLink()
            val h = withContext(Dispatchers.IO) { Linux.health(l, 1_500) } ?: return@launch
            if (connected) return@launch
            connectedTo(l, h)
            message = "Linux is ready ✓ The AI can now run commands on this phone."
        }
    }

    /** Re-reads everything the page shows (cheap; also pings the bridge). */
    fun refresh() {
        readPackages()
        scope.launch {
            runCatching { servers = host().linuxServers() }
            val l = Linux.link
            val (h, why) = if (l != null) withContext(Dispatchers.IO) { Linux.check(l, 4_000) } else null to ""
            connected = h != null
            info = h?.let { "node ${it.str("node")} · ${it.str("arch")} · bridge ${it.str("bridge")}" }.orEmpty()
            if (h == null && l != null && busy.isEmpty() && message.isEmpty()) message = when {
                tier != Linux.TERMUX || !pasteMode -> why
                store.str("linux_tx_pasted").isBlank() -> ""
                else -> "Not running: Android stopped it. Open Termux once (it starts the Linux by itself), then come back."
            }
            if (h != null && l != null && tier == Linux.TERMUX && h.str("bridge") != Linux.BRIDGE_VERSION) {
                val upgraded = hotUpgradeTermuxBridge(l)
                if (!upgraded) {
                    message = if (pasteMode) "A newer bridge is in this app version. Paste the setup line in Termux again."
                    else "A newer bridge is in this app version. Tap Set up again."
                }
            } else if (h != null && l != null && tier == Linux.TERMUX && pasteMode) {
                connectedTo(l, h)
            }
            if (tier == Linux.CLOUD && LinuxRules.config.cloud) runCatching { cloudLeft = withContext(Dispatchers.IO) { CloudLinux.quota(installId()).first } }
        }
    }

    private fun work(label: String, block: suspend () -> Unit) {
        if (job?.isActive == true) return
        busy = label
        message = ""
        job = scope.launch {
            try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                message = e.message ?: e.javaClass.simpleName
            } finally { busy = ""; download = -1f }
        }
    }

    fun cancel() { job?.cancel(); busy = "" }

    private suspend fun connectedTo(l: LinuxLink, h: Map<String, Any?>) {
        Linux.connect(l)
        connected = true
        if (l.tier == Linux.TERMUX && pasteMode) store.putStr("linux_tx_pasted", h.str("bridge").orEmpty().ifBlank { "1" })
        info = "node ${h.str("node")} · ${h.str("arch")} · bridge ${h.str("bridge")}"
        runCatching {
            val hh = host()
            if (hh.get(Catalog.linux.id) == null) hh.install(Catalog.linux)
            servers = hh.linuxServers()
        }
    }

    /** Re-checks the current link off the main thread and updates the page. */
    private suspend fun reconnectNow() {
        val l = Linux.link ?: return
        val h = withContext(Dispatchers.IO) { Linux.health(l) } ?: return
        connectedTo(l, h)
    }

    private val upgradeMutex = Mutex()

    /**
     * Silently upgrades `~/.maginx/mx-bridge.js` + `watchdog.sh` in ~500ms:
     * 1) Writes `~/.maginx/mx-bridge.new.js` (`.js` extension required by Node 22 `node --check`!) + `watchdog.sh`
     *    directly via Node's `POST /write` (`fs.writeFileSync`).
     * 2) Atomically syntax-checks, swaps, and restarts by killing `$PPID` (the exact running `node` PID — works on
     *    Android 14/15/16 even under `/proc` `hidepid=2` where `pkill`/`pgrep` are blocked) and exec'ing `watchdog.sh`.
     */
    suspend fun hotUpgradeTermuxBridge(link: LinuxLink? = null): Boolean = upgradeMutex.withLock {
        val l = link ?: Linux.link ?: termuxLink()
        val already = withContext(Dispatchers.IO) { Linux.health(l, 1_200) }
        if (already != null && already.str("bridge") == Linux.BRIDGE_VERSION) {
            connectedTo(l, already)
            return@withLock true
        }
        try {
            val bridgeJs = asset("mx-bridge.js")
            val watchdogSh = asset("watchdog.sh")
            val swapped = withContext(Dispatchers.IO) {
                Linux.call(
                    "/write",
                    mapOf("path" to "~/.maginx/mx-bridge.new.js", "content" to bridgeJs),
                    timeoutMs = 15_000,
                    l = l
                )
                runCatching {
                    Linux.call(
                        "/write",
                        mapOf("path" to "~/.maginx/watchdog.sh", "content" to watchdogSh),
                        timeoutMs = 10_000,
                        l = l
                    )
                }
                val swapCmd =
                    "node --check \"\$HOME/.maginx/mx-bridge.new.js\" && " +
                        "mv -f \"\$HOME/.maginx/mx-bridge.new.js\" \"\$HOME/.maginx/mx-bridge.js\" && " +
                        "chmod 600 \"\$HOME/.maginx/mx-bridge.js\" \"\$HOME/.maginx/watchdog.sh\" 2>/dev/null && " +
                        "BPID=\$PPID && " +
                        "(nohup \"\$SHELL\" -c \"sleep 0.1; kill -TERM \$BPID 2>/dev/null; sleep 0.25; kill -KILL \$BPID 2>/dev/null; exec \\\"\\\$SHELL\\\" \\\"\\\$HOME/.maginx/watchdog.sh\\\"\" </dev/null >/dev/null 2>&1 &) && " +
                        "echo MX_SWAPPED"
                val r = Linux.call("/run", mapOf("cmd" to swapCmd, "timeout" to 15), timeoutMs = 20_000, l = l)
                r.str("stdout").orEmpty().contains("MX_SWAPPED")
            }
            if (!swapped) return@withLock false
            repeat(24) {
                delay(200)
                val fresh = withContext(Dispatchers.IO) { Linux.health(l, 1_200) }
                if (fresh != null && fresh.str("bridge") == Linux.BRIDGE_VERSION) {
                    store.putStr("linux_tx_bridge", Linux.BRIDGE_VERSION)
                    connectedTo(l, fresh)
                    return@withLock true
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    // ------------------------------------------------------------------ Termux

    private fun asset(path: String): String = app.assets.open("linux/$path").use { it.readBytes().toString(Charsets.UTF_8) }

    /** termux-setup.sh arguments: $1 bridge, $2 settings, $3 watchdog (restarts the bridge if Android stops it). */
    private fun setupArgs(): List<String> =
        listOf(B64.encode(asset("mx-bridge.js").toByteArray()), bridgeConf(), B64.encode(asset("watchdog.sh").toByteArray()))

    private fun bridgeConf(): String = PJson.str(mapOf("port" to Linux.TERMUX_PORT, "host" to "127.0.0.1", "secret" to secret, "root" to Termux.HOME + "/maginx"))

    /** Finds the exact Termux APK for this phone's ABI on GitHub Releases and opens it in the browser. */
    fun installTermux() = work("Finding the latest Termux…") {
        val url = withContext(Dispatchers.IO) {
            val r = Net.request("https://api.github.com/repos/termux/termux-app/releases/latest", headers = mapOf("Accept" to "application/vnd.github+json"), timeoutMs = 20_000)
            if (!r.ok) throw IllegalStateException("Couldn't reach GitHub (HTTP ${r.code}). Try F-Droid instead.")
            val assets = PJson.obj(r.body).list("assets").mapNotNull { it.asObj() }.filter { it.str("name").orEmpty().endsWith(".apk") }
            val abis = Build.SUPPORTED_ABIS.toList()
            val pick = abis.firstNotNullOfOrNull { abi -> assets.firstOrNull { it.str("name").orEmpty().contains(abi) } }
                ?: assets.firstOrNull { it.str("name").orEmpty().contains("universal") }
                ?: throw IllegalStateException("No Termux download for this phone. Try F-Droid instead.")
            pick.str("browser_download_url") ?: throw IllegalStateException("No download link.")
        }
        if (!Updater.openUrl(app, url)) message = "Couldn't open browser. Install Termux from F-Droid instead."
        else message = "Downloading Termux in your browser — install it, then come back here."
    }

    /** Installs Node.js and the bridge inside Termux, then starts it. */
    fun setupTermux() = work("Setting up Linux in Termux (first time 1–3 minutes)…") {
        val r = Termux.run(app, asset("termux-setup.sh"), setupArgs(), "MAGIN X setup", 6 * 60_000L)
        if (r == null) {
            message = "Termux didn't answer. Open Termux once (it may need to finish its own first start), then tap Set up again."
            return@work
        }
        log = (r.stdout + "\n" + r.stderr).trim().lines().takeLast(25).joinToString("\n")
        if (r.needsAllow) {
            txAllowed = false; store.putBool("linux_tx_allowed", false)
            message = "Termux doesn't accept commands from apps yet. Do step 3, then tap Set up again."
            return@work
        }
        txAllowed = true; store.putBool("linux_tx_allowed", true)
        if (!r.ok || !r.stdout.contains("MX_OK")) {
            val why = Regex("MX_FAIL (\\S+)").find(r.stdout)?.groupValues?.get(1)
            message = when (why) {
                "node-install" -> "Installing Node.js failed. Open Termux and run: pkg update && pkg install nodejs-lts. Then tap Set up again."
                "no-storage" -> "Termux couldn't create its folders. Free some space and try again."
                null -> "Setup failed: ${r.summary()}"
                else -> "Setup failed ($why)."
            }
            return@work
        }
        store.putStr("linux_tx_bridge", Linux.BRIDGE_VERSION)
        txSetup = true
        busy = "Starting the bridge…"
        startTermuxNow()
    }

    fun startTermux() = work("Starting the bridge…") { startTermuxNow() }

    private suspend fun startTermuxNow() {
        Termux.send(app, asset("termux-start.sh"), emptyList(), "MAGIN X Linux bridge")?.let { message = it; return }
        val l = termuxLink()
        repeat(24) {
            delay(500)
            val h = withContext(Dispatchers.IO) { Linux.health(l, 1_500) }
            if (h != null) {
                connectedTo(l, h)
                message = "Linux is ready ✓ The AI can now run commands on this phone."
                return
            }
        }
        message = "The bridge didn't start. Open Termux and check its notification, then tap Start again."
    }

    // ------------------------------------------------------------------ Codespace

    private fun codespaceFiles(): Map<String, String> = linkedMapOf(
        ".devcontainer/devcontainer.json" to asset("codespace/devcontainer.json"),
        ".maginx/start.sh" to asset("codespace/start.sh"),
        ".maginx/mx-bridge.js" to asset("mx-bridge.js"),
        ".maginx/config.json" to PJson.str(mapOf("secret" to secret, "pair" to installId().take(8)), pretty = true),
        ".gitignore" to asset("codespace/gitignore"),
        "README.md" to asset("codespace/README.md")
    )

    /** Creates (first time) or resumes the user's codespace and connects to its bridge. */
    fun startCodespace() = work("Checking your GitHub sign-in…") {
        val token = githubToken()
        if (token.isBlank()) { message = "Sign in with GitHub first (with Codespaces allowed)."; csScopeOk = false; return@work }
        val cs = Codespaces(token)
        withContext(Dispatchers.IO) {
            val scopes = runCatching { cs.scopes() }.getOrNull()
            if (scopes != null && "codespace" !in scopes) { csScopeOk = false; throw IllegalStateException("Your GitHub sign-in doesn't allow Codespaces yet. Tap \"Allow Codespaces\".") }
            csScopeOk = true
            val login = githubLogin().ifBlank { cs.login() }
            busy = "Preparing your private repo $login/${Codespaces.REPO}…"
            val repoId = cs.ensureRepo(login, codespaceFiles())
            var s = cs.find(login)
            if (s == null) {
                busy = "Creating your Codespace (first time 2–4 minutes)…"
                s = cs.create(repoId)
            } else if (s.stopped) {
                busy = "Starting your Codespace (about a minute)…"
                cs.start(s.name)
            }
            val name = s.name
            val web = s.webUrl
            store.putStr("linux_cs_name", name); store.putStr("linux_cs_web", web)
            ui { csName = name; csWeb = web }
            val until = System.currentTimeMillis() + 6 * 60_000L
            while (true) {
                val cur = cs.get(name)
                ui { csState = cur.state }
                if (cur.available) break
                if (cur.stopped) runCatching { cs.start(name) }
                if (System.currentTimeMillis() > until) throw IllegalStateException("The Codespace is still \"${cur.state}\" after 6 minutes. Open it on GitHub to see why.")
                Thread.sleep(5_000)
            }
            busy = "Waiting for the Linux inside it to report in…"
            if (!waitForAddress(cs, login, 4 * 60_000L)) throw IllegalStateException("The Codespace is on but its Linux bridge didn't report in. Open it on GitHub (terminal → ~/.maginx/bridge.log), or tap Start again.")
        }
        reconnectNow()
        message = "Your Codespace is ready ✓ It uses your free GitHub hours only while it's on; GitHub stops it after 30 idle minutes."
    }

    /** Polls the address the bridge reports until it answers. Blocking. */
    private fun waitForAddress(cs: Codespaces, login: String, maxMs: Long): Boolean {
        val until = System.currentTimeMillis() + maxMs
        while (System.currentTimeMillis() < until) {
            val a = runCatching { cs.address(login) }.getOrNull()
            if (a != null) {
                val l = LinuxLink(Linux.CODESPACE, a.first, secret, "Your Codespace")
                if (Linux.health(l, 6_000) != null) {
                    store.putStr("linux_cs_url", a.first)
                    Linux.connect(l)
                    return true
                }
            }
            Thread.sleep(5_000)
        }
        return false
    }

    fun stopCodespace() = work("Stopping your Codespace…") {
        val name = csName.ifBlank { return@work }
        withContext(Dispatchers.IO) { Codespaces(githubToken()).stop(name) }
        csState = "ShuttingDown"; connected = false
        Linux.connect(null)
        message = "Stopped. It starts again by itself when the AI needs it."
    }

    // ------------------------------------------------------------------ cloud

    fun startCloud() = work("Starting a cloud Linux…") {
        val s = withContext(Dispatchers.IO) { CloudLinux.start(installId()) }
        store.putStr("linux_cloud_url", s.url); store.putStr("linux_cloud_key", s.secret)
        cloudLeft = s.minutesLeft
        val l = LinuxLink(Linux.CLOUD, s.url, s.secret, "MAGIN X cloud")
        val h = withContext(Dispatchers.IO) { Linux.health(l, 8_000) } ?: throw IllegalStateException("The cloud Linux started but doesn't answer yet. Try again.")
        connectedTo(l, h)
        message = "Cloud Linux is on ✓ ${s.minutesLeft} minutes left this month."
    }

    fun stopCloud() = work("Stopping the cloud Linux…") {
        withContext(Dispatchers.IO) { CloudLinux.stop(installId()) }
        Linux.connect(null); connected = false
        message = "Stopped. Unused minutes go back to your monthly allowance."
    }

    // ------------------------------------------------------------------ waking (called from tool calls, off the main thread)

    private fun wakeBlocking(): String? = when (tier) {
        Linux.TERMUX -> wakeTermux()
        Linux.CODESPACE -> wakeCodespace()
        Linux.CLOUD -> wakeCloud()
        else -> Linux.notSetUp()
    }

    private fun wakeTermux(): String? {
        if (!LinuxRules.config.termux) return "The owner turned off Termux for now."
        if (Termux.installed(app) && !Termux.canRunCommands(app)) return wakePasted()
        if (!Termux.installed(app) || !Termux.hasPermission(app)) return "Termux isn't ready on this phone. Ask the user to finish the checklist in Settings → Linux."
        val l = termuxLink()
        val (_, why) = Linux.check(l, 2_000)
        val stale = store.str("linux_tx_bridge") != Linux.BRIDGE_VERSION || why.contains("different key")
        if (stale) {
            val r = runBlocking { Termux.run(app, asset("termux-setup.sh"), setupArgs(), "MAGIN X setup", 70_000L) }
            if (r == null || !r.stdout.contains("MX_OK")) return "Linux needs to be set up again: ask the user to open Settings → Linux and tap Set up."
            store.putStr("linux_tx_bridge", Linux.BRIDGE_VERSION)
        }
        Termux.send(app, asset("termux-start.sh"), emptyList(), "MAGIN X Linux bridge")?.let { return it }
        repeat(30) {
            Thread.sleep(500)
            Linux.health(l, 1_500)?.let { h -> Linux.connect(l); ui { connected = true; info = "node ${h.str("node")} · ${h.str("arch")} · bridge ${h.str("bridge")}" }; return null }
        }
        return "Termux didn't start the Linux bridge. Ask the user to open Termux once (Android may have stopped it), then try again."
    }

    /**
     * Google Play Termux (paste mode): MAGIN X can't send Termux commands, but the watchdog restarts a stopped bridge
     * within seconds, and a new Termux session starts the watchdog. So: wait for the watchdog, then open Termux (a
     * fresh session if Android killed it), wait for the bridge, and ask the bridge to bring MAGIN X back to the front.
     */
    private fun wakePasted(): String? {
        if (store.str("linux_tx_pasted").isBlank())
            return "Linux isn't set up on this phone yet. Ask the user to open Settings → Linux and paste the setup line into Termux (one time)."
        val l = termuxLink()
        fun up(): Map<String, Any?>? = Linux.health(l, 1_500)
        fun ready(h: Map<String, Any?>): String? {
            Linux.connect(l)
            ui { connected = true; info = "node ${h.str("node")} · ${h.str("arch")} · bridge ${h.str("bridge")}" }
            return null
        }
        repeat(8) { up()?.let { return ready(it) }; Thread.sleep(600) }   // the watchdog restarts it in ~2 s
        if (!Termux.openTermux(app)) return "Couldn't open Termux. Ask the user to open Termux once, come back, and ask again."
        shortToast("Restarting the Linux in Termux… MAGIN X comes back by itself")
        repeat(40) {
            Thread.sleep(600)
            up()?.let { h ->
                // Termux is in front now, so a command from it may open MAGIN X again (Android allows the visible app).
                runCatching { Linux.call("/run", mapOf("cmd" to BACK_TO_MAGINX, "timeout" to 8), timeoutMs = 12_000, l = l) }
                return ready(h)
            }
        }
        return "The Linux in Termux didn't start. Termux is open now: if it says \"Process completed\", the user should press Enter there " +
            "(that starts it again), come back to MAGIN X and ask again. To stop Android killing it: Settings → Linux → Keep it alive."
    }

    private fun shortToast(text: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { android.widget.Toast.makeText(app, text, android.widget.Toast.LENGTH_LONG).show() }
        }
    }

    private fun wakeCodespace(): String? {
        if (!LinuxRules.config.codespaces) return "The owner turned off Codespaces for now."
        val token = githubToken()
        if (token.isBlank()) return "The user is signed out of GitHub. Ask them to sign in again in Settings → GitHub."
        val name = csName.ifBlank { return "Ask the user to tap \"Start my Codespace\" in Settings → Linux once." }
        return try {
            val cs = Codespaces(token)
            val login = githubLogin().ifBlank { cs.login() }
            val s = cs.get(name)
            if (s.stopped) cs.start(name)
            val until = System.currentTimeMillis() + 70_000L
            var cur = s
            while (!cur.available && System.currentTimeMillis() < until) { Thread.sleep(4_000); cur = cs.get(name) }
            ui { csState = cur.state }
            if (!cur.available) return "The user's Codespace is starting (${cur.state}). Tell them it takes about a minute and to ask again."
            if (waitForAddress(cs, login, (until - System.currentTimeMillis()).coerceAtLeast(15_000L))) { ui { connected = true }; null }
            else "The Codespace is on but its Linux didn't answer yet. Ask again in a minute."
        } catch (e: Exception) {
            e.message ?: "Couldn't reach GitHub."
        }
    }

    private fun wakeCloud(): String? {
        if (!LinuxRules.config.cloud) return "The owner turned off the MAGIN X cloud Linux for now."
        return try {
            val s = CloudLinux.start(installId())
            store.putStr("linux_cloud_url", s.url); store.putStr("linux_cloud_key", s.secret)
            val l = LinuxLink(Linux.CLOUD, s.url, s.secret, "MAGIN X cloud")
            if (Linux.health(l, 8_000) == null) return "The cloud Linux started but doesn't answer yet. Ask again."
            Linux.connect(l)
            ui { connected = true; cloudLeft = s.minutesLeft }
            null
        } catch (e: Exception) {
            e.message ?: "The MAGIN X cloud didn't answer."
        }
    }

    // ------------------------------------------------------------------ plugins in the Linux, test

    fun addServer(name: String, command: String) = work("Starting $name in the Linux (first time can take a minute)…") {
        val n = Linux.mcpName(name)
        val cmd = Linux.commandFor(command)
        val d = LinuxRules.forTool("add_mcp_server", mapOf("command" to cmd))
        if (d.blocked) throw IllegalStateException(d.reason)
        val text = withContext(Dispatchers.IO) {
            Linux.call("/mcp/start", mapOf("name" to n, "command" to cmd))
            host().addLinuxMcp(n, cmd)
        }
        servers = host().linuxServers()
        message = text.substringBefore(" They're available")
        toast(if (text.startsWith("Connected")) "✓ $name connected" else "$name installed, not connected yet")
    }

    fun removeServer(p: PluginDef) {
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { Linux.call("/mcp/stop", mapOf("name" to p.url.orEmpty().removePrefix(Linux.MCP_SCHEME))) }
                host().uninstall(p.id)
            }
            servers = host().linuxServers()
        }
    }

    companion object {
        /** Run inside Termux while it's on screen: brings MAGIN X back to the front (termux-am first, then Android's am). */
        const val BACK_TO_MAGINX = "(am start --user 0 -n com.absolute.maginx/.MainActivity || /system/bin/am start --user 0 -n com.absolute.maginx/.MainActivity) >/dev/null 2>&1; true"
    }

    fun test() = work("Running a test command…") {
        val o = withContext(Dispatchers.IO) { Linux.call("/run", mapOf("cmd" to "echo \"node $(node -v) · npm $(npm -v 2>/dev/null) · $(uname -m)\"; pwd", "timeout" to 30), timeoutMs = 40_000) }
        testOutput = LinuxText.run("node -v && npm -v && uname -m", o, 1500)
        reconnectNow()
    }
}
