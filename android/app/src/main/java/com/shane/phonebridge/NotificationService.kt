package com.shane.phonebridge

import android.app.PendingIntent
import android.app.RemoteInput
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
    val actions: List<NotificationAction> = emptyList()
)

@Serializable
data class NotificationAction(
    val title: String,
    val isReply: Boolean = false,
    val remoteInputLabel: String? = null
)

class NotificationService : NotificationListenerService() {

    companion object {
        var instance: NotificationService? = null
            private set

        // Map notification ID -> StatusBarNotification key for dismissal
        private val _notificationKeys = mutableMapOf<String, String>()
        // Map notification ID -> list of actions with RemoteInput for replies
        private val _notificationActions = mutableMapOf<String, List<Pair<String, NotificationAction>>>()

        fun dismissNotification(notifId: String): Boolean {
            val key = synchronized(_notificationKeys) { _notificationKeys[notifId] }
            return try {
                if (key != null) {
                    instance?.cancelNotification(key)
                    synchronized(_notificationKeys) { _notificationKeys.remove(notifId) }
                    synchronized(_notificationActions) { _notificationActions.remove(notifId) }
                    true
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }
        }

        fun replyToNotification(notifId: String, message: String): Boolean {
            val actions = synchronized(_notificationActions) { _notificationActions[notifId] }
            if (actions == null) return false

            val replyAction = actions.find { it.second.isReply }
            if (replyAction == null) return false

            return try {
                val sbn = instance?.activeNotifications?.find {
                    synchronized(_notificationKeys) { _notificationKeys[notifId] == it.key }
                }
                if (sbn == null) return false

                val notificationAction = sbn.notification.actions?.find {
                    it.title?.toString() == replyAction.first
                }
                if (notificationAction == null) return false

                val remoteInputs = notificationAction.remoteInputs
                if (remoteInputs == null || remoteInputs.isEmpty()) return false

                val remoteInput = remoteInputs[0]
                val replyIntent = Intent().apply {
                    val bundle = android.os.Bundle()
                    bundle.putCharSequence(remoteInput.resultKey, message)
                    RemoteInput.addResultsToIntent(remoteInputs, this, bundle)
                }

                notificationAction.actionIntent.send(instance, 0, replyIntent)
                true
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

        // Parse actions and RemoteInputs
        val actions = mutableListOf<Pair<String, NotificationAction>>()
        sbn.notification.actions?.forEach { action ->
            val remoteInputs = action.remoteInputs
            val isReply = remoteInputs != null && remoteInputs.isNotEmpty()
            val remoteInputLabel = if (isReply) remoteInputs!![0].label?.toString() else null
            val actionTitle = action.title?.toString() ?: "Action"
            actions.add(actionTitle to NotificationAction(
                title = actionTitle,
                isReply = isReply,
                remoteInputLabel = remoteInputLabel
            ))
        }

        val notifId = "${sbn.packageName}_${sbn.id}_${sbn.postTime}"
        synchronized(_notificationKeys) {
            _notificationKeys[notifId] = sbn.key
        }
        synchronized(_notificationActions) {
            _notificationActions[notifId] = actions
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
            isClearable = sbn.isClearable,
            actions = actions.map { it.second }
        )

        BridgeService.addNotification(notif)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        val notifId = "${sbn.packageName}_${sbn.id}_${sbn.postTime}"
        synchronized(_notificationKeys) { _notificationKeys.remove(notifId) }
        synchronized(_notificationActions) { _notificationActions.remove(notifId) }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeNotifications?.forEach { onNotificationPosted(it) }
    }
}
