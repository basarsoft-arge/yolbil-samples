package com.basarsoft.connectedyolbil.screens.map.enforcement

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.yolbil.auth.GatewayTokenManager
import com.basarsoft.yolbil.auth.GatewayTokenType
import com.basarsoft.yolbil.navigation.NavigationSpeedEnforcement
import com.basarsoft.yolbil.route.RadarAlertSettings
import com.basarsoft.yolbil.route.RadarAlertSettingsService
import com.basarsoft.yolbil.route.RadarAlertSettingsUpdate
import com.basarsoft.yolbil.route.RouteToolClient
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject

/**
 * The two switches of the settings screen, both on by default. Each one turns its whole kind off: sound,
 * on-screen warnings and everything drawn on the map (icons, corridor band, labels).
 *
 * The one owner of these values: kept on the device and applied to the speed-enforcement session. A
 * registered user's change is also written to the server (`PUT radar-alert-settings`, the same record as
 * the web panel); a failed write turns the switch back and says so. Server values that arrive later (the
 * web, another device) update the switches. The other fields of that record are left as they are.
 */
object RadarAlertPreferences {
    private const val TAG = "SpeedEnforcement"
    private const val PREFS = "radar_alert_switches"

    /** One switch: its saved key, the server field and how a partial update sets it. */
    enum class Switch(val key: String, val field: String, val update: (RadarAlertSettingsUpdate, Boolean) -> Unit) {
        FIXED_RADAR("fixed_radar", "fixedRadar", { u, v -> u.setFixedRadar(v) }),
        AVERAGE_SPEED_CORRIDOR("average_speed_corridor", "averageSpeedCorridor", { u, v -> u.setAverageSpeedCorridor(v) })
    }

    private val states = Switch.values().associateWith { mutableStateOf(true) }
    fun state(switch: Switch): MutableState<Boolean> = states.getValue(switch)

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var context: Context? = null
    // Server writes not answered yet: a READY value read before them is older than the switch.
    private val pendingWrites = AtomicInteger()

    fun init(appContext: Context) {
        if (context != null) return
        context = appContext.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        for ((switch, value) in states) value.value = prefs.getBoolean(switch.key, true)
    }

    /** Settings switch changed (main thread). */
    fun set(switch: Switch, enabled: Boolean, enforcement: NavigationSpeedEnforcement?) {
        val value = state(switch)
        val previous = value.value
        if (previous == enabled) return
        value.value = enabled
        save()
        applyTo(enforcement)
        if (isGuest()) return // Guest settings stay on the device (the server answers 403).
        pendingWrites.incrementAndGet()
        worker.execute {
            val ok = runCatching {
                val client = RouteToolClient(BaseSettings.NAVIGATION_GATEWAY_BASE_URL)
                client.tokenManager = GatewayTokenManager.getSharedInstance()
                val update = RadarAlertSettingsUpdate()
                switch.update(update, enabled) // Only the changed field.
                RadarAlertSettingsService(client).update(update).isSuccess
            }.getOrElse { Log.w(TAG, "radar alert settings PUT failed: ${it.message}"); false }
            main.post {
                pendingWrites.decrementAndGet()
                if (ok) return@post
                // As the web does: the switch goes back to the confirmed value and the user is told.
                value.value = previous
                save()
                applyTo(enforcement)
                context?.let { Toast.makeText(it, R.string.txt_settings_radar_alert_save_failed, Toast.LENGTH_SHORT).show() }
            }
        }
    }

    /** The switches over whatever the session holds; its other fields are kept. */
    fun applyTo(enforcement: NavigationSpeedEnforcement?) {
        val session = enforcement ?: return
        runCatching {
            val current = session.snapshot.settings
            if (Switch.values().all { valueOf(current, it) == state(it).value }) return
            session.setLocalSettings(RadarAlertSettings.fromJSON(withSwitches(current.toJSON())))
        }.onFailure { Log.w(TAG, "radar alert switches not applied: ${it.message}") }
    }

    /** A settings copy with every switch field replaced by its switch. */
    fun withSwitches(json: String): String {
        val out = JSONObject(json)
        for ((switch, value) in states) out.put(switch.field, value.value)
        return out.toString()
    }

    /** Server-confirmed values (READY snapshot) win: the web or another device may have changed them. */
    fun onServerSettings(settings: RadarAlertSettings) {
        val server = Switch.values().associateWith { valueOf(settings, it) }
        main.post {
            if (pendingWrites.get() > 0) return@post
            if (server.all { (switch, value) -> state(switch).value == value }) return@post
            for ((switch, value) in server) state(switch).value = value
            save()
        }
    }

    private fun valueOf(settings: RadarAlertSettings, switch: Switch): Boolean = when (switch) {
        Switch.FIXED_RADAR -> settings.isFixedRadarEnabled
        Switch.AVERAGE_SPEED_CORRIDOR -> settings.isAverageSpeedCorridorEnabled
    }

    private fun save() {
        val editor = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit() ?: return
        for ((switch, value) in states) editor.putBoolean(switch.key, value.value)
        editor.apply()
    }

    private fun isGuest(): Boolean = runCatching {
        val type = GatewayTokenManager.getSharedInstance().tokenType
        type == GatewayTokenType.GUEST || type == GatewayTokenType.AUTO_GUEST
    }.getOrDefault(true)
}
