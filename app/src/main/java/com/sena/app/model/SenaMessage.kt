package com.sena.app.model

enum class MessageType {
    TEXT,
    DRAWING,
    PHOTO,
    VIDEO,
    LOCATION
}

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class SenaMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val type: MessageType,
    val text: String = "",
    val imagePath: String? = null,
    val mediaPath: String? = null,
    val durationSec: Int = 0,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationLabel: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val isFromMe: Boolean = false
)
