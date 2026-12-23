package com.shane.phonebridge

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.SmsManager

enum class SmsSendMethod {
    DIRECT,
    INTENT,
    FAILED
}

data class SmsSendResult(
    val success: Boolean,
    val method: String,
    val message: String
)

object SmsUtils {

    /**
     * Try to send SMS directly via SmsManager (requires SEND_SMS permission).
     * Falls back to launching the default SMS app with a pre-filled message.
     */
    fun sendSms(context: Context, number: String, body: String): SmsSendResult {
        val direct = tryDirectSend(context, number, body)
        if (direct != null) return direct

        val intent = tryIntentSend(context, number, body)
        if (intent != null) return intent

        return SmsSendResult(
            success = false,
            method = SmsSendMethod.FAILED.name.lowercase(),
            message = "Could not send SMS. Ensure a default SMS app is installed."
        )
    }

    private fun tryDirectSend(context: Context, number: String, body: String): SmsSendResult? {
        return try {
            val smsManager = SmsManager.getDefault()
            val parts = smsManager.divideMessage(body)
            smsManager.sendMultipartTextMessage(number, null, parts, null, null)
            BridgeService.addSms(
                SmsMessage(
                    id = "${number}_${System.currentTimeMillis()}",
                    number = number,
                    body = body,
                    timestamp = System.currentTimeMillis(),
                    type = "sent"
                )
            )
            SmsSendResult(
                success = true,
                method = SmsSendMethod.DIRECT.name.lowercase(),
                message = "SMS sent directly"
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun tryIntentSend(context: Context, number: String, body: String): SmsSendResult? {
        return try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:$number")
                putExtra("sms_body", body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            SmsSendResult(
                success = true,
                method = SmsSendMethod.INTENT.name.lowercase(),
                message = "Opened SMS app — tap send to confirm"
            )
        } catch (_: Exception) {
            null
        }
    }
}
