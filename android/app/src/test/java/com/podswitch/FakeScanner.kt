package com.podswitch

import com.podswitch.core.*

class FakeScanner: Scanner {
    var ok = true
    var now = 10_000_000_000L
    var scans = 0
    var stops = 0
    var clears = 0
    var delay = 0L
    var throwing = false
    lateinit var emit: (Long,String?,String?) -> Unit
    lateinit var fail: () -> Unit
    lateinit var timeout: () -> Unit
    override fun permitted() = ok
    override fun nowNs() = now
    override fun target(id: String) = Candidate("paired", "Exact")
    override fun timer(delayMs: Long, fire: () -> Unit): Cancel {
        timeout = fire; delay = delayMs
        return Cancel { clears++ }
    }
    override fun scan(target: Candidate, result: (Long, String?, String?) -> Unit, failure: () -> Unit): Cancel {
        if (throwing) throw SecurityException()
        scans++
        emit = result
        fail = failure
        return Cancel { stops++ }
    }
    fun hit() = emit(now, "paired", null)
}
