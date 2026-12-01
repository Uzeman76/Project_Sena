package com.sena.app.data

import android.content.Context
import com.sena.app.model.AvatarConfig
import com.sena.app.model.ThemeMode
import java.util.UUID

class SenaPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("sena_prefs", Context.MODE_PRIVATE)

    val deviceId: String
        get() {
            var id = prefs.getString(KEY_DEVICE_ID, null)
            if (id.isNullOrBlank()) {
                id = UUID.randomUUID().toString().replace("-", "").take(16)
                prefs.edit().putString(KEY_DEVICE_ID, id).apply()
            }
            return id
        }

    var displayName: String
        get() = prefs.getString(KEY_DISPLAY_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DISPLAY_NAME, value.trim()).apply()

    var roomCode: String
        get() = prefs.getString(KEY_ROOM_CODE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ROOM_CODE, value.trim()).apply()

    var themeMode: ThemeMode
        get() {
            val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
            return runCatching { ThemeMode.valueOf(raw ?: ThemeMode.SYSTEM.name) }
                .getOrDefault(ThemeMode.SYSTEM)
        }
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.name).apply()

    var avatarConfig: AvatarConfig
        get() {
            val raw = prefs.getString(KEY_AVATAR_CONFIG, null)
            return if (raw.isNullOrBlank()) {
                AvatarConfig.defaultForSeed(deviceId)
            } else {
                AvatarConfig.fromJsonString(raw)
            }
        }
        set(value) = prefs.edit().putString(KEY_AVATAR_CONFIG, value.toJsonString()).apply()

    var locationSharingEnabled: Boolean
        get() = prefs.getBoolean(KEY_LOCATION_SHARING, false)
        set(value) = prefs.edit().putBoolean(KEY_LOCATION_SHARING, value).apply()

    fun clearRoom() {
        prefs.edit().remove(KEY_ROOM_CODE).apply()
    }

    companion object {
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_ROOM_CODE = "room_code"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_AVATAR_CONFIG = "avatar_config"
        private const val KEY_LOCATION_SHARING = "location_sharing"
    }
}
