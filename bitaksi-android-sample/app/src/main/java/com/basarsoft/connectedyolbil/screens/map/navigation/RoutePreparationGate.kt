package com.basarsoft.connectedyolbil.screens.map.navigation

// Created by Enver on 23.09.2026.
internal class RoutePreparationGate {
    private var generation = 0L
    private var pending: Long? = null

    @Synchronized fun begin(): Long? {
        if (pending != null) return null
        return generation.also { pending = it }
    }
    @Synchronized fun isCurrent(ticket: Long): Boolean = pending == ticket && generation == ticket
    @Synchronized fun finish(ticket: Long): Boolean {
        if (!isCurrent(ticket)) return false
        pending = null
        return true
    }
    @Synchronized fun invalidate() {
        generation++
        pending = null
    }
}
