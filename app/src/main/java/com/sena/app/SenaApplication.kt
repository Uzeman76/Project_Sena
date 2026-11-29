package com.sena.app

import android.app.Application
import com.sena.app.crypto.RoomCrypto
import com.sena.app.data.MessageRepository
import com.sena.app.data.SenaPreferences
import com.sena.app.model.MessageType
import com.sena.app.model.SenaMessage
import com.sena.app.network.SenaMqttManager
import com.sena.app.service.NotificationHelper
import com.sena.app.util.MediaProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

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

    private val _uploadState = MutableStateFlow<UploadProgressState?>(null)
    val uploadState: StateFlow<UploadProgressState?> = _uploadState.asStateFlow()

    @Volatile
    var isAppInForeground: Boolean = false

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)
        preferences = SenaPreferences(this)
        repository = MessageRepository(this)
        mqttManager = SenaMqttManager(
            deviceId = preferences.deviceId,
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

                    MessageType.TEXT -> Unit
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
                    timestamp = payload.timestamp,
                    isFromMe = isFromMe
                )
                val added = repository.addMessage(roomCode, message)
                if (added && !isFromMe && !isAppInForeground) {
                    NotificationHelper.showIncomingMessageNotification(this, message)
                }
            }
        )
    }

    fun connectToRoom(roomCode: String) {
        val normalized = RoomCrypto.normalizeRoomCode(roomCode)
        if (normalized.isBlank()) return
        preferences.roomCode = normalized
        repository.loadRoom(normalized)
        mqttManager.connect(normalized)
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
}
