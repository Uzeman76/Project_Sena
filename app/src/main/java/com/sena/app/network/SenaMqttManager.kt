package com.sena.app.network

import android.util.Base64
import com.sena.app.crypto.RoomCrypto
import com.sena.app.model.ConnectionStatus
import com.sena.app.model.MessageType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

data class IncomingPayload(
    val id: String,
    val senderId: String,
    val senderName: String,
    val type: MessageType,
    val text: String,
    val imageBase64: String? = null,
    val mediaBytes: ByteArray? = null,
    val durationSec: Int = 0,
    val timestamp: Long
)

private class PendingMediaTransfer(
    val totalChunks: Int,
    var meta: IncomingPayload? = null,
    val chunks: ConcurrentHashMap<Int, ByteArray> = ConcurrentHashMap(),
    val createdAt: Long = System.currentTimeMillis()
)

class SenaMqttManager(
    private val deviceId: String,
    private val onPayloadReceived: (roomCode: String, payload: IncomingPayload) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val brokers = listOf(
        "ssl://broker.emqx.io:8883",
        "ssl://broker.hivemq.com:8883"
    )

    private val _status = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _activeBroker = MutableStateFlow("")
    val activeBroker: StateFlow<String> = _activeBroker.asStateFlow()

    private val pendingTransfers = ConcurrentHashMap<String, PendingMediaTransfer>()

    @Volatile
    private var client: MqttClient? = null

    @Volatile
    private var currentRoomCode: String? = null

    private var connectJob: Job? = null

    fun connect(roomCode: String) {
        val normalized = RoomCrypto.normalizeRoomCode(roomCode)
        if (normalized.isBlank()) return
        if (currentRoomCode == normalized && client?.isConnected == true) {
            _status.value = ConnectionStatus.CONNECTED
            return
        }

        disconnect()
        currentRoomCode = normalized
        val topic = RoomCrypto.deriveTopic(normalized)

        connectJob = scope.launch {
            var brokerIndex = 0
            while (isActive && currentRoomCode == normalized) {
                val brokerUrl = brokers[brokerIndex % brokers.size]
                _status.value = if (brokerIndex == 0) ConnectionStatus.CONNECTING else ConnectionStatus.RECONNECTING
                val connected = tryConnectToBroker(brokerUrl, normalized, topic)
                if (connected) {
                    _activeBroker.value = brokerUrl
                    _status.value = ConnectionStatus.CONNECTED
                    return@launch
                }
                brokerIndex++
                delay(3000L)
            }
        }
    }

    private fun tryConnectToBroker(brokerUrl: String, roomCode: String, topic: String): Boolean {
        return try {
            val clientId = "sena_${deviceId}_${RoomCrypto.roomHash(roomCode).take(6)}"
            val mqttClient = MqttClient(brokerUrl, clientId, MemoryPersistence())

            mqttClient.setCallback(object : MqttCallbackExtended {
                override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                    _status.value = ConnectionStatus.CONNECTED
                    runCatching { mqttClient.subscribe(topic, 1) }
                }

                override fun connectionLost(cause: Throwable?) {
                    if (currentRoomCode == roomCode) {
                        _status.value = ConnectionStatus.RECONNECTING
                    }
                }

                override fun messageArrived(msgTopic: String?, message: MqttMessage?) {
                    val bytes = message?.payload ?: return
                    val decrypted = RoomCrypto.decrypt(bytes, roomCode) ?: return
                    handleDecryptedMessage(roomCode, decrypted)
                }

                override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
            })

            val options = MqttConnectOptions().apply {
                isCleanSession = true
                isAutomaticReconnect = true
                connectionTimeout = 12
                keepAliveInterval = 25
                maxInflight = 100
            }

            mqttClient.connect(options)
            mqttClient.subscribe(topic, 1)
            client = mqttClient
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun publishText(
        roomCode: String,
        messageId: String,
        senderName: String,
        text: String,
        timestamp: Long
    ): Boolean {
        val json = JSONObject().apply {
            put("id", messageId)
            put("senderId", deviceId)
            put("senderName", senderName)
            put("type", MessageType.TEXT.name)
            put("text", text)
            put("timestamp", timestamp)
        }
        return publishJson(roomCode, json)
    }

    suspend fun publishDrawing(
        roomCode: String,
        messageId: String,
        senderName: String,
        caption: String,
        imageBytes: ByteArray,
        timestamp: Long
    ): Boolean {
        val base64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP)
        val json = JSONObject().apply {
            put("id", messageId)
            put("senderId", deviceId)
            put("senderName", senderName)
            put("type", MessageType.DRAWING.name)
            put("text", caption)
            put("imageBase64", base64)
            put("timestamp", timestamp)
        }
        return publishJson(roomCode, json)
    }

    suspend fun publishChunkedMedia(
        roomCode: String,
        messageId: String,
        senderName: String,
        type: MessageType,
        caption: String,
        mediaBytes: ByteArray,
        thumbBytes: ByteArray? = null,
        durationSec: Int = 0,
        timestamp: Long,
        onProgress: (Float) -> Unit = {}
    ): Boolean = withContext(Dispatchers.IO) {
        val chunkSize = 48 * 1024 // 48 KB raw -> ~64 KB base64 per encrypted packet
        val totalChunks = ((mediaBytes.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)

        // 1) Send metadata packet
        val metaJson = JSONObject().apply {
            put("kind", "MEDIA_META")
            put("id", messageId)
            put("senderId", deviceId)
            put("senderName", senderName)
            put("type", type.name)
            put("text", caption)
            put("totalChunks", totalChunks)
            put("durationSec", durationSec)
            put("timestamp", timestamp)
            if (thumbBytes != null) {
                put("imageBase64", Base64.encodeToString(thumbBytes, Base64.NO_WRAP))
            }
        }
        if (!publishJson(roomCode, metaJson)) return@withContext false

        // 2) Send each chunk with gentle pacing
        for (index in 0 until totalChunks) {
            val start = index * chunkSize
            val end = minOf(start + chunkSize, mediaBytes.size)
            val slice = mediaBytes.copyOfRange(start, end)
            val chunkJson = JSONObject().apply {
                put("kind", "MEDIA_CHUNK")
                put("id", messageId)
                put("senderId", deviceId)
                put("index", index)
                put("totalChunks", totalChunks)
                put("data", Base64.encodeToString(slice, Base64.NO_WRAP))
            }
            if (!publishJson(roomCode, chunkJson)) return@withContext false
            onProgress((index + 1).toFloat() / totalChunks.toFloat())
            if (totalChunks > 1) {
                delay(30L)
            }
        }
        true
    }

    private suspend fun publishJson(roomCode: String, json: JSONObject): Boolean = withContext(Dispatchers.IO) {
        val c = client ?: return@withContext false
        if (!c.isConnected) return@withContext false
        return@withContext try {
            val encrypted = RoomCrypto.encrypt(json.toString(), roomCode)
            val mqttMsg = MqttMessage(encrypted).apply {
                qos = 1
                isRetained = false
            }
            c.publish(RoomCrypto.deriveTopic(roomCode), mqttMsg)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        connectJob = null
        currentRoomCode = null
        pendingTransfers.clear()
        val old = client
        client = null
        scope.launch {
            runCatching {
                if (old?.isConnected == true) old.disconnect()
                old?.close()
            }
        }
        _status.value = ConnectionStatus.DISCONNECTED
    }

    private fun handleDecryptedMessage(roomCode: String, jsonText: String) {
        try {
            val obj = JSONObject(jsonText)
            val kind = obj.optString("kind", "")

            if (kind == "MEDIA_META") {
                val senderId = obj.optString("senderId", "")
                if (senderId == deviceId) return // Already stored locally by sender
                val id = obj.getString("id")
                val totalChunks = obj.optInt("totalChunks", 1).coerceAtLeast(1)
                val type = runCatching {
                    MessageType.valueOf(obj.optString("type", MessageType.PHOTO.name))
                }.getOrDefault(MessageType.PHOTO)

                val metaPayload = IncomingPayload(
                    id = id,
                    senderId = senderId,
                    senderName = obj.optString("senderName", "Ami"),
                    type = type,
                    text = obj.optString("text", ""),
                    imageBase64 = obj.optString("imageBase64", "").takeIf { it.isNotBlank() },
                    durationSec = obj.optInt("durationSec", 0),
                    timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                )

                val transfer = pendingTransfers.computeIfAbsent(id) { PendingMediaTransfer(totalChunks) }
                transfer.meta = metaPayload
                tryCompleteTransfer(roomCode, id, transfer)
                pruneStaleTransfers()
                return
            }

            if (kind == "MEDIA_CHUNK") {
                val senderId = obj.optString("senderId", "")
                if (senderId == deviceId) return
                val id = obj.getString("id")
                val index = obj.getInt("index")
                val totalChunks = obj.optInt("totalChunks", 1).coerceAtLeast(1)
                val data = Base64.decode(obj.getString("data"), Base64.DEFAULT)

                val transfer = pendingTransfers.computeIfAbsent(id) { PendingMediaTransfer(totalChunks) }
                transfer.chunks[index] = data
                tryCompleteTransfer(roomCode, id, transfer)
                return
            }

            // Standard single-packet message (TEXT or DRAWING)
            parseSinglePayload(obj)?.let { parsed ->
                onPayloadReceived(roomCode, parsed)
            }
        } catch (_: Exception) {
            // Ignore malformed packets
        }
    }

    private fun tryCompleteTransfer(roomCode: String, id: String, transfer: PendingMediaTransfer) {
        val meta = transfer.meta ?: return
        if (transfer.chunks.size < transfer.totalChunks) return
        if (pendingTransfers.remove(id) == null) return

        val out = ByteArrayOutputStream()
        for (i in 0 until transfer.totalChunks) {
            val chunk = transfer.chunks[i] ?: return
            out.write(chunk)
        }
        onPayloadReceived(roomCode, meta.copy(mediaBytes = out.toByteArray()))
    }

    private fun pruneStaleTransfers() {
        val cutoff = System.currentTimeMillis() - 5 * 60 * 1000L
        pendingTransfers.entries.removeIf { it.value.createdAt < cutoff }
    }

    private fun parseSinglePayload(obj: JSONObject): IncomingPayload? {
        return try {
            val type = runCatching {
                MessageType.valueOf(obj.optString("type", MessageType.TEXT.name))
            }.getOrDefault(MessageType.TEXT)
            IncomingPayload(
                id = obj.getString("id"),
                senderId = obj.optString("senderId", ""),
                senderName = obj.optString("senderName", "Ami"),
                type = type,
                text = obj.optString("text", ""),
                imageBase64 = obj.optString("imageBase64", "").takeIf { it.isNotBlank() },
                timestamp = obj.optLong("timestamp", System.currentTimeMillis())
            )
        } catch (_: Exception) {
            null
        }
    }
}
