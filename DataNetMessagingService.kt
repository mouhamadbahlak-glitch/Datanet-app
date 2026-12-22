package com.datanet.portal

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * خدمة استقبال إشعارات Firebase (FCM) لتطبيق المشتركين.
 * تستقبل الرسائل حتى والتطبيق مقفول، وتعرض إشعاراً عادياً بالنظام.
 */
class DataNetMessagingService : FirebaseMessagingService() {

    companion object {
        private const val CHANNEL_ID = "datanet_notifications"
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // التوكن الجديد لازم ينبعت للسيرفر لربطه بحساب المشترك.
        // التسجيل الفعلي (مع اسم المستخدم) بيصير من MainActivity بعد تسجيل الدخول،
        // هون منخزنه محلياً بس لإعادة الاستخدام.
        getSharedPreferences("datanet_prefs", MODE_PRIVATE)
            .edit()
            .putString("fcm_token", token)
            .putBoolean("fcm_token_sent", false)
            .apply()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val title = message.notification?.title
            ?: message.data["title"]
            ?: getString(R.string.app_name)
        val body = message.notification?.body
            ?: message.data["body"]
            ?: return

        showNotification(title, body)
    }

    private fun showNotification(title: String, body: String) {
        val nm = getSystemService(NotificationManager::class.java)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "إشعارات داتا نت",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "تنبيهات الاشتراك والفواتير وانتهاء الباقة"
                }
                nm.createNotificationChannel(channel)
            }
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        nm.notify(System.currentTimeMillis().toInt(), notification)
    }
}
