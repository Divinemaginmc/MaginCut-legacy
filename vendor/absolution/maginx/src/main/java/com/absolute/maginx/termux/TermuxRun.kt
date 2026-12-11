package com.absolute.maginx.termux

import com.absolute.maginx.linux.Linux
import com.absolute.maginx.plugins.PJson
import com.absolute.maginx.plugins.asObj
import com.absolute.maginx.plugins.bool
import com.absolute.maginx.plugins.int
import com.absolute.maginx.plugins.list
import com.absolute.maginx.plugins.str

/**
 * One streaming job in the user's Linux (the bridge keeps background processes and serves their output through
 * /proc/start + /proc/logs). Blocking, pure JVM — driven from a coroutine that calls [poll] every ~0.6 s.
 */
class TermuxJob(val cmd: String, val color: Boolean = true, val cwd: String? = null) {
    var id: String = ""
        private set
    var running: Boolean = false
        private set
    var exit: Int? = null
        private set
    private var lastLines: List<String> = emptyList()
    private var failedPolls = 0

    /** Starts the command in the background. Throws [Linux.BridgeError] when the Linux is down (the wake-up runs first). */
    fun start() {
        val req = linkedMapOf<String, Any?>("cmd" to cmd, "name" to "console", "color" to color)
        if (!cwd.isNullOrBlank()) req["cwd"] = cwd
        val o = Linux.call("/proc/start", req)
        id = o.str("id").orEmpty()
        running = id.isNotBlank()
    }

    /**
     * Polls once and hands the NEW output lines to [onLines]. False when the process has finished ([exit] is set),
     * true while it's still running. Survives a dropped poll (3 in a row means the Linux is really gone).
     */
    fun poll(onLines: (List<String>) -> Unit): Boolean {
        val o = try {
            Linux.call("/proc/logs", mapOf("id" to id, "lines" to 120), timeoutMs = 15_000)
        } catch (e: Linux.BridgeError) {
            if (++failedPolls >= 3) { running = false; exit = -1; onLines(listOf("✖ lost the connection to the Linux (${e.message})")); return false }
            return true
        }
        failedPolls = 0
        running = o.bool("running") == true
        if (!running) exit = o.int("exit") ?: exit ?: 0
        val t = o.str("logs")
        if (!t.isNullOrBlank()) {
            val lines = t.split('\n')
            var overlap = 0
            val max = minOf(lastLines.size, lines.size)
            for (n in max downTo 0) {
                if (lastLines.takeLast(n) == lines.take(n)) { overlap = n; break }
            }
            if (lines.size > overlap) onLines(lines.drop(overlap))
            lastLines = lines
        }
        return running
    }

    fun stop() {
        runCatching { Linux.call("/proc/stop", mapOf("id" to id), timeoutMs = 15_000) }
        running = false
    }
}

/**
 * Interactive kernel PTY session over `/pty/start`, `/pty/poll`, `/pty/input`, `/pty/stop`,
 * with an unbreakable interactive `/proc/start` line-shell fallback if `/pty/start` is ever unavailable
 * (e.g. a remote v1.0.x bridge or environment without Python `pty`), so typing, Backspace, `Ctrl+C`, `cd`,
 * and colored command streaming ALWAYS work!
 */
class TermuxPty(cols: Int = 80, rows: Int = 26) {
    val screen = TermuxTools.VtScreen(cols, rows)
    var id: String = ""
        private set
    var running: Boolean = false
        private set
    var exit: Int? = null
        private set
    private var seq: Int = 0
    private var failedPolls = 0

    // Unbreakable interactive line-shell fallback state (used only if /pty/start is unavailable)
    private var lineMode: Boolean = false
    private val lineBuf = StringBuilder()
    private val startupBuf = StringBuilder()
    private val pendingCmds = ArrayDeque<String>()
    private var activeJob: TermuxJob? = null
    private var fallbackCwd: String? = null

    private fun renderFallbackPrompt() {
        val label = fallbackCwd?.substringAfterLast('/')?.ifBlank { "~" } ?: "~"
        screen.feed("\u001B[1;32m$label\u001B[0m \u001B[1;36m$\u001B[0m ")
    }

    private fun flushStartupKeys() {
        val queued = synchronized(startupBuf) {
            if (startupBuf.isEmpty()) "" else { val s = startupBuf.toString(); startupBuf.setLength(0); s }
        }
        if (queued.isNotEmpty()) send(queued)
    }

    fun start(cmd: String = "", cwd: String? = null, allowLineFallback: Boolean = false) {
        screen.reset(screen.cols, screen.rows)
        seq = 0
        failedPolls = 0
        exit = null
        lineMode = false
        synchronized(lineBuf) { lineBuf.setLength(0); pendingCmds.clear() }
        activeJob = null
        fallbackCwd = cwd
        val req = linkedMapOf<String, Any?>(
            "cmd" to cmd,
            "cols" to screen.cols,
            "rows" to screen.rows
        )
        if (!cwd.isNullOrBlank()) req["cwd"] = cwd
        try {
            val o = Linux.call("/pty/start", req, timeoutMs = 20_000)
            id = o.str("id").orEmpty()
            running = id.isNotBlank()
            flushStartupKeys()
        } catch (e: Linux.BridgeError) {
            val msg = e.message.orEmpty()
            if (allowLineFallback && (msg.contains("Unknown endpoint", ignoreCase = true) || msg.contains("pty", ignoreCase = true))) {
                // Seamless interactive shell fallback over /proc/start + /run so the terminal NEVER dies!
                lineMode = true
                id = "line-shell"
                running = true
                if (cmd.isNotBlank()) {
                    synchronized(lineBuf) { pendingCmds.addLast(cmd) }
                } else {
                    renderFallbackPrompt()
                }
                flushStartupKeys()
            } else {
                throw e
            }
        }
    }

    fun poll(): Boolean {
        if (id.isBlank()) return false
        if (lineMode) return pollLineFallback()
        val o = try {
            Linux.call("/pty/poll", mapOf("id" to id, "since" to seq), timeoutMs = 12_000)
        } catch (e: Linux.BridgeError) {
            if (++failedPolls >= 3) {
                running = false
                exit = -1
                screen.feed("\r\n\u001B[31m✖ lost connection to Termux bridge (${e.message})\u001B[0m\r\n")
                return false
            }
            return true
        }
        failedPolls = 0
        if (o.bool("reset") == true) screen.reset(screen.cols, screen.rows)
        seq = o.int("seq") ?: seq
        val data = o.str("data").orEmpty()
        if (data.isNotEmpty()) screen.feed(data)
        running = o.bool("running") == true
        if (!running) exit = o.int("exit") ?: exit ?: 0
        return running
    }

    private fun pollLineFallback(): Boolean {
        val job = activeJob
        if (job != null) {
            val still = job.poll { newLines ->
                for (ln in newLines) screen.feed(ln + "\r\n")
            }
            if (!still) {
                val code = job.exit ?: 0
                activeJob = null
                if (code != 0) {
                    screen.feed("\u001B[31m[exit $code]\u001B[0m\r\n\u001B]777;mx_exit;$code\u0007")
                } else {
                    screen.feed("\u001B]777;mx_exit;0\u0007")
                }
                val hasMore = synchronized(lineBuf) { pendingCmds.isNotEmpty() }
                if (!hasMore) renderFallbackPrompt()
            }
            return running
        }
        val next = synchronized(lineBuf) { if (pendingCmds.isEmpty()) null else pendingCmds.removeFirst() }
        if (next != null) {
            val trimmed = next.trim()
            when {
                trimmed.isEmpty() -> renderFallbackPrompt()
                trimmed == "clear" || trimmed == "cls" -> {
                    screen.reset(screen.cols, screen.rows)
                    renderFallbackPrompt()
                }
                trimmed == "exit" || trimmed == "logout" -> {
                    running = false
                    exit = 0
                    return false
                }
                trimmed == "cd" || trimmed.startsWith("cd ") -> {
                    val r = runCatching {
                        Linux.call("/run", mapOf("cmd" to "$trimmed && pwd", "cwd" to fallbackCwd, "timeout" to 10), timeoutMs = 12_000)
                    }.getOrNull()
                    val code = r?.int("exit") ?: 1
                    if (code == 0) {
                        val newDir = r?.str("stdout")?.trim()?.lines()?.lastOrNull()?.trim()
                        if (!newDir.isNullOrBlank()) fallbackCwd = newDir
                    } else {
                        val err = r?.str("stderr")?.trim().orEmpty().ifBlank { "cd failed" }
                        screen.feed("\u001B[31m$err\u001B[0m\r\n")
                    }
                    renderFallbackPrompt()
                }
                else -> {
                    val j = TermuxJob(trimmed, color = true, cwd = fallbackCwd)
                    val started = runCatching { j.start(); true }.getOrElse { err ->
                        screen.feed("\u001B[31m✖ ${err.message}\u001B[0m\r\n")
                        renderFallbackPrompt()
                        false
                    }
                    if (started) activeJob = j
                }
            }
        }
        return running
    }

    fun send(data: String) {
        if (data.isEmpty()) return
        if (id.isBlank()) {
            synchronized(startupBuf) { if (startupBuf.length < 4096) startupBuf.append(data) }
            return
        }
        if (lineMode) {
            sendLineFallback(data)
            return
        }
        runCatching { Linux.call("/pty/input", mapOf("id" to id, "data" to data), timeoutMs = 8_000) }
    }

    private fun sendLineFallback(data: String) {
        for (ch in data) {
            when (ch) {
                '\u0003' -> { // Ctrl+C
                    val j = activeJob
                    if (j != null) {
                        activeJob = null
                        j.stop()
                        screen.feed("^C\r\n")
                        renderFallbackPrompt()
                    } else {
                        synchronized(lineBuf) { lineBuf.setLength(0) }
                        screen.feed("^C\r\n")
                        renderFallbackPrompt()
                    }
                }
                '\u000C' -> { // Ctrl+L
                    val cur = synchronized(lineBuf) { lineBuf.toString() }
                    screen.reset(screen.cols, screen.rows)
                    renderFallbackPrompt()
                    if (cur.isNotEmpty()) screen.feed(cur)
                }
                '\u0015' -> { // Ctrl+U
                    val len = synchronized(lineBuf) { val n = lineBuf.length; lineBuf.setLength(0); n }
                    if (len > 0) screen.feed("\b \b".repeat(len))
                }
                '\u007F', '\b' -> {
                    val removed = synchronized(lineBuf) {
                        if (lineBuf.isNotEmpty()) { lineBuf.deleteCharAt(lineBuf.length - 1); true } else false
                    }
                    if (removed) screen.feed("\b \b")
                }
                '\r', '\n' -> {
                    screen.feed("\r\n")
                    val cmd = synchronized(lineBuf) { val s = lineBuf.toString(); lineBuf.setLength(0); s }
                    synchronized(lineBuf) { pendingCmds.addLast(cmd) }
                }
                else -> if (ch >= ' ' || ch == '\t') {
                    val toEcho = if (ch == '\t') "  " else ch.toString()
                    synchronized(lineBuf) { lineBuf.append(toEcho) }
                    screen.feed(toEcho)
                }
            }
        }
    }

    fun resize(cols: Int, rows: Int) {
        if (cols == screen.cols && rows == screen.rows) return
        screen.resizePreserving(cols, rows)
        if (id.isNotBlank() && !lineMode) {
            runCatching { Linux.call("/pty/input", mapOf("id" to id, "cols" to cols, "rows" to rows), timeoutMs = 8_000) }
        }
    }

    fun stop() {
        val cur = id
        val wasLine = lineMode
        id = ""
        running = false
        lineMode = false
        activeJob?.stop()
        activeJob = null
        if (cur.isNotBlank() && !wasLine) runCatching { Linux.call("/pty/stop", mapOf("id" to cur), timeoutMs = 10_000) }
    }
}

/** Live system resource snapshot for Termux-style CPU/RAM/Swap usage bars + process list (`htop` / `top` / `btop`). */
object TermuxStats {
    data class Core(val id: Int, val pct: Int, val mhz: Int, val maxMhz: Int)
    data class Proc(val pid: Int, val user: String, val cpu: Double, val mem: Double, val rssKb: Long, val time: String, val cmd: String)
    data class Snapshot(
        val uptimeSec: Long,
        val load: List<Double>,
        val cores: List<Core>,
        val memUsed: Long,
        val memTotal: Long,
        val swapUsed: Long,
        val swapTotal: Long,
        val diskUsed: Long,
        val diskTotal: Long,
        val processes: List<Proc>
    )

    private fun numLong(m: Map<String, Any?>, k: String): Long = (m[k] as? Number)?.toLong() ?: m.str(k)?.toLongOrNull() ?: 0L
    private fun numDouble(m: Map<String, Any?>, k: String): Double = (m[k] as? Number)?.toDouble() ?: m.str(k)?.toDoubleOrNull() ?: 0.0

    fun fetch(): Snapshot? {
        val o = runCatching { Linux.call("/stats", null, timeoutMs = 8_000) }.getOrNull()
        if (o != null && o.bool("ok") == true) {
            val cores = o.list("cores").mapNotNull { it.asObj() }.map { c ->
                Core(c.int("id") ?: 0, (c.int("pct") ?: 0).coerceIn(0, 100), c.int("mhz") ?: 0, c.int("maxMhz") ?: 0)
            }
            val load = o.list("load").map { (it as? Number)?.toDouble() ?: 0.0 }
            val procs = o.list("processes").mapNotNull { it.asObj() }.map { p ->
                Proc(
                    pid = p.int("pid") ?: 0,
                    user = p.str("user").orEmpty(),
                    cpu = numDouble(p, "cpu"),
                    mem = numDouble(p, "mem"),
                    rssKb = numLong(p, "rssKb"),
                    time = p.str("time").orEmpty(),
                    cmd = p.str("cmd").orEmpty()
                )
            }
            return Snapshot(
                uptimeSec = numLong(o, "uptime"),
                load = load,
                cores = cores,
                memUsed = numLong(o, "memUsed"),
                memTotal = numLong(o, "memTotal"),
                swapUsed = numLong(o, "swapUsed"),
                swapTotal = numLong(o, "swapTotal"),
                diskUsed = numLong(o, "diskUsed"),
                diskTotal = numLong(o, "diskTotal"),
                processes = procs
            )
        }
        // Fallback when talking to an older bridge process that hasn't restarted onto the /stats route yet.
        val r = runCatching {
            Linux.call(
                "/run",
                mapOf(
                    "cmd" to "cat /proc/meminfo 2>/dev/null; echo ===CPU===; " +
                        "for d in /sys/devices/system/cpu/cpu[0-9]*; do i=\${d##*cpu}; c=\$(cat \$d/cpufreq/scaling_cur_freq 2>/dev/null || echo 0); m=\$(cat \$d/cpufreq/cpuinfo_max_freq 2>/dev/null || echo 0); echo \"\$i \$c \$m\"; done; " +
                        "echo ===PS===; ps -eo pid,user,pcpu,pmem,rss,etime,comm,args 2>/dev/null | head -n 22",
                    "timeout" to 8
                ),
                timeoutMs = 12_000
            )
        }.getOrNull() ?: return null
        val out = r.str("stdout").orEmpty()
        if (out.isBlank()) return null
        val parts = out.split("===CPU===", "===PS===")
        val kv = mutableMapOf<String, Long>()
        parts.getOrNull(0).orEmpty().lineSequence().forEach { line ->
            val m = Regex("^([A-Za-z_()]+):\\s+(\\d+)").find(line)
            if (m != null) kv[m.groupValues[1]] = (m.groupValues[2].toLongOrNull() ?: 0L) * 1024L
        }
        val cores = parts.getOrNull(1).orEmpty().lineSequence().mapNotNull { line ->
            val t = line.trim().split(Regex("\\s+"))
            val id = t.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            val cur = t.getOrNull(1)?.toLongOrNull() ?: 0L
            val max = t.getOrNull(2)?.toLongOrNull() ?: 0L
            val pct = if (max > 0) ((cur * 100L) / max).toInt().coerceIn(0, 100) else 0
            Core(id, pct, (cur / 1000L).toInt(), (max / 1000L).toInt())
        }.sortedBy { it.id }.toList()
        val procs = parts.getOrNull(2).orEmpty().lineSequence().drop(1).mapNotNull { line ->
            val m = Regex("^\\s*(\\d+)\\s+(\\S+)\\s+([\\d.]+)\\s+([\\d.]+)\\s+(\\d+)\\s+(\\S+)\\s+(\\S+)\\s*(.*)$").find(line)
                ?: return@mapNotNull null
            Proc(
                pid = m.groupValues[1].toIntOrNull() ?: 0,
                user = m.groupValues[2],
                cpu = m.groupValues[3].toDoubleOrNull() ?: 0.0,
                mem = m.groupValues[4].toDoubleOrNull() ?: 0.0,
                rssKb = m.groupValues[5].toLongOrNull() ?: 0L,
                time = m.groupValues[6],
                cmd = m.groupValues[8].ifBlank { m.groupValues[7] }.take(80)
            )
        }.toList()
        val memTotal = kv["MemTotal"] ?: 0L
        val memAvail = kv["MemAvailable"] ?: kv["MemFree"] ?: 0L
        val swapTotal = kv["SwapTotal"] ?: 0L
        val swapFree = kv["SwapFree"] ?: 0L
        return Snapshot(0L, emptyList(), cores, (memTotal - memAvail).coerceAtLeast(0L), memTotal, (swapTotal - swapFree).coerceAtLeast(0L), swapTotal, 0L, 0L, procs)
    }

    /** Encodes [s] into a compact JSON string for a ` ```mxmonitor ` chat block (pure JVM, no org.json dependency). */
    fun encode(s: Snapshot, cmd: String = "htop", status: String = ""): String {
        val cores = s.cores.map { mapOf("id" to it.id, "pct" to it.pct, "mhz" to it.mhz, "maxMhz" to it.maxMhz) }
        val procs = s.processes.take(16).map {
            mapOf("pid" to it.pid, "user" to it.user, "cpu" to it.cpu, "mem" to it.mem, "rssKb" to it.rssKb, "time" to it.time, "cmd" to it.cmd)
        }
        return PJson.str(
            linkedMapOf(
                "cmd" to cmd,
                "status" to status,
                "uptime" to s.uptimeSec,
                "load" to s.load,
                "cores" to cores,
                "memUsed" to s.memUsed,
                "memTotal" to s.memTotal,
                "swapUsed" to s.swapUsed,
                "swapTotal" to s.swapTotal,
                "diskUsed" to s.diskUsed,
                "diskTotal" to s.diskTotal,
                "processes" to procs
            )
        )
    }

    fun decode(raw: String): Pair<Snapshot, Pair<String, String>>? {
        val o = PJson.obj(raw.trim()) ?: return null
        val cores = o.list("cores").mapNotNull { it.asObj() }.map { c ->
            Core(c.int("id") ?: 0, (c.int("pct") ?: 0).coerceIn(0, 100), c.int("mhz") ?: 0, c.int("maxMhz") ?: 0)
        }
        val load = o.list("load").map { (it as? Number)?.toDouble() ?: 0.0 }
        val procs = o.list("processes").mapNotNull { it.asObj() }.map { p ->
            Proc(
                pid = p.int("pid") ?: 0,
                user = p.str("user").orEmpty(),
                cpu = numDouble(p, "cpu"),
                mem = numDouble(p, "mem"),
                rssKb = numLong(p, "rssKb"),
                time = p.str("time").orEmpty(),
                cmd = p.str("cmd").orEmpty()
            )
        }
        val snap = Snapshot(
            uptimeSec = numLong(o, "uptime"),
            load = load,
            cores = cores,
            memUsed = numLong(o, "memUsed"),
            memTotal = numLong(o, "memTotal"),
            swapUsed = numLong(o, "swapUsed"),
            swapTotal = numLong(o, "swapTotal"),
            diskUsed = numLong(o, "diskUsed"),
            diskTotal = numLong(o, "diskTotal"),
            processes = procs
        )
        return snap to (o.str("cmd").orEmpty().ifBlank { "htop" } to o.str("status").orEmpty())
    }
}
