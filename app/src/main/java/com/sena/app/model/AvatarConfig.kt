package com.sena.app.model

import org.json.JSONObject
import kotlin.random.Random

enum class AvatarMode {
    CHARACTER,
    MASCOT
}

data class AvatarConfig(
    val mode: AvatarMode = AvatarMode.CHARACTER,
    val bgColorIndex: Int = 0,
    val skinColorIndex: Int = 1,
    val hairStyleIndex: Int = 1,
    val hairColorIndex: Int = 0,
    val shirtColorIndex: Int = 0,
    val eyeStyleIndex: Int = 0,
    val mouthStyleIndex: Int = 0,
    val accessoryIndex: Int = 0,
    val mascotEmoji: String = "🦊",
    val moodEmoji: String = "",
    val statusText: String = ""
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("mode", mode.name)
            put("bg", bgColorIndex)
            put("skin", skinColorIndex)
            put("hair", hairStyleIndex)
            put("hairColor", hairColorIndex)
            put("shirt", shirtColorIndex)
            put("eyes", eyeStyleIndex)
            put("mouth", mouthStyleIndex)
            put("acc", accessoryIndex)
            put("mascot", mascotEmoji)
            put("mood", moodEmoji)
            put("status", statusText)
        }
    }

    fun toJsonString(): String = toJson().toString()

    companion object {
        val BG_COLORS = listOf(
            0xFF6B5CE7.toInt(), // Violet Sena
            0xFFFF6584.toInt(), // Rose Corail
            0xFF26A69A.toInt(), // Turquoise
            0xFF2979FF.toInt(), // Bleu Azur
            0xFFFF9800.toInt(), // Orange Soleil
            0xFF43A047.toInt(), // Vert Menthe
            0xFFAB47BC.toInt(), // Pourpre
            0xFFEC407A.toInt(), // Framboise
            0xFF00ACC1.toInt(), // Cyan
            0xFF3949AB.toInt(), // Indigo
            0xFF5C6BC0.toInt(), // Lavande
            0xFF2E2C3E.toInt()  // Nuit
        )

        val SKIN_COLORS = listOf(
            0xFFFFE0C8.toInt(), // Clair pêche
            0xFFF5CBA7.toInt(), // Beige doré
            0xFFE0AC69.toInt(), // Halé
            0xFFC68642.toInt(), // Caramel
            0xFF8D5524.toInt(), // Brun chaud
            0xFF5C3A21.toInt(), // Ébène
            0xFFFFD1DC.toInt(), // Pastel rose
            0xFFC8E6FF.toInt()  // Pastel ciel
        )

        val HAIR_COLORS = listOf(
            0xFF1F1D2B.toInt(), // Noir
            0xFF4E342E.toInt(), // Brun foncé
            0xFF8D5524.toInt(), // Châtain
            0xFFE6B655.toInt(), // Blond doré
            0xFFD84315.toInt(), // Roux
            0xFFEC407A.toInt(), // Rose pop
            0xFF7E57C2.toInt(), // Violet
            0xFF29B6F6.toInt(), // Bleu électrique
            0xFFE0E0E0.toInt()  // Argent
        )

        val SHIRT_COLORS = listOf(
            0xFFFF6584.toInt(),
            0xFF6B5CE7.toInt(),
            0xFF26A69A.toInt(),
            0xFFFFB300.toInt(),
            0xFF2979FF.toInt(),
            0xFF43A047.toInt(),
            0xFF37474F.toInt(),
            0xFFFFFFFF.toInt()
        )

        val HAIR_STYLE_LABELS = listOf(
            "Chauve",
            "Court",
            "Long",
            "Bouclé",
            "Chignon",
            "Ébouriffé",
            "Carré",
            "Mèche"
        )

        val EYE_STYLE_LABELS = listOf(
            "Classique",
            "Joyeux",
            "Clin d'œil",
            "Étoiles",
            "Serein"
        )

        val MOUTH_STYLE_LABELS = listOf(
            "Sourire",
            "Grand rire",
            "Mignon",
            "Surpris",
            "Calme"
        )

        val ACCESSORY_LABELS = listOf(
            "Aucun",
            "Lunettes",
            "Soleil",
            "Casquette",
            "Couronne",
            "Casque audio",
            "Cœur"
        )

        val MASCOT_EMOJIS = listOf(
            "🦊", "🐱", "🐶", "🐼", "🐨", "🦁",
            "🐯", "🐸", "🐙", "🦋", "🦄", "🐧",
            "🐝", "🦖", "👻", "🤖", "👽", "🌸",
            "🌙", "⭐", "🔥", "💎", "🎧", "🚀"
        )

        val MOOD_EMOJIS = listOf(
            "", "👋", "❤️", "😊", "☕", "🎧",
            "🏠", "🚗", "🚶", "🍽️", "🎉", "💼",
            "🎮", "🌙", "😴", "🔥"
        )

        fun fromJson(obj: JSONObject?): AvatarConfig {
            if (obj == null) return AvatarConfig()
            val mode = runCatching {
                AvatarMode.valueOf(obj.optString("mode", AvatarMode.CHARACTER.name))
            }.getOrDefault(AvatarMode.CHARACTER)
            return AvatarConfig(
                mode = mode,
                bgColorIndex = obj.optInt("bg", 0).coerceIn(0, BG_COLORS.lastIndex),
                skinColorIndex = obj.optInt("skin", 1).coerceIn(0, SKIN_COLORS.lastIndex),
                hairStyleIndex = obj.optInt("hair", 1).coerceIn(0, HAIR_STYLE_LABELS.lastIndex),
                hairColorIndex = obj.optInt("hairColor", 0).coerceIn(0, HAIR_COLORS.lastIndex),
                shirtColorIndex = obj.optInt("shirt", 0).coerceIn(0, SHIRT_COLORS.lastIndex),
                eyeStyleIndex = obj.optInt("eyes", 0).coerceIn(0, EYE_STYLE_LABELS.lastIndex),
                mouthStyleIndex = obj.optInt("mouth", 0).coerceIn(0, MOUTH_STYLE_LABELS.lastIndex),
                accessoryIndex = obj.optInt("acc", 0).coerceIn(0, ACCESSORY_LABELS.lastIndex),
                mascotEmoji = obj.optString("mascot", "🦊").ifBlank { "🦊" },
                moodEmoji = obj.optString("mood", ""),
                statusText = obj.optString("status", "").take(32)
            )
        }

        fun fromJsonString(raw: String?): AvatarConfig {
            if (raw.isNullOrBlank()) return AvatarConfig()
            return runCatching { fromJson(JSONObject(raw)) }.getOrDefault(AvatarConfig())
        }

        fun defaultForSeed(seed: String): AvatarConfig {
            val hash = seed.hashCode().let { if (it == Int.MIN_VALUE) 0 else kotlin.math.abs(it) }
            return AvatarConfig(
                mode = AvatarMode.CHARACTER,
                bgColorIndex = hash % BG_COLORS.size,
                skinColorIndex = (hash / 3) % 6,
                hairStyleIndex = 1 + ((hash / 7) % (HAIR_STYLE_LABELS.size - 1)),
                hairColorIndex = (hash / 11) % 6,
                shirtColorIndex = (hash / 13) % SHIRT_COLORS.size,
                eyeStyleIndex = (hash / 17) % EYE_STYLE_LABELS.size,
                mouthStyleIndex = (hash / 19) % 3,
                accessoryIndex = 0
            )
        }

        fun random(currentMode: AvatarMode? = null): AvatarConfig {
            val mode = currentMode ?: if (Random.nextFloat() < 0.78f) AvatarMode.CHARACTER else AvatarMode.MASCOT
            return AvatarConfig(
                mode = mode,
                bgColorIndex = Random.nextInt(BG_COLORS.size),
                skinColorIndex = Random.nextInt(6),
                hairStyleIndex = Random.nextInt(HAIR_STYLE_LABELS.size),
                hairColorIndex = Random.nextInt(HAIR_COLORS.size),
                shirtColorIndex = Random.nextInt(SHIRT_COLORS.size),
                eyeStyleIndex = Random.nextInt(EYE_STYLE_LABELS.size),
                mouthStyleIndex = Random.nextInt(MOUTH_STYLE_LABELS.size),
                accessoryIndex = if (Random.nextFloat() < 0.45f) 0 else Random.nextInt(1, ACCESSORY_LABELS.size),
                mascotEmoji = MASCOT_EMOJIS.random(),
                moodEmoji = if (Random.nextFloat() < 0.5f) "" else MOOD_EMOJIS.drop(1).random(),
                statusText = ""
            )
        }
    }
}
