package com.sena.app

import android.app.Application
import com.sena.app.crypto.RoomCrypto
import com.sena.app.data.MessageRepository
import com.sena.app.data.SenaPreferences
import com.sena.app.location.LocationSharingManager
import com.sena.app.model.AvatarConfig
import com.sena.app.model.ConnectionStatus
import com.sena.app.model.MessageType
import com.sena.app.model.RoomMember
import com.sena.app.model.SenaMessage
import com.sena.app.network.IncomingPresence
import com.sena.app.network.SenaMqttManager
import com.sena.app.service.NotificationHelper
import com.sena.app.util.MediaProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class UploadProgressState(
    val label: String,
    val progress: Float
)

class SenaApplication : Application() {
    lateinit var preferences: SenaPreferences
        private set
    lateinit var repository: MessageRepository
        private set
    lateinit var mqttManager: SenaMqttManager
        private set
    lateinit var locationSharingManager: LocationSharingManager
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _uploadState = MutableStateFlow<UploadProgressState?>(null)
    val uploadState: StateFlow<UploadProgressState?> = _uploadState.asStateFlow()

    private val _avatarConfig = MutableStateFlow(AvatarConfig())
    val avatarConfig: StateFlow<AvatarConfig> = _avatarConfig.asStateFlow()

    private val membersMap = ConcurrentHashMap<String, RoomMember>()
    private val _roomMembers = MutableStateFlow<List<RoomMember>>(emptyList())
    val roomMembers: StateFlow<List<RoomMember>> = _roomMembers.asStateFlow()

    @Volatile
    private var activeRoomCode: String = ""

    @Volatile
    var isAppInForeground: Boolean = false

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)
        preferences = SenaPreferences(this)
        repository = MessageRepository(this)
        locationSharingManager = LocationSharingManager(this)
        _avatarConfig.value = preferences.avatarConfig

        mqttManager = SenaMqttManager(
            deviceId = preferences.deviceId,
            buildPresenceJson = { online -> buildMyPresenceJson(online) },
            onPayloadReceived = { roomCode, payload ->
                val isFromMe = payload.senderId == preferences.deviceId
                var imagePath: String? = null
                var mediaPath: String? = null

                when (payload.type) {
                    MessageType.DRAWING -> {
                        if (!payload.imageBase64.isNullOrBlank()) {
                            imagePath = repository.saveDrawingBase64(payload.id, payload.imageBase64)
                        }
                    }

                    MessageType.PHOTO -> {
                        if (payload.mediaBytes != null) {
                            imagePath = repository.saveDrawingBytes(payload.id, payload.mediaBytes)
                        } else if (!payload.imageBase64.isNullOrBlank()) {
                            imagePath = repository.saveDrawingBase64(payload.id, payload.imageBase64)
                        }
                    }

                    MessageType.VIDEO -> {
                        if (payload.mediaBytes != null) {
                            mediaPath = repository.saveVideoBytes(payload.id, payload.mediaBytes)
                        }
                        imagePath = if (!payload.imageBase64.isNullOrBlank()) {
                            repository.saveDrawingBase64("${payload.id}_thumb", payload.imageBase64)
                        } else if (mediaPath != null) {
                            MediaProcessor.extractVideoThumbnail(mediaPath)?.let {
                                repository.saveDrawingBytes("${payload.id}_thumb", it)
                            }
                        } else {
                            null
                        }
                    }

                    MessageType.TEXT, MessageType.LOCATION -> Unit
                }

                val message = SenaMessage(
                    id = payload.id,
                    senderId = payload.senderId,
                    senderName = payload.senderName,
                    type = payload.type,
                    text = payload.text,
                    imagePath = imagePath,
                    mediaPath = mediaPath,
                    durationSec = payload.durationSec,
                    latitude = payload.latitude,
                    longitude = payload.longitude,
                    locationLabel = payload.locationLabel,
                    timestamp = payload.timestamp,
                    isFromMe = isFromMe
                )
                val added = repository.addMessage(roomCode, message)
                if (added && !isFromMe && !isAppInForeground) {
                    NotificationHelper.showIncomingMessageNotification(this, message)
                }
            },
            onPresenceReceived = { roomCode, incoming ->
                if (RoomCrypto.normalizeRoomCode(roomCode) == activeRoomCode) {
                    handleIncomingPresence(incoming)
                }
            }
        )

        // Observe live location changes and push encrypted presence updates automatically
        appScope.launch {
            locationSharingManager.currentLocation.collect {
                if (activeRoomCode.isNotBlank()) {
                    refreshSelfMember()
                    mqttManager.broadcastPresenceNow()
                }
            }
        }

        // Observe connection status so self member online flag stays accurate
        appScope.launch {
            mqttManager.status.collect {
                if (activeRoomCode.isNotBlank()) {
                    refreshSelfMember()
                }
            }
        }

        // Periodic staleness monitor: marks silent peers offline after timeout
        appScope.launch {
            while (isActive) {
                delay(15_000L)
                pruneStaleOnlinePeers()
            }
        }
    }

    fun connectToRoom(roomCode: String) {
        val normalized = RoomCrypto.normalizeRoomCode(roomCode)
        if (normalized.isBlank()) return
        if (activeRoomCode != normalized) {
            membersMap.clear()
            activeRoomCode = normalized
        }
        preferences.roomCode = normalized
        repository.loadRoom(normalized)
        refreshSelfMember()
        mqttManager.connect(normalized)

        // Restore live location sharing if user enabled it previously and still has permission
        if (preferences.locationSharingEnabled && locationSharingManager.hasLocationPermission()) {
            locationSharingManager.startSharing()
        }
    }

    fun leaveCurrentRoom() {
        stopLocationSharing(clearPreference = true)
        activeRoomCode = ""
        membersMap.clear()
        _roomMembers.value = emptyList()
        preferences.clearRoom()
    }

    fun updateMyAvatar(newConfig: AvatarConfig) {
        preferences.avatarConfig = newConfig
        _avatarConfig.value = newConfig
        if (activeRoomCode.isNotBlank()) {
            refreshSelfMember()
            mqttManager.broadcastPresenceNow()
        }
    }

    fun updateMyDisplayName(newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        preferences.displayName = clean
        if (activeRoomCode.isNotBlank()) {
            refreshSelfMember()
            mqttManager.broadcastPresenceNow()
        }
    }

    fun startLocationSharing(): Boolean {
        val started = locationSharingManager.startSharing()
        if (started) {
            preferences.locationSharingEnabled = true
            refreshSelfMember()
            mqttManager.broadcastPresenceNow()
        }
        return started
    }

    fun stopLocationSharing(clearPreference: Boolean = true) {
        locationSharingManager.stopSharing()
        if (clearPreference) {
            preferences.locationSharingEnabled = false
        }
        if (activeRoomCode.isNotBlank()) {
            refreshSelfMember()
            mqttManager.broadcastPresenceNow()
        }
    }

    private fun buildMyPresenceJson(online: Boolean): JSONObject {
        val sharing = online && locationSharingManager.isSharing.value
        val loc = if (sharing) locationSharingManager.currentLocation.value else null
        val validLoc = loc?.takeIf { it.latitude.isFinite() && it.longitude.isFinite() }
        return JSONObject().apply {
            put("kind", "PRESENCE")
            put("deviceId", preferences.deviceId)
            put("displayName", preferences.displayName.ifBlank { "Moi" })
            put("avatar", _avatarConfig.value.toJson())
            put("online", online)
            put("lastSeen", System.currentTimeMillis())
            put("isLocationSharing", sharing && validLoc != null)
            if (sharing && validLoc != null) {
                val safeAcc = validLoc.accuracyMeters.toDouble().takeIf { it.isFinite() } ?: 0.0
                put(
                    "location",
                    JSONObject().apply {
                        put("lat", validLoc.latitude)
                        put("lng", validLoc.longitude)
                        put("acc", safeAcc)
                        put("updatedAt", validLoc.updatedAt)
                    }
                )
            }
        }
    }

    private fun handleIncomingPresence(incoming: IncomingPresence) {
        val now = System.currentTimeMillis()
        val isMe = incoming.deviceId == preferences.deviceId
        if (isMe) {
            refreshSelfMember()
            return
        }

        // Guard against very old stale retained packets (> 10 min old) on initial room join
        val effectivelyOnline = incoming.isOnline && (now - incoming.lastSeen) < STALE_RETAINED_MS
        val member = RoomMember(
            deviceId = incoming.deviceId,
            displayName = incoming.displayName,
            avatar = incoming.avatar,
            isOnline = effectivelyOnline,
            lastSeen = incoming.lastSeen,
            localReceivedAt = now,
            location = if (effectivelyOnline && incoming.isLocationSharing) incoming.location else null,
            isLocationSharing = effectivelyOnline && incoming.isLocationSharing && incoming.location != null,
            isMe = false
        )
        membersMap[incoming.deviceId] = member
        emitSortedMembers()
    }

    private fun refreshSelfMember() {
        val myId = preferences.deviceId
        val isConnected = mqttManager.status.value == ConnectionStatus.CONNECTED
        val sharing = locationSharingManager.isSharing.value
        val loc = if (sharing) locationSharingManager.currentLocation.value else null
        val now = System.currentTimeMillis()
        membersMap[myId] = RoomMember(
            deviceId = myId,
            displayName = preferences.displayName.ifBlank { "Moi" },
            avatar = _avatarConfig.value,
            isOnline = isConnected,
            lastSeen = now,
            localReceivedAt = now,
            location = loc,
            isLocationSharing = sharing && loc != null,
            isMe = true
        )
        emitSortedMembers()
    }

    private fun pruneStaleOnlinePeers() {
        if (activeRoomCode.isBlank()) return
        val now = System.currentTimeMillis()
        var changed = false
        membersMap.forEach { (id, member) ->
            if (!member.isMe && member.isOnline && (now - member.localReceivedAt) > PEER_OFFLINE_TIMEOUT_MS) {
                membersMap[id] = member.copy(
                    isOnline = false,
                    isLocationSharing = false,
                    location = null
                )
                changed = true
            }
        }
        if (changed) {
            emitSortedMembers()
        }
    }

    private fun emitSortedMembers() {
        val sorted = membersMap.values.sortedWith(
            compareByDescending<RoomMember> { it.isOnline }
                .thenByDescending { it.isMe }
                .thenByDescending { it.isLocationSharing }
                .thenBy { it.displayName.lowercase() }
        )
        _roomMembers.value = sorted
    }

    suspend fun sendTextMessage(roomCode: String, text: String): Boolean {
        val cleanText = text.trim()
        if (cleanText.isBlank()) return false
        val normalized = RoomCrypto.normalizeRoomCode(roomCode)
        val senderName = preferences.displayName.ifBlank { "Moi" }
        val messageId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        val msg = SenaMessage(
            id = messageId,
            senderId = preferences.deviceId,
            senderName = senderName,
            type = MessageType.TEXT,
            text = cleanText,
            timestamp = now,
            isFromMe = true
        )
        repository.addMessage(normalized, msg)
        return mqttManager.publishText(normalized, messageId, senderName, cleanText, now)
    }

    suspend fun sendLocationMessage(
        roomCode: String,
        latitude: Double,
        longitude: Double,
        label: String = "Position partagée"
    ): Boolean {
        val normalized = RoomCrypto.normalizeRoomCode(roomCode)
        val senderName = preferences.displayName.ifBlank { "Moi" }
        val messageId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val cleanLabel = label.trim().ifBlank { "Position partagée" }

        val msg = SenaMessage(
            id = messageId,
            senderId = preferences.deviceId,
            senderName = senderName,
            type = MessageType.LOCATION,
            text = cleanLabel,
            latitude = latitude,
            longitude = longitude,
            locationLabel = cleanLabel,
            timestamp = now,
            isFromMe = true
        )
        repository.addMessage(normalized, msg)
        return mqttManager.publishLocationMessage(
            roomCode = normalized,
            messageId = messageId,
            senderName = senderName,
            latitude = latitude,
            longitude = longitude,
            label = cleanLabel,
            timestamp = now
        )
    }

    suspend fun sendDrawingMessage(roomCode: String, caption: String, imageBytes: ByteArray): Boolean {
        val normalized = RoomCrypto.normalizeRoomCode(roomCode)
        val senderName = preferences.displayName.ifBlank { "Moi" }
        val messageId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val localPath = repository.saveDrawingBytes(messageId, imageBytes)

        val msg = SenaMessage(
            id = messageId,
            senderId = preferences.deviceId,
            senderName = senderName,
            type = MessageType.DRAWING,
            text = caption.trim(),
            imagePath = localPath,
            timestamp = now,
            isFromMe = true
        )
        repository.addMessage(normalized, msg)
        return mqttManager.publishDrawing(normalized, messageId, senderName, caption.trim(), imageBytes, now)
    }

    suspend fun sendPhotoMessage(roomCode: String, caption: String, photoBytes: ByteArray): Boolean {
        val normalized = RoomCrypto.normalizeRoomCode(roomCode)
        val senderName = preferences.displayName.ifBlank { "Moi" }
        val messageId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val localPath = repository.saveDrawingBytes(messageId, photoBytes)

        val msg = SenaMessage(
            id = messageId,
            senderId = preferences.deviceId,
            senderName = senderName,
            type = MessageType.PHOTO,
            text = caption.trim(),
            imagePath = localPath,
            timestamp = now,
            isFromMe = true
        )
        repository.addMessage(normalized, msg)
        _uploadState.value = UploadProgressState("Envoi de la photo...", 0f)
        return try {
            mqttManager.publishChunkedMedia(
                roomCode = normalized,
                messageId = messageId,
                senderName = senderName,
                type = MessageType.PHOTO,
                caption = caption.trim(),
                mediaBytes = photoBytes,
                timestamp = now,
                onProgress = { p -> _uploadState.value = UploadProgressState("Envoi de la photo...", p) }
            )
        } finally {
            _uploadState.value = null
        }
    }

    suspend fun sendVideoMessage(
        roomCode: String,
        caption: String,
        videoBytes: ByteArray,
        thumbBytes: ByteArray?,
        durationSec: Int
    ): Boolean {
        val normalized = RoomCrypto.normalizeRoomCode(roomCode)
        val senderName = preferences.displayName.ifBlank { "Moi" }
        val messageId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val videoPath = repository.saveVideoBytes(messageId, videoBytes)
        val thumbPath = thumbBytes?.let { repository.saveDrawingBytes("${messageId}_thumb", it) }

        val msg = SenaMessage(
            id = messageId,
            senderId = preferences.deviceId,
            senderName = senderName,
            type = MessageType.VIDEO,
            text = caption.trim(),
            imagePath = thumbPath,
            mediaPath = videoPath,
            durationSec = durationSec,
            timestamp = now,
            isFromMe = true
        )
        repository.addMessage(normalized, msg)
        _uploadState.value = UploadProgressState("Envoi de la vidéo...", 0f)
        return try {
            mqttManager.publishChunkedMedia(
                roomCode = normalized,
                messageId = messageId,
                senderName = senderName,
                type = MessageType.VIDEO,
                caption = caption.trim(),
                mediaBytes = videoBytes,
                thumbBytes = thumbBytes,
                durationSec = durationSec,
                timestamp = now,
                onProgress = { p -> _uploadState.value = UploadProgressState("Envoi de la vidéo...", p) }
            )
        } finally {
            _uploadState.value = null
        }
    }

    companion object {
        private const val PEER_OFFLINE_TIMEOUT_MS = 90_000L
        private const val STALE_RETAINED_MS = 10 * 60 * 1000L
    }
}
