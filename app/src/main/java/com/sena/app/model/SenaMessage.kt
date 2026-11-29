package com.sena.app.model

enum class MessageType {
    TEXT,
    DRAWING,
    PHOTO,
    VIDEO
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
    val timestamp: Long = System.currentTimeMillis(),
    val isFromMe: Boolean = false
)
