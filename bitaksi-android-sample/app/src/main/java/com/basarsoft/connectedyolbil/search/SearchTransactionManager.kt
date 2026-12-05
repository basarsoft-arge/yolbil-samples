package com.basarsoft.connectedyolbil.search

import java.util.UUID

/**
 * Keeps the address-service tId stable for one user search flow.
 *
 * A flow starts with the first non-blank query, continues through autocomplete
 * requests and the selected result's /get request, then ends when /get finishes,
 * the input is cleared, or the flow has been idle for [inactivityTimeoutMillis].
 */
class SearchTransactionManager(
    private val inactivityTimeoutMillis: Long = DEFAULT_INACTIVITY_TIMEOUT_MILLIS,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val newTransactionId: () -> String = { UUID.randomUUID().toString() }
) {
    private var activeTransactionId: String? = null
    private var lastActivityMillis: Long = 0L

    @Synchronized
    fun forSearch(query: String): String? {
        if (query.isBlank()) {
            reset()
            return null
        }

        val now = nowMillis()
        val isExpired = activeTransactionId != null &&
            now - lastActivityMillis > inactivityTimeoutMillis
        if (activeTransactionId == null || isExpired) {
            activeTransactionId = newTransactionId()
        }
        lastActivityMillis = now
        return activeTransactionId
    }

    @Synchronized
    fun complete(transactionId: String?) {
        if (transactionId != null && transactionId == activeTransactionId) {
            reset()
        }
    }

    @Synchronized
    fun reset() {
        activeTransactionId = null
        lastActivityMillis = 0L
    }

    fun standalone(): String = newTransactionId()

    companion object {
        const val DEFAULT_INACTIVITY_TIMEOUT_MILLIS = 60_000L
    }
}

enum class SearchTransactionScope {
    PHONE,
    ANDROID_AUTO
}

internal object SearchTransactions {
    private val managers = SearchTransactionScope.entries.associateWith {
        SearchTransactionManager()
    }

    fun manager(scope: SearchTransactionScope): SearchTransactionManager =
        requireNotNull(managers[scope])

    fun standalone(): String = UUID.randomUUID().toString()
}

fun clearActiveSearchTransaction(scope: SearchTransactionScope = SearchTransactionScope.PHONE) {
    SearchTransactions.manager(scope).reset()
}
