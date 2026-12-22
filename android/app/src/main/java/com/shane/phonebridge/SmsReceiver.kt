package com.shane.phonebridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.serialization.Serializable

@Serializable
data class SmsMessage(
    val id: String,
    val number: String,
    val body: String,
    val timestamp: Long,
    val type: String = "received"
)

@Serializable
data class SmsSendRequest(
    val number: String,
    val body: String
)

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            messages?.forEach { sms ->
                val msg = SmsMessage(
                    id = "${sms.originatingAddress}_${sms.timestampMillis}",
                    number = sms.originatingAddress ?: "unknown",
                    body = sms.messageBody ?: "",
                    timestamp = sms.timestampMillis
                )
                BridgeService.addSms(msg)
            }
        }
    }
}
