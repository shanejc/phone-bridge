package com.shane.phonebridge

import kotlinx.serialization.Serializable

@Serializable
data class CallEvent(
    val id: String,
    val number: String? = null,
    val state: String, // RINGING, OFFHOOK, IDLE
    val timestamp: Long
)
