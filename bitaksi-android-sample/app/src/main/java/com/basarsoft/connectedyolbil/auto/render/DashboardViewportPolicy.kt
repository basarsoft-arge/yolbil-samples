package com.basarsoft.connectedyolbil.auto.render

/** Host'un bildirdigi bir alanin yatay sinirlari (surface pikseli). */
internal data class HorizontalSpan(val left: Int, val right: Int) {
    /** Host bos dikdortgeni "su an bilinmiyor" anlaminda gonderir. */
    val isKnown: Boolean get() = right > left
}

/** Dashboard (bolunmus ekran) kararini visible area'dan verir; stable area yalnizca visible bilinmiyorken yedektir. */
internal object DashboardViewportPolicy {
    private const val MIN_COVERED_RIGHT_RATIO = 0.25f

    fun isDashboard(surfaceWidth: Int, visible: HorizontalSpan?, stable: HorizontalSpan?): Boolean {
        if (surfaceWidth <= 0) return false
        val current = visible?.takeIf { it.isKnown } ?: stable?.takeIf { it.isKnown } ?: return false
        if (current.right !in 1..surfaceWidth) return false
        return (surfaceWidth - current.right) > surfaceWidth * MIN_COVERED_RIGHT_RATIO
    }

    /** Tam ekran alanindan hemen sonra gelen dashboard alani, host'un eski yerlesimden gonderdigi yankidir. */
    fun isStaleDashboardEcho(surfaceWidth: Int, area: HorizontalSpan, elapsedSinceFullVisibleAreaMs: Long): Boolean =
        elapsedSinceFullVisibleAreaMs in 0..STALE_ECHO_WINDOW_MS && isDashboard(surfaceWidth, area, null)

    /** Tam ekran alanindan kisa sure sonra gelen dashboard alani host'a yeniden hesaplatilarak dogrulanir. */
    fun needsHostResync(surfaceWidth: Int, area: HorizontalSpan, elapsedSinceFullVisibleAreaMs: Long): Boolean =
        elapsedSinceFullVisibleAreaMs in 0..HOST_RESYNC_WINDOW_MS && isDashboard(surfaceWidth, area, null)

    const val STALE_ECHO_WINDOW_MS = 60L
    const val HOST_RESYNC_WINDOW_MS = 500L
}
