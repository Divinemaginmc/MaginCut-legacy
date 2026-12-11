package com.absolute.maginx

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Smooth typing for streamed replies. Engines send text in bursts (nothing for half a second, then 80 characters
 * at once), which looks like the reply froze mid-word. The Typer keeps what arrived ([push]) and reveals it a few
 * characters per frame: slow and even when the engine is slow, catching up quickly when a big burst lands
 * (about a tenth of the backlog per frame), so it is never more than a fraction of a second behind.
 * [show] gets (visible text, thinking) on the main thread.
 */
class Typer(private val scope: CoroutineScope, private val show: (String, String) -> Unit) {
    @Volatile private var target = ""
    @Volatile private var thinking = ""
    private var shown = ""
    private var job: Job? = null

    /** New text from the engine (the whole answer so far, not a delta). */
    fun push(text: String, think: String) {
        target = text
        thinking = think
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                val t = target
                // The answer was replaced (a retry, a refusal hand-off): restart from what both have in common.
                if (!t.startsWith(shown)) shown = t.commonPrefixWith(shown)
                val backlog = t.length - shown.length
                if (backlog > 0) {
                    // A big burst catches up hard (a quarter of the backlog per frame), a trickle types gently.
                    var end = shown.length + minOf(backlog, maxOf(STEP_MIN, backlog / (if (backlog > 160) 4 else CATCH_UP)))
                    // Never split an emoji (surrogate pair) or show half of a "**" bold marker.
                    if (end < t.length && Character.isLowSurrogate(t[end])) end++
                    if (end < t.length && t[end - 1] == '*' && t[end] == '*') end++
                    shown = t.substring(0, end)
                }
                show(shown, thinking)
                if (shown.length >= target.length) break
                delay(FRAME_MS)
            }
        }
    }

    /** Lets the last characters type out (at most [maxMs]) before the final text replaces them. */
    suspend fun drain(maxMs: Long = 900L) {
        withTimeoutOrNull(maxMs) { job?.join() }
        job?.cancel()
    }

    fun stop() { job?.cancel() }

    private companion object {
        const val FRAME_MS = 33L
        const val STEP_MIN = 1
        const val CATCH_UP = 9
    }
}
