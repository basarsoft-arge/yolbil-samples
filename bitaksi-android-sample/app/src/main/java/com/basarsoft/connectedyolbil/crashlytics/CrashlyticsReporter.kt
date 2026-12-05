package com.basarsoft.connectedyolbil.crashlytics

import android.os.Build
import com.basarsoft.connectedyolbil.BuildConfig
import com.google.firebase.crashlytics.FirebaseCrashlytics
import java.net.URI

internal typealias CrashlyticsEventContext = Map<String, Any>

internal object CrashlyticsEventContextFactory {
    fun route(
        routeType: String,
        navigationState: String,
        androidAutoActive: Boolean,
        throwable: Throwable? = null
    ): CrashlyticsEventContext = base(
        errorCode = "ROUTE_ERROR", endpointName = "",
        httpStatus = throwable?.let(::extractCrashlyticsHttpStatus) ?: -1,
        routeType = routeType, navigationState = navigationState, androidAutoActive = androidAutoActive
    )

    fun search(endpointName: String, throwable: Throwable, androidAutoActive: Boolean): CrashlyticsEventContext {
        val httpStatus = extractCrashlyticsHttpStatus(throwable)
        val isAuth = isAuthStatus(httpStatus) || isAuthMessage(throwable.message.orEmpty())
        return base(
            errorCode = if (isAuth) "AUTH_ERROR" else "SEARCH_ERROR",
            endpointName = sanitizeCrashlyticsEndpointName(endpointName),
            httpStatus = httpStatus,
            routeType = "", navigationState = "", androidAutoActive = androidAutoActive
        )
    }

    fun tile(androidAutoActive: Boolean): CrashlyticsEventContext = base(
        errorCode = "TILE_ERROR", endpointName = "",
        httpStatus = -1, routeType = "", navigationState = "", androidAutoActive = androidAutoActive
    )

    fun auth(endpointName: String, throwable: Throwable, androidAutoActive: Boolean): CrashlyticsEventContext = base(
        errorCode = "AUTH_ERROR", endpointName = sanitizeCrashlyticsEndpointName(endpointName),
        httpStatus = extractCrashlyticsHttpStatus(throwable), routeType = "", navigationState = "",
        androidAutoActive = androidAutoActive
    )

    private fun base(
        errorCode: String, endpointName: String, httpStatus: Int,
        routeType: String, navigationState: String, androidAutoActive: Boolean
    ): CrashlyticsEventContext = linkedMapOf(
        "sdk_version" to BuildConfig.SDK_VERSION,
        "app_version" to BuildConfig.VERSION_NAME,
        "build_number" to BuildConfig.VERSION_CODE,
        "environment" to resolveCrashlyticsEnvironment(),
        "endpoint_name" to endpointName,
        "http_status" to httpStatus,
        "error_code" to errorCode,
        "route_type" to routeType,
        "navigation_state" to navigationState,
        "android_auto_active" to androidAutoActive,
        "device_model" to "${Build.MANUFACTURER} ${Build.MODEL}",
        "android_version" to Build.VERSION.RELEASE
    )
}

internal fun resolveCrashlyticsEnvironment(): String = BuildConfig.CRASHLYTICS_ENVIRONMENT

private val HTTP_STATUS_REGEX = Regex(
    "(?:HTTP(?:/[\\d.]+)?\\s+|status[=:]\\s*|code[=:]\\s*)([45]\\d{2})",
    RegexOption.IGNORE_CASE
)

internal fun extractCrashlyticsHttpStatus(throwable: Throwable): Int =
    HTTP_STATUS_REGEX.find(throwable.message.orEmpty())
        ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: -1

private fun isAuthMessage(message: String): Boolean =
    message.contains("unauthorized", ignoreCase = true)

internal fun sanitizeCrashlyticsThrowable(category: String, throwable: Throwable): Throwable {
    val sanitized = RuntimeException("$category (${throwable::class.java.simpleName})")
    sanitized.stackTrace = throwable.stackTrace
    return sanitized
}

internal fun sanitizeCrashlyticsEndpointName(endpointName: String): String {
    val value = endpointName.trim()
    val path = runCatching {
        URI(value).takeIf { it.isAbsolute }?.path
    }.getOrNull()
    return (path ?: value.substringBefore('?').substringBefore('#'))
        .ifBlank { "unknown" }
        .take(200)
}

private fun isAuthStatus(status: Int): Boolean = status == 401 || status == 403

object CrashlyticsReporter {
    private val crashlytics get() = FirebaseCrashlytics.getInstance()
    private val reportLock = Any()

    fun initialize() {
        crashlytics.setCrashlyticsCollectionEnabled(BuildConfig.CRASHLYTICS_ENABLED)
        if (!BuildConfig.CRASHLYTICS_ENABLED) return
        crashlytics.setCustomKey("app_version", BuildConfig.VERSION_NAME)
        crashlytics.setCustomKey("build_number", BuildConfig.VERSION_CODE)
        crashlytics.setCustomKey("sdk_version", BuildConfig.SDK_VERSION)
        crashlytics.setCustomKey("device_model", "${Build.MANUFACTURER} ${Build.MODEL}")
        crashlytics.setCustomKey("android_version", Build.VERSION.RELEASE)
        crashlytics.setCustomKey("environment", BuildConfig.CRASHLYTICS_ENVIRONMENT)
    }

    fun reportRouteError(throwable: Throwable, routeType: String, navigationState: String, androidAutoActive: Boolean) {
        if (!BuildConfig.CRASHLYTICS_ENABLED) return
        record(
            CrashlyticsEventContextFactory.route(routeType, navigationState, androidAutoActive, throwable),
            "ROUTE_ERROR",
            throwable
        )
    }

    fun reportSearchError(throwable: Throwable, endpointName: String, androidAutoActive: Boolean = false) {
        if (!BuildConfig.CRASHLYTICS_ENABLED) return
        val context = CrashlyticsEventContextFactory.search(endpointName, throwable, androidAutoActive)
        record(context, context.getValue("error_code").toString(), throwable)
    }

    fun reportTileError(throwable: Throwable, androidAutoActive: Boolean = false) {
        if (!BuildConfig.CRASHLYTICS_ENABLED) return
        record(
            CrashlyticsEventContextFactory.tile(androidAutoActive),
            "TILE_ERROR",
            throwable
        )
    }

    fun reportAuthError(throwable: Throwable, endpointName: String, androidAutoActive: Boolean = false) {
        if (!BuildConfig.CRASHLYTICS_ENABLED) return
        record(CrashlyticsEventContextFactory.auth(endpointName, throwable, androidAutoActive), "AUTH_ERROR", throwable)
    }

    private fun record(context: CrashlyticsEventContext, category: String, throwable: Throwable) {
        synchronized(reportLock) {
            context.forEach { (key, value) -> setCustomKey(key, value) }
            crashlytics.recordException(sanitizeCrashlyticsThrowable(category, throwable))
        }
    }

    private fun setCustomKey(key: String, value: Any) {
        when (value) {
            is Boolean -> crashlytics.setCustomKey(key, value)
            is Int -> crashlytics.setCustomKey(key, value)
            is Long -> crashlytics.setCustomKey(key, value)
            is Float -> crashlytics.setCustomKey(key, value)
            is Double -> crashlytics.setCustomKey(key, value)
            else -> crashlytics.setCustomKey(key, value.toString())
        }
    }

}
