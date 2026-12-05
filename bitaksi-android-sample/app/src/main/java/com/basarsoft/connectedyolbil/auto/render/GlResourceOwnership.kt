package com.basarsoft.connectedyolbil.auto.render

import java.util.concurrent.atomic.AtomicLong

/** Access on the thread with the current GL context. Native handles alone can be reused. */
internal class GlResourceOwnership {
    private var owner: Any? = null
    var samplerName: String = ""
        private set

    fun owns(context: Any, hasSampler: (String) -> Boolean): Boolean =
        owner == context && samplerName.isNotEmpty() && hasSampler(samplerName)

    fun reset(context: Any, hasSampler: (String) -> Boolean, delete: () -> Unit, forget: () -> Unit) {
        if (owns(context, hasSampler)) delete()
        forget()
        owner = context
        samplerName = "uHudTex${nextId.incrementAndGet()}"
    }

    private companion object {
        val nextId = AtomicLong()
    }
}
