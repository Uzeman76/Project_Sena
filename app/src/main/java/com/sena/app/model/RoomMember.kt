package com.sena.app.model

data class UserLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float = 0f,
    val updatedAt: Long = System.currentTimeMillis()
)

data class RoomMember(
    val deviceId: String,
    val displayName: String,
    val avatar: AvatarConfig = AvatarConfig.defaultForSeed(deviceId),
    val isOnline: Boolean = false,
    val lastSeen: Long = System.currentTimeMillis(),
    val localReceivedAt: Long = System.currentTimeMillis(),
    val location: UserLocation? = null,
    val isLocationSharing: Boolean = false,
    val isMe: Boolean = false
)
