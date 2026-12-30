package com.iftin.tenant

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** FCM transport only. Customer-specific routing must be verified on the server. */
class TenantPushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["kind"] == "order_delivered") return
        val title = message.notification?.title ?: message.data["title"] ?: return
        val body = message.notification?.body ?: message.data["body"] ?: return
        if (title.isBlank() || body.isBlank()) return
        ensureTenantPushChannel(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return
        val id = (message.data["notification_id"] ?: message.messageId ?: title + body).hashCode()
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val action = PendingIntent.getActivity(this, id, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // Large icon (full-color tenant logo) and accent color are generated per
        // tenant at build time; look them up by name so stub/CI resource sets
        // without them still compile and simply skip them.
        val largeIconId = resources.getIdentifier("tenant_notification_large", "drawable", packageName)
        val colorId = resources.getIdentifier("tenant_notification_color", "color", packageName)
        val notification = NotificationCompat.Builder(this, TENANT_PUSH_CHANNEL)
            .setSmallIcon(R.drawable.ic_tenant_notification)
            .apply {
                if (largeIconId != 0) setLargeIcon(BitmapFactory.decodeResource(resources, largeIconId))
                if (colorId != 0) setColor(ContextCompat.getColor(this@TenantPushService, colorId))
            }
            .setContentTitle(title.take(100))
            .setContentText(body.take(500))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(500)))
            .setContentIntent(action)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(this).notify(id, notification)
    }
    // Registration is intentionally not bound to a locally entered phone number.
    // The server-side registration protocol will handle verified ownership.
}

internal const val TENANT_PUSH_CHANNEL = "tenant_service_updates"

internal fun ensureTenantPushChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= 26) {
        val channel = NotificationChannel(TENANT_PUSH_CHANNEL, "Ogeysiisyada",
            NotificationManager.IMPORTANCE_DEFAULT)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
