// service/LocationTrackingService.kt
package com.basarsoft.connectedyolbil.service

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresPermission
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.*
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.appContainer
import com.basarsoft.connectedyolbil.screens.map.navigation.getIconForDirection
import com.basarsoft.connectedyolbil.screens.map.navigation.getDirectionText
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

class LocationTrackingService : Service() {

    companion object {
        var simulationMode = false
        const val NOTIF_CHANNEL_ID = "yb_location_ch_silent"
        const val NOTIF_ID = 1011
        const val EXTRA_OPEN_NAVIGATION = "open_navigation_from_notification"
        const val ACTION_END_NAVIGATION = "com.basarsoft.connectedyolbil.END_NAVIGATION"

        data class LonLat(val lon: Double, val lat: Double)
        private val _locations = MutableSharedFlow<LonLat>(replay = 1, extraBufferCapacity = 4)
        val locations = _locations.asSharedFlow()

        fun start(ctx: Context) {
            // Android 14+ (targetSdk 34/35) kısıtları: izinler yoksa veya uygun durumda değilsek servis başlatma
            val fine = ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION)
            val coarse = ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_COARSE_LOCATION)
            if (fine != PackageManager.PERMISSION_GRANTED && coarse != PackageManager.PERMISSION_GRANTED) return

            runCatching {
                val i = Intent(ctx, LocationTrackingService::class.java)
                ContextCompat.startForegroundService(ctx, i)
            }.onFailure { /* sessiz geç */ }
        }
        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, LocationTrackingService::class.java))
        }
    }

    private lateinit var fused: FusedLocationProviderClient
    private var callback: LocationCallback? = null
    private val vm: MapViewModel
        get() = applicationContext.appContainer.mapViewModel

    private var lastLocationTime = System.currentTimeMillis()
    private var watchdogJob: Job? = null

    // --- Bildirim için eklenen alanlar (davranışı bozmaz) ---
    private lateinit var nm: NotificationManager
    private lateinit var notifBuilder: NotificationCompat.Builder
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastHeader: String? = null
    private var lastInstruction: String? = null
    private var lastCommand: String? = null
    private var lastStepDistance: String? = null
    private var lastRoutingActive: Boolean? = null
    // --------------------------------------------------------

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    override fun onCreate() {
        super.onCreate()
        fused = LocationServices.getFusedLocationProviderClient(this)
        createNotificationChannel()

        // Mevcut başlangıç içeriğini koruyarak builder'a taşıyoruz
        nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifBuilder = NotificationCompat.Builder(this, NOTIF_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_app_icon)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.txt_location_background))
            .setOngoing(true)
            .setSilent(true)
            .setCategory(Notification.CATEGORY_SERVICE)

        try {
            startForeground(NOTIF_ID, notifBuilder.build())
        } catch (se: SecurityException) {
            // Android 14/15: uygun durumda değilsek crash etme; servis kapanır
            stopSelf()
            return
        }

        // İlk açılışta son bilinen konumu almayı dene (izin yoksa sessizce geç)
        runCatching {
            fused.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    AppSession.setLastKnowLocationRaw(loc.longitude, loc.latitude)
                    lastLocationTime = System.currentTimeMillis()
                }
            }
        }

        // Bildirimi canlı güncelle (yalın ve bağımsız; Compose’a bağımlı değil)
        startNotificationUpdater()

        runCatching { startLocationUpdates() }
        startWatchdog() // servis açıldığında başlasın
    }

    override fun onDestroy() {
        stopLocationUpdates()
        watchdogJob?.cancel()
        serviceScope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (::nm.isInitialized) nm.cancel(NOTIF_ID)
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    private fun startLocationUpdates() {
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
            .setMinUpdateIntervalMillis(1000L)
            .setMinUpdateDistanceMeters(2f)
            .setWaitForAccurateLocation(false)
            .build()

        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                if (simulationMode) return // Simülasyonda fused veriyi işlemeyelim
                val loc = result.lastLocation ?: return
                AppSession.setLastKnowLocationRaw(loc.longitude, loc.latitude)
                Log.w("Konum", "Arka planda konum setlendi")
                lastLocationTime = System.currentTimeMillis()

                // İsteyenler için canlı akış (mevcut davranışı bozmaz)
                runCatching { _locations.tryEmit(LonLat(loc.longitude, loc.latitude)) }
            }
        }
        try {
            fused.requestLocationUpdates(req, callback as LocationCallback, mainLooper)
        } catch (se: SecurityException) {
            // İzin yoksa sessizce çık; AA ve diğer kaynaklar konumu besleyebilir
            Log.w("Konum", "İzin yok: requestLocationUpdates gagaladı")
        }
    }

    private fun stopLocationUpdates() {
        callback?.let { fused.removeLocationUpdates(it) }
        callback = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                NOTIF_CHANNEL_ID,
                getString(R.string.txt_location_service_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                setSound(null, null)
                enableVibration(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(ch)
        }
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    private fun startWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = CoroutineScope(Dispatchers.Default).launch {
            while (isActive) {
                delay(10_000) // her 10 sn'de bir kontrol
                if (simulationMode) continue // Simülasyondayken watchdog dokunmasın
                val since = System.currentTimeMillis() - lastLocationTime
                if (since > 30_000) { // 30 sn'dir konum yoksa
                    Log.w("Konum", "Watchdog tetiklendi, yeniden başlatılıyor (son konum ${since}ms önce)")
                    withContext(Dispatchers.Main) {
                        stopLocationUpdates()
                        startLocationUpdates()
                    }
                }
            }
        }
    }

    // --- Bildirim güncelleme yardımcıları ---
    private fun startNotificationUpdater() {
        serviceScope.launch {
            while (isActive) {
                val routingActive = runCatching { vm.isRoutingStarted.value }.getOrDefault(false)
                // VM’den değerleri al (null/blank kontrol)
                val t = runCatching { vm?.totalTime?.value }.getOrNull()
                val d = runCatching { vm?.totalDistance?.value }.getOrNull()
                val instrRaw = runCatching { vm?.dynamicManifestText?.value }.getOrNull()
                val command = runCatching { vm.dynamicManifestCommand.value }.getOrDefault("")
                val manifestText = runCatching { getDirectionText(command) }.getOrNull()
                val stepDistance = formatStepDistance(
                    runCatching { vm.dynamicManifestDistance.value }.getOrDefault("")
                )


                val header = buildHeader(t, d)
                val instruction = (instrRaw ?: "").ifBlank { getString(R.string.txt_location_tracking) }

                if (routingActive != lastRoutingActive || header != lastHeader || instruction != lastInstruction ||
                    command != lastCommand || stepDistance != lastStepDistance
                ) {
                    if (routingActive) {
                        updateNotification(header, instruction, manifestText, command, stepDistance)
                    } else {
                        updateLocationTrackingNotification()
                    }
                    lastRoutingActive = routingActive
                    lastHeader = header
                    lastInstruction = instruction
                    lastCommand = command
                    lastStepDistance = stepDistance
                }

                delay(1000L) // hafif polling; compose bağımsız
            }
        }
    }

    private fun updateLocationTrackingNotification() {
        val notification = NotificationCompat.Builder(this, NOTIF_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_app_icon)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.txt_location_background))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        nm.notify(NOTIF_ID, notification)
    }

    private fun buildHeader(totalTime: String?, totalDistance: String?): String {
        val t = totalTime?.takeUnless { it.isBlank() }
        val d = totalDistance?.takeUnless { it.isBlank() }

        return if (t == null && d == null) {
            // Her ikisi de yoksa resource’tan al
            getString(R.string.txt_location_tracking)
        } else {
            "Yolbil · ${t ?: "—"} · ${d ?: "—"}"
        }
    }

    private fun formatStepDistance(raw: String): String {
        val meters = raw.trim().toDoubleOrNull() ?: return raw.trim()
        return if (meters >= 1000.0) {
            String.format(java.util.Locale.getDefault(), "%.1f km", meters / 1000.0)
        } else {
            "${meters.toInt()} m"
        }
    }

    private fun updateNotification(
        header: String,
        instruction: String,
        manifestText: String?,
        command: String,
        stepDistance: String
    ) {
        val iconRes = getIconForDirection(command).takeIf { it != 0 } ?: R.drawable.go_straight
        val largeIcon = getLargeIconBitmap(this, iconRes)
        val maneuver = manifestText?.takeUnless { it.isBlank() }.orEmpty()
        val navigationTitle = listOf(stepDistance, maneuver)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { header }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_NAVIGATION, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val endNavigationIntent = PendingIntent.getBroadcast(
            this,
            1,
            Intent(this, NavigationNotificationActionReceiver::class.java)
                .setAction(ACTION_END_NAVIGATION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (Build.VERSION.SDK_INT >= 36) {
            val chipIcon = Icon.createWithResource(this, iconRes).apply {
                setTint(Color.WHITE)
            }
            val notification = Notification.Builder(this, NOTIF_CHANNEL_ID)
                .setSmallIcon(chipIcon)
                .setLargeIcon(largeIcon)
                .setContentTitle(navigationTitle)
                .setContentText(instruction)
                .setSubText(header)
                .setShortCriticalText(stepDistance.take(7))
                .setContentIntent(contentIntent)
                .setStyle(Notification.BigTextStyle().bigText(instruction))
                .addAction(
                    Notification.Action.Builder(
                        null,
                        getString(R.string.txt_end_navigation),
                        endNavigationIntent
                    ).build()
                )
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .addExtras(
                    Bundle().apply {
                        putBoolean("android.requestPromotedOngoing", true)
                    }
                )
                .build()
            nm.notify(NOTIF_ID, notification)
            return
        }

        notifBuilder
            .clearActions()
            .addAction(0, getString(R.string.txt_end_navigation), endNavigationIntent)
            .setSmallIcon(R.drawable.ic_app_icon)
            .setLargeIcon(largeIcon)
            .setContentTitle(navigationTitle)
            .setContentText(instruction)
            .setSubText(header)
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_NAVIGATION)
            .setStyle(NotificationCompat.BigTextStyle().bigText(instruction))

        nm.notify(NOTIF_ID, notifBuilder.build())
    }

    private fun getLargeIconBitmap(context: Context, @DrawableRes drawableId: Int): Bitmap {
        val drawable = AppCompatResources.getDrawable(context, drawableId)!!.mutate()
        DrawableCompat.setTint(drawable, android.graphics.Color.WHITE)
        val width  = context.resources.getDimensionPixelSize(android.R.dimen.notification_large_icon_width)
        val height = context.resources.getDimensionPixelSize(android.R.dimen.notification_large_icon_height)

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        return bmp
    }
    // --------------------------------------
}
