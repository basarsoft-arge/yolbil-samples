package com.basarsoft.connectedyolbil.auto.receivers

// Android Auto oturum ve yayin olaylarini dinleyen receiver siniflarini icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.Manifest
import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R

class AASessionReceiver : BroadcastReceiver() {
    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != "com.basarsoft.connectedyolbil.AA_SESSION_START") return

        val hasNotifPerm = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

        if (!hasNotifPerm) {
            // AA bağımsızlığı: Bildirim izni yoksa telefona zorla geçiş yapma.
            // Sessizce çık.
            return
        }

        ensureChannel(ctx, "nav_channel_silent", "Navigasyon")

        val contentIntent = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java)
                .putExtra("fromAA", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(ctx, "nav_channel_silent")
            .setSmallIcon(R.drawable.ic_app_icon)
            .setContentTitle(ctx.getString(R.string.txt_started_in_android_auto))
            .setContentText(ctx.getString(R.string.txt_tap_to_open_on_phone))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
            .build()

        postNotification(ctx, 42, notif)
    }
}

private fun ensureChannel(ctx: Context, id: String, name: String) {
    if (Build.VERSION.SDK_INT >= 26) {
        val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (mgr.getNotificationChannel(id) == null) {
            mgr.createNotificationChannel(
                NotificationChannel(id, name, NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
    }
}

@RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
private fun postNotification(ctx: Context, id: Int, notif: Notification) {
    NotificationManagerCompat.from(ctx).notify(id, notif)
}
