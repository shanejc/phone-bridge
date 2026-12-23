package com.shane.phonebridge

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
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

    companion object {
        var instance: NotificationService? = null
            private set

        // Map notification ID -> StatusBarNotification key for dismissal
        private val _notificationKeys = mutableMapOf<String, String>()

        fun dismissNotification(notifId: String): Boolean {
            val key = synchronized(_notificationKeys) { _notificationKeys[notifId] }
            return try {
                if (key != null) {
                    instance?.cancelNotification(key)
                    synchronized(_notificationKeys) { _notificationKeys.remove(notifId) }
                    true
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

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

        val notifId = "${sbn.packageName}_${sbn.id}_${sbn.postTime}"
        synchronized(_notificationKeys) {
            _notificationKeys[notifId] = sbn.key
        }

        val notif = PhoneNotification(
            id = notifId,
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
        activeNotifications?.forEach { onNotificationPosted(it) }
    }
}
