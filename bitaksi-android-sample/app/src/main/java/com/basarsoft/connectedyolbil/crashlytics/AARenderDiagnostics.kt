package com.basarsoft.connectedyolbil.crashlytics

import android.os.SystemClock
import com.basarsoft.connectedyolbil.BuildConfig
import com.google.firebase.crashlytics.FirebaseCrashlytics
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Best-effort, bounded diagnostics; never runs Firebase work on the map render thread. */
internal object AARenderDiagnostics {
    private val topologyCounter = AtomicLong()
    private val frameCounter = AtomicLong()
    val renderTopologyRevision: Long get() = topologyCounter.get()
    val frameCount: Long get() = frameCounter.get()

    fun markFrameDrawn() {
        if (BuildConfig.CRASHLYTICS_ENABLED) frameCounter.incrementAndGet()
    }
    private val worker by lazy {
        ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, ArrayBlockingQueue(32),
            { task -> Thread(task, "AA-render-diagnostics").apply { isDaemon = true } },
            ThreadPoolExecutor.DiscardPolicy()).apply { allowCoreThreadTimeOut(true) }
    }
    // Accessed only by worker. Normal events stay in memory, never sent on their own.
    private val history = ArrayDeque<String>()
    private val anomalyBudget = AARenderReportBudget(3, 60_000, 3_600_000)
    private val errorBudget = AARenderReportBudget(3, 60_000, 3_600_000)

    fun record(event: String, state: String = "", report: Boolean = false, error: Throwable? = null) {
        if (!BuildConfig.CRASHLYTICS_ENABLED) return
        runCatching {
            when (event) {
                "surface_available", "surface_destroyed", "surface_changed",
                "phone_foreground", "offline_transition", "offline_resume", "route_layers_attach_begin" ->
                    topologyCounter.incrementAndGet()
            }
            val at = SystemClock.elapsedRealtime()
            val line = "AA_RENDER t=$at event=$event ${state.take(700)}"
            val sanitized = error?.let { sanitizeCrashlyticsThrowable("AA_RENDER_ERROR", it) }
            worker.execute {
                runCatching {
                    if (history.size == 24) history.removeFirst()
                    history.addLast(line)
                    val budget = if (sanitized != null) errorBudget else anomalyBudget
                    if ((report || sanitized != null) && budget.take(at)) {
                        val firebase = FirebaseCrashlytics.getInstance()
                        history.forEach(firebase::log)
                        firebase.setCustomKey("aa_render_diagnostic", line)
                        firebase.recordException(sanitized ?: AARouteRenderAnomaly())
                    }
                }
            }
        }
    }

    private class AARouteRenderAnomaly : RuntimeException(
        "Persistent AA route data/layer abnormality; inspect aa_render_diagnostic"
    )
}

/**
 * At most [limit] reports per [windowMs], spaced at least [minSpacingMs] apart. Without a window
 * the limit is for the whole process. Each instance is confined to its caller's thread; samples
 * and errors use separate budgets.
 */
internal class AARenderReportBudget(
    private val limit: Int,
    private val minSpacingMs: Long,
    private val windowMs: Long = NO_WINDOW,
) {
    private var count = 0
    private var windowStartedAt = 0L
    private var lastAt: Long? = null

    fun take(now: Long): Boolean {
        if (lastAt?.let { now - it < minSpacingMs } == true) return false
        if (count >= limit) {
            if (windowMs == NO_WINDOW || now - windowStartedAt < windowMs) return false
            count = 0
        }
        if (count == 0) windowStartedAt = now
        count++
        lastAt = now
        return true
    }

    internal companion object {
        const val NO_WINDOW = Long.MAX_VALUE
    }
}
