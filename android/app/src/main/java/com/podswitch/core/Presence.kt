package com.podswitch.core

enum class Trace {
    START, HIT, TIMEOUT, DENIED, ERROR, CANCEL, STALE, INVALID, REQUEST, ACCEPTED, SKIP, DUPLICATE, ASK, DIRECT
}

/** In memory only. Never hand the advertiser's address to the connector. */
class Candidate(val address: String, val name: String?) {
    fun matchesAddress(observedAddress: String?) =
        address.isNotBlank() && address.equals(observedAddress, ignoreCase = true)
}

fun interface Cancel { fun cancel() }

interface Scanner {
    fun permitted(): Boolean
    fun nowNs(): Long
    fun target(id: String): Candidate?
    fun timer(delayMs: Long, fire: () -> Unit): Cancel
    // Callbacks are serialized on the main looper after scan() returns.
    fun scan(target: Candidate, result: (Long, String?, String?) -> Unit, failure: () -> Unit): Cancel
}

/** One pending window on the service's main looper, with elapsed-time checks even after sleep. */
class Presence(private val scanner: Scanner, val log: (Trace) -> Unit) {
    private class Window(val start: Long) {
        var scan: Cancel? = null
        var timer: Cancel? = null
    }
    private var pending: Window? = null
    private fun close(w: Window, reason: Trace) {
        if (pending !== w) return
        pending = null
        w.timer?.cancel()
        w.scan?.cancel()
        log(reason)
    }
    fun cancel() { pending?.let { close(it, Trace.CANCEL) } }
    fun allowed(): Boolean = scanner.permitted().also { if (!it) log(Trace.DENIED) }

    fun check(id: String, ready: (validTime: () -> Boolean) -> Unit) {
        cancel()
        if (!allowed()) return
        val target = scanner.target(id) ?: return log(Trace.ERROR)
        val w = Window(scanner.nowNs())
        pending = w
        fun timely() = scanner.nowNs() - w.start in 0L until WINDOW_MS * 1_000_000L
        fun failed() = close(w, if (scanner.permitted()) Trace.ERROR else Trace.DENIED)
        log(Trace.START)
        try {
            w.timer = scanner.timer(WINDOW_MS) {
                close(w, if (scanner.permitted()) Trace.TIMEOUT else Trace.DENIED)
            }
            w.scan = scanner.scan(target, result@{ stamp, address, _ ->
                if (pending !== w) return@result
                if (!scanner.permitted()) return@result close(w, Trace.DENIED)
                if (!timely()) return@result close(w, Trace.TIMEOUT)
                if (stamp !in w.start..scanner.nowNs()) return@result log(Trace.STALE)
                if (!target.matchesAddress(address)) return@result
                close(w, Trace.HIT)
                ready { timely() && allowed() }
            }, ::failed)
        } catch (_: SecurityException) {
            close(w, Trace.DENIED)
        } catch (_: RuntimeException) {
            failed()
        }
    }
    companion object { const val WINDOW_MS = 1800L }
}
