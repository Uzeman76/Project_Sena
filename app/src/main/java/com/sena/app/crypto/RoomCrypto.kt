package com.sena.app.crypto

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object RoomCrypto {
    private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128

    fun normalizeRoomCode(raw: String): String {
        return raw.trim()
            .uppercase()
            .replace(Regex("\\s+"), "-")
    }

    fun generateRoomCode(length: Int = 6): String {
        val random = SecureRandom()
        return buildString(length) {
            repeat(length) {
                append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)])
            }
        }
    }

    fun roomHash(roomCode: String): String {
        val normalized = normalizeRoomCode(roomCode)
        val digest = sha256("sena:v1:topic:$normalized")
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun deriveTopic(roomCode: String): String {
        return "sena/v1/r/${roomHash(roomCode)}/msg"
    }

    fun derivePresenceTopic(roomCode: String, deviceId: String): String {
        return "sena/v1/r/${roomHash(roomCode)}/presence/$deviceId"
    }

    fun derivePresenceWildcardTopic(roomCode: String): String {
        return "sena/v1/r/${roomHash(roomCode)}/presence/+"
    }

    fun encrypt(plainText: String, roomCode: String): ByteArray {
        val keyBytes = deriveKey(roomCode)
        val iv = ByteArray(GCM_IV_LENGTH).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        return iv + encrypted
    }

    fun decrypt(payload: ByteArray, roomCode: String): String? {
        if (payload.size <= GCM_IV_LENGTH) return null
        return try {
            val keyBytes = deriveKey(roomCode)
            val iv = payload.copyOfRange(0, GCM_IV_LENGTH)
            val cipherText = payload.copyOfRange(GCM_IV_LENGTH, payload.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = cipher.doFinal(cipherText)
            String(plain, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun deriveKey(roomCode: String): ByteArray {
        val normalized = normalizeRoomCode(roomCode)
        return sha256("sena:v1:aes-key:$normalized")
    }

    private fun sha256(input: String): ByteArray {
        return MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
    }
}
