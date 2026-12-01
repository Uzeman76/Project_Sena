package com.sena.app.data

import android.content.Context
import android.util.Base64
import com.sena.app.crypto.RoomCrypto
import com.sena.app.model.MessageType
import com.sena.app.model.SenaMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class MessageRepository(private val context: Context) {
    private val roomsDir = File(context.filesDir, "rooms").apply { mkdirs() }
    private val drawingsDir = File(context.filesDir, "drawings").apply { mkdirs() }

    private val lock = Any()
    private var currentRoomHash: String? = null
    private val _messages = MutableStateFlow<List<SenaMessage>>(emptyList())
    val messages: StateFlow<List<SenaMessage>> = _messages.asStateFlow()

    fun loadRoom(roomCode: String) {
        synchronized(lock) {
            val hash = RoomCrypto.roomHash(roomCode)
            currentRoomHash = hash
            val file = File(roomsDir, "$hash.json")
            if (!file.exists()) {
                _messages.value = emptyList()
                return
            }
            val list = mutableListOf<SenaMessage>()
            try {
                val arr = JSONArray(file.readText())
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val type = runCatching {
                        MessageType.valueOf(obj.optString("type", MessageType.TEXT.name))
                    }.getOrDefault(MessageType.TEXT)
                    val imgPath = obj.optString("imagePath", "").takeIf { it.isNotBlank() }
                    val mediaPath = obj.optString("mediaPath", "").takeIf { it.isNotBlank() }
                    val lat = if (obj.has("latitude") && !obj.isNull("latitude")) obj.optDouble("latitude") else null
                    val lng = if (obj.has("longitude") && !obj.isNull("longitude")) obj.optDouble("longitude") else null
                    val locLabel = obj.optString("locationLabel", "").takeIf { it.isNotBlank() }
                    list.add(
                        SenaMessage(
                            id = obj.getString("id"),
                            senderId = obj.optString("senderId", ""),
                            senderName = obj.optString("senderName", "Inconnu"),
                            type = type,
                            text = obj.optString("text", ""),
                            imagePath = imgPath,
                            mediaPath = mediaPath,
                            durationSec = obj.optInt("durationSec", 0),
                            latitude = lat?.takeIf { !it.isNaN() },
                            longitude = lng?.takeIf { !it.isNaN() },
                            locationLabel = locLabel,
                            timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                            isFromMe = obj.optBoolean("isFromMe", false)
                        )
                    )
                }
            } catch (_: Exception) {
                // Ignore corrupted file
            }
            _messages.value = list.sortedBy { it.timestamp }
        }
    }

    fun addMessage(roomCode: String, message: SenaMessage): Boolean {
        synchronized(lock) {
            val hash = RoomCrypto.roomHash(roomCode)
            if (currentRoomHash != hash) {
                loadRoom(roomCode)
            }
            val current = _messages.value
            if (current.any { it.id == message.id }) {
                return false
            }
            val updated = (current + message).sortedBy { it.timestamp }
            _messages.value = updated
            persistLocked(hash, updated)
            return true
        }
    }

    fun saveDrawingBytes(messageId: String, bytes: ByteArray): String {
        val file = File(drawingsDir, "$messageId.jpg")
        file.writeBytes(bytes)
        return file.absolutePath
    }

    fun saveVideoBytes(messageId: String, bytes: ByteArray): String {
        val file = File(drawingsDir, "$messageId.mp4")
        file.writeBytes(bytes)
        return file.absolutePath
    }

    fun saveDrawingBase64(messageId: String, base64: String): String? {
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            saveDrawingBytes(messageId, bytes)
        } catch (_: Exception) {
            null
        }
    }

    fun clearRoomHistory(roomCode: String) {
        synchronized(lock) {
            val hash = RoomCrypto.roomHash(roomCode)
            if (currentRoomHash == hash) {
                _messages.value.forEach { msg ->
                    msg.imagePath?.let { path -> runCatching { File(path).delete() } }
                    msg.mediaPath?.let { path -> runCatching { File(path).delete() } }
                }
                _messages.value = emptyList()
            }
            runCatching { File(roomsDir, "$hash.json").delete() }
        }
    }

    private fun persistLocked(hash: String, messages: List<SenaMessage>) {
        val arr = JSONArray()
        messages.forEach { msg ->
            arr.put(
                JSONObject().apply {
                    put("id", msg.id)
                    put("senderId", msg.senderId)
                    put("senderName", msg.senderName)
                    put("type", msg.type.name)
                    put("text", msg.text)
                    put("imagePath", msg.imagePath ?: "")
                    put("mediaPath", msg.mediaPath ?: "")
                    put("durationSec", msg.durationSec)
                    if (msg.latitude != null) put("latitude", msg.latitude)
                    if (msg.longitude != null) put("longitude", msg.longitude)
                    if (!msg.locationLabel.isNullOrBlank()) put("locationLabel", msg.locationLabel)
                    put("timestamp", msg.timestamp)
                    put("isFromMe", msg.isFromMe)
                }
            )
        }
        File(roomsDir, "$hash.json").writeText(arr.toString())
    }
}
