package com.shane.phonebridge

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PhoneNotification(
    val id: String,
    val packageName: String,
    val appName: String,
    val title: String? = null,
    val text: String? = null,
    val tickerText: String? = null,
    val postTime: Long,
    val isOngoing: Boolean = false,
    val isClearable: Boolean = true,
    val actions: List<String> = emptyList()
)

class NotificationService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getString("android.title")
        val text = extras.getCharSequence("android.text")?.toString()
        val ticker = sbn.notification.tickerText?.toString()

        val pm = packageManager
        val appName = try {
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (_: Exception) {
            sbn.packageName
        }

        val notif = PhoneNotification(
            id = "${sbn.packageName}_${sbn.id}_${sbn.postTime}",
            packageName = sbn.packageName,
            appName = appName,
            title = title,
            text = text,
            tickerText = ticker,
            postTime = sbn.postTime,
            isOngoing = sbn.isOngoing,
            isClearable = sbn.isClearable
        )

        BridgeService.addNotification(notif)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // Optionally track dismissed notifications
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        // Optionally push existing active notifications
        activeNotifications?.forEach { onNotificationPosted(it) }
    }
}
