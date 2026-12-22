package com.shane.phonebridge

import android.content.Context
import android.telephony.SmsManager

object SmsUtils {
    fun sendSms(context: Context, number: String, body: String): Boolean {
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
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
