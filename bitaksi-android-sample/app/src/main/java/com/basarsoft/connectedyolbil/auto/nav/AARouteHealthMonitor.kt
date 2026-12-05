package com.basarsoft.connectedyolbil.auto.nav

/** Main-thread state only. Null means unreadable, not missing geometry. */
internal class AARouteHealthMonitor {
    private var candidate: String? = null
    private var count = 0
    private var readyAt = 0L
    private val reported = mutableSetOf<String>()

    fun reset(now: Long) {
        candidate = null
        count = 0
        readyAt = now + 10_000
        reported.clear()
    }

    fun observe(now: Long, state: String?): Boolean {
        if (now < readyAt || state == null || state == "healthy") {
            candidate = null
            count = 0
            if (state == "healthy") reported.clear()
            return false
        }
        if (candidate == state) count++ else {
            candidate = state
            count = 1
        }
        return count >= 3 && reported.add(state)
    }
}
