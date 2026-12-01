package com.sena.app.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sena.app.model.AvatarConfig
import com.sena.app.model.AvatarMode
import kotlin.math.cos
import kotlin.math.sin

object AvatarRenderer {

    fun renderAvatarBitmap(config: AvatarConfig, sizePx: Int): Bitmap {
        val safeSize = sizePx.coerceAtLeast(32)
        val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawAvatarCircle(canvas, config, safeSize / 2f, safeSize / 2f, safeSize / 2f)
        return bitmap
    }

    fun renderMapMarkerBitmap(
        config: AvatarConfig,
        displayName: String,
        isOnline: Boolean,
        isSelected: Boolean,
        density: Float
    ): Bitmap {
        val d = density.coerceAtLeast(1f)
        val avatarDiameter = (if (isSelected) 60f else 52f) * d
        val avatarRadius = avatarDiameter / 2f
        val ringThickness = (if (isSelected) 4f else 3f) * d
        val topPadding = if (config.moodEmoji.isNotBlank()) 18f * d else 6f * d
        val sidePadding = 16f * d

        val safeName = displayName.trim().ifBlank { "Ami" }.let {
            if (it.length > 14) it.take(13) + "…" else it
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 11.5f * d
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val textWidth = textPaint.measureText(safeName)
        val pillWidth = (textWidth + 18f * d).coerceAtLeast(46f * d)
        val pillHeight = 20f * d
        val pointerHeight = 8f * d

        val contentWidth = maxOf(avatarDiameter + ringThickness * 2f + 16f * d, pillWidth + 8f * d)
        val totalWidth = (contentWidth + sidePadding * 2f).toInt()
        val circleCenterY = topPadding + avatarRadius + ringThickness
        val pillTop = circleCenterY + avatarRadius - 4f * d
        val pillBottom = pillTop + pillHeight
        val totalHeight = (pillBottom + pointerHeight + 4f * d).toInt()

        val bitmap = Bitmap.createBitmap(totalWidth, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = totalWidth / 2f

        // 1) Soft shadow under avatar circle
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(65, 16, 15, 28)
        }
        canvas.drawCircle(cx, circleCenterY + 3f * d, avatarRadius + ringThickness + 1.5f * d, shadowPaint)

        // 2) Outer highlight ring (selected or online pulse halo)
        val ringColor = when {
            isSelected -> 0xFF6B5CE7.toInt()
            isOnline -> 0xFF2ECC71.toInt()
            else -> 0xFF8E8AA6.toInt()
        }
        if (isSelected) {
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.argb(70, 107, 92, 231)
            }
            canvas.drawCircle(cx, circleCenterY, avatarRadius + ringThickness + 5f * d, glowPaint)
        }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ringColor
        }
        canvas.drawCircle(cx, circleCenterY, avatarRadius + ringThickness, ringPaint)

        // 3) Crisp white inner frame
        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
        }
        canvas.drawCircle(cx, circleCenterY, avatarRadius + 1.5f * d, whitePaint)

        // 4) Draw customizable avatar inside
        drawAvatarCircle(canvas, config, cx, circleCenterY, avatarRadius)

        // 5) Mood bubble perched at top-right if present
        if (config.moodEmoji.isNotBlank()) {
            val bubbleRadius = 12.5f * d
            val bx = cx + avatarRadius * 0.72f
            val by = circleCenterY - avatarRadius * 0.78f

            canvas.drawCircle(bx, by + 1.5f * d, bubbleRadius + 1f * d, shadowPaint)
            canvas.drawCircle(bx, by, bubbleRadius, whitePaint)

            val moodPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 13.5f * d
                textAlign = Paint.Align.CENTER
            }
            val fm = moodPaint.fontMetrics
            val emojiY = by - (fm.ascent + fm.descent) / 2f
            canvas.drawText(config.moodEmoji, bx, emojiY, moodPaint)
        }

        // 6) Name pill + downward pointer triangle anchored at bottom-center
        val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isSelected) 0xFF6B5CE7.toInt() else 0xEE1A1926.toInt()
        }
        val pillRect = RectF(cx - pillWidth / 2f, pillTop, cx + pillWidth / 2f, pillBottom)
        canvas.drawRoundRect(
            RectF(pillRect.left, pillRect.top + 2f * d, pillRect.right, pillRect.bottom + 2f * d),
            pillHeight / 2f,
            pillHeight / 2f,
            shadowPaint
        )
        canvas.drawRoundRect(pillRect, pillHeight / 2f, pillHeight / 2f, pillBgPaint)

        val pillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f * d
            color = AndroidColor.WHITE
        }
        canvas.drawRoundRect(pillRect, pillHeight / 2f, pillHeight / 2f, pillStrokePaint)

        // Pointer triangle right below pill
        val pointerPath = Path().apply {
            moveTo(cx - 6f * d, pillBottom - 0.5f * d)
            lineTo(cx + 6f * d, pillBottom - 0.5f * d)
            lineTo(cx, pillBottom + pointerHeight)
            close()
        }
        canvas.drawPath(pointerPath, pillBgPaint)

        // Draw display name inside pill
        val textFm = textPaint.fontMetrics
        val textY = pillRect.centerY() - (textFm.ascent + textFm.descent) / 2f
        canvas.drawText(safeName, cx, textY, textPaint)

        return bitmap
    }

    private fun drawAvatarCircle(
        canvas: Canvas,
        config: AvatarConfig,
        cx: Float,
        cy: Float,
        radius: Float
    ) {
        val bgBase = AvatarConfig.BG_COLORS[config.bgColorIndex.coerceIn(0, AvatarConfig.BG_COLORS.lastIndex)]
        val bgLight = lightenColor(bgBase, 0.22f)
        val bgDark = darkenColor(bgBase, 0.16f)

        canvas.save()
        val clipPath = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
        canvas.clipPath(clipPath)

        // Background gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - radius,
                cy - radius,
                cx + radius,
                cy + radius,
                bgLight,
                bgDark,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, radius, bgPaint)

        // Subtle decorative highlight arc
        val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(32, 255, 255, 255)
        }
        canvas.drawCircle(cx - radius * 0.35f, cy - radius * 0.45f, radius * 0.65f, glossPaint)

        if (config.mode == AvatarMode.MASCOT) {
            drawMascotAvatar(canvas, config, cx, cy, radius)
        } else {
            drawCharacterAvatar(canvas, config, cx, cy, radius)
        }

        canvas.restore()
    }

    private fun drawMascotAvatar(
        canvas: Canvas,
        config: AvatarConfig,
        cx: Float,
        cy: Float,
        radius: Float
    ) {
        val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = radius * 1.12f
            textAlign = Paint.Align.CENTER
        }
        val fm = emojiPaint.fontMetrics
        val y = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(config.mascotEmoji.ifBlank { "🦊" }, cx, y, emojiPaint)
    }

    private fun drawCharacterAvatar(
        canvas: Canvas,
        config: AvatarConfig,
        cx: Float,
        cy: Float,
        r: Float
    ) {
        val skinColor = AvatarConfig.SKIN_COLORS[config.skinColorIndex.coerceIn(0, AvatarConfig.SKIN_COLORS.lastIndex)]
        val skinShadow = darkenColor(skinColor, 0.12f)
        val hairColor = AvatarConfig.HAIR_COLORS[config.hairColorIndex.coerceIn(0, AvatarConfig.HAIR_COLORS.lastIndex)]
        val shirtColor = AvatarConfig.SHIRT_COLORS[config.shirtColorIndex.coerceIn(0, AvatarConfig.SHIRT_COLORS.lastIndex)]

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        val headCx = cx
        val headCy = cy - r * 0.04f
        val headRx = r * 0.46f
        val headRy = r * 0.50f

        // 1) Back hair layer (for long / bob / curly / bun styles)
        fillPaint.color = hairColor
        when (config.hairStyleIndex) {
            2 -> { // Long hair
                val backRect = RectF(
                    headCx - headRx * 1.24f,
                    headCy - headRy * 1.02f,
                    headCx + headRx * 1.24f,
                    cy + r * 0.96f
                )
                canvas.drawRoundRect(backRect, headRx * 0.85f, headRx * 0.85f, fillPaint)
            }
            3 -> { // Curly / afro puff
                val puffPositions = listOf(
                    -0.95f to -0.35f,
                    0.95f to -0.35f,
                    -0.82f to -0.82f,
                    0.82f to -0.82f,
                    0f to -1.02f,
                    -0.98f to 0.22f,
                    0.98f to 0.22f
                )
                puffPositions.forEach { (px, py) ->
                    canvas.drawCircle(headCx + headRx * px, headCy + headRy * py, r * 0.24f, fillPaint)
                }
            }
            4 -> { // Top bun
                canvas.drawCircle(headCx, headCy - headRy * 1.15f, r * 0.23f, fillPaint)
            }
            6 -> { // Bob / Carré
                val bobRect = RectF(
                    headCx - headRx * 1.22f,
                    headCy - headRy * 1.0f,
                    headCx + headRx * 1.22f,
                    headCy + headRy * 1.05f
                )
                canvas.drawRoundRect(bobRect, headRx * 0.72f, headRx * 0.72f, fillPaint)
            }
        }

        // 2) Shoulders / Shirt
        fillPaint.color = shirtColor
        val shirtRect = RectF(
            cx - r * 0.76f,
            cy + r * 0.48f,
            cx + r * 0.76f,
            cy + r * 1.35f
        )
        canvas.drawOval(shirtRect, fillPaint)

        // Subtle collar shadow
        fillPaint.color = darkenColor(shirtColor, 0.14f)
        canvas.drawOval(
            RectF(cx - r * 0.24f, cy + r * 0.42f, cx + r * 0.24f, cy + r * 0.64f),
            fillPaint
        )

        // 3) Neck
        fillPaint.color = skinShadow
        val neckRect = RectF(cx - r * 0.14f, cy + r * 0.30f, cx + r * 0.14f, cy + r * 0.58f)
        canvas.drawRoundRect(neckRect, r * 0.08f, r * 0.08f, fillPaint)

        // 4) Ears
        fillPaint.color = skinColor
        canvas.drawCircle(headCx - headRx * 0.96f, headCy + headRy * 0.06f, r * 0.11f, fillPaint)
        canvas.drawCircle(headCx + headRx * 0.96f, headCy + headRy * 0.06f, r * 0.11f, fillPaint)

        // 5) Head
        val headRect = RectF(headCx - headRx, headCy - headRy, headCx + headRx, headCy + headRy)
        canvas.drawOval(headRect, fillPaint)

        // Soft cheek blush
        fillPaint.color = AndroidColor.argb(46, 255, 92, 130)
        canvas.drawOval(
            RectF(
                headCx - headRx * 0.72f,
                headCy + headRy * 0.12f,
                headCx - headRx * 0.34f,
                headCy + headRy * 0.30f
            ),
            fillPaint
        )
        canvas.drawOval(
            RectF(
                headCx + headRx * 0.34f,
                headCy + headRy * 0.12f,
                headCx + headRx * 0.72f,
                headCy + headRy * 0.30f
            ),
            fillPaint
        )

        // 6) Eyes
        val eyeY = headCy - headRy * 0.04f
        val eyeOffsetX = headRx * 0.38f
        val darkInk = 0xFF1E1C2A.toInt()
        when (config.eyeStyleIndex) {
            0 -> { // Classic round with shine
                fillPaint.color = darkInk
                canvas.drawCircle(headCx - eyeOffsetX, eyeY, r * 0.068f, fillPaint)
                canvas.drawCircle(headCx + eyeOffsetX, eyeY, r * 0.068f, fillPaint)
                fillPaint.color = AndroidColor.WHITE
                canvas.drawCircle(headCx - eyeOffsetX - r * 0.02f, eyeY - r * 0.02f, r * 0.022f, fillPaint)
                canvas.drawCircle(headCx + eyeOffsetX - r * 0.02f, eyeY - r * 0.02f, r * 0.022f, fillPaint)
            }
            1 -> { // Happy ^ ^
                strokePaint.color = darkInk
                strokePaint.strokeWidth = r * 0.055f
                val leftArc = RectF(
                    headCx - eyeOffsetX - r * 0.09f,
                    eyeY - r * 0.06f,
                    headCx - eyeOffsetX + r * 0.09f,
                    eyeY + r * 0.09f
                )
                val rightArc = RectF(
                    headCx + eyeOffsetX - r * 0.09f,
                    eyeY - r * 0.06f,
                    headCx + eyeOffsetX + r * 0.09f,
                    eyeY + r * 0.09f
                )
                canvas.drawArc(leftArc, 200f, 140f, false, strokePaint)
                canvas.drawArc(rightArc, 200f, 140f, false, strokePaint)
            }
            2 -> { // Wink
                fillPaint.color = darkInk
                canvas.drawCircle(headCx - eyeOffsetX, eyeY, r * 0.068f, fillPaint)
                fillPaint.color = AndroidColor.WHITE
                canvas.drawCircle(headCx - eyeOffsetX - r * 0.02f, eyeY - r * 0.02f, r * 0.022f, fillPaint)
                strokePaint.color = darkInk
                strokePaint.strokeWidth = r * 0.055f
                val rightArc = RectF(
                    headCx + eyeOffsetX - r * 0.09f,
                    eyeY - r * 0.05f,
                    headCx + eyeOffsetX + r * 0.09f,
                    eyeY + r * 0.09f
                )
                canvas.drawArc(rightArc, 200f, 140f, false, strokePaint)
            }
            3 -> { // Star eyes
                fillPaint.color = 0xFFFFB300.toInt()
                drawStar(canvas, headCx - eyeOffsetX, eyeY, r * 0.095f, fillPaint)
                drawStar(canvas, headCx + eyeOffsetX, eyeY, r * 0.095f, fillPaint)
            }
            else -> { // Calm / serene
                strokePaint.color = darkInk
                strokePaint.strokeWidth = r * 0.05f
                canvas.drawLine(
                    headCx - eyeOffsetX - r * 0.08f,
                    eyeY,
                    headCx - eyeOffsetX + r * 0.08f,
                    eyeY,
                    strokePaint
                )
                canvas.drawLine(
                    headCx + eyeOffsetX - r * 0.08f,
                    eyeY,
                    headCx + eyeOffsetX + r * 0.08f,
                    eyeY,
                    strokePaint
                )
            }
        }

        // Eyebrows
        strokePaint.color = darkenColor(hairColor, 0.1f)
        strokePaint.strokeWidth = r * 0.04f
        canvas.drawLine(
            headCx - eyeOffsetX - r * 0.08f,
            eyeY - r * 0.14f,
            headCx - eyeOffsetX + r * 0.07f,
            eyeY - r * 0.15f,
            strokePaint
        )
        canvas.drawLine(
            headCx + eyeOffsetX - r * 0.07f,
            eyeY - r * 0.15f,
            headCx + eyeOffsetX + r * 0.08f,
            eyeY - r * 0.14f,
            strokePaint
        )

        // 7) Mouth
        val mouthY = headCy + headRy * 0.34f
        strokePaint.color = darkInk
        strokePaint.strokeWidth = r * 0.05f
        when (config.mouthStyleIndex) {
            0 -> { // Smile
                val rect = RectF(headCx - r * 0.14f, mouthY - r * 0.09f, headCx + r * 0.14f, mouthY + r * 0.11f)
                canvas.drawArc(rect, 20f, 140f, false, strokePaint)
            }
            1 -> { // Big laugh
                fillPaint.color = 0xFFD84359.toInt()
                val rect = RectF(headCx - r * 0.16f, mouthY - r * 0.06f, headCx + r * 0.16f, mouthY + r * 0.16f)
                canvas.drawArc(rect, 0f, 180f, true, fillPaint)
                fillPaint.color = AndroidColor.WHITE
                canvas.drawRect(
                    headCx - r * 0.13f,
                    mouthY + r * 0.03f,
                    headCx + r * 0.13f,
                    mouthY + r * 0.07f,
                    fillPaint
                )
            }
            2 -> { // Cute cat mouth :3
                val left = RectF(headCx - r * 0.12f, mouthY - r * 0.04f, headCx, mouthY + r * 0.08f)
                val right = RectF(headCx, mouthY - r * 0.04f, headCx + r * 0.12f, mouthY + r * 0.08f)
                canvas.drawArc(left, 15f, 155f, false, strokePaint)
                canvas.drawArc(right, 10f, 155f, false, strokePaint)
            }
            3 -> { // Surprised "o"
                fillPaint.color = 0xFFD84359.toInt()
                canvas.drawCircle(headCx, mouthY + r * 0.03f, r * 0.075f, fillPaint)
            }
            else -> { // Calm line
                canvas.drawLine(headCx - r * 0.11f, mouthY + r * 0.03f, headCx + r * 0.11f, mouthY + r * 0.03f, strokePaint)
            }
        }

        // 8) Front Hair
        fillPaint.color = hairColor
        when (config.hairStyleIndex) {
            0 -> Unit // Bald
            1 -> { // Short classic
                val topRect = RectF(
                    headCx - headRx * 1.06f,
                    headCy - headRy * 1.12f,
                    headCx + headRx * 1.06f,
                    headCy - headRy * 0.12f
                )
                canvas.drawArc(topRect, 180f, 180f, true, fillPaint)
                canvas.drawOval(
                    RectF(headCx - headRx * 0.95f, headCy - headRy * 0.98f, headCx + headRx * 0.95f, headCy - headRy * 0.34f),
                    fillPaint
                )
            }
            2, 6 -> { // Long / Bob fringe
                val fringeRect = RectF(
                    headCx - headRx * 1.08f,
                    headCy - headRy * 1.10f,
                    headCx + headRx * 1.08f,
                    headCy - headRy * 0.16f
                )
                canvas.drawArc(fringeRect, 180f, 180f, true, fillPaint)
                // Side strands
                canvas.drawOval(
                    RectF(headCx - headRx * 1.12f, headCy - headRy * 0.65f, headCx - headRx * 0.72f, headCy + headRy * 0.35f),
                    fillPaint
                )
                canvas.drawOval(
                    RectF(headCx + headRx * 0.72f, headCy - headRy * 0.65f, headCx + headRx * 1.12f, headCy + headRy * 0.35f),
                    fillPaint
                )
            }
            3 -> { // Curly top bangs
                val topPuffs = listOf(-0.62f to -0.82f, -0.22f to -0.94f, 0.22f to -0.94f, 0.62f to -0.82f)
                topPuffs.forEach { (px, py) ->
                    canvas.drawCircle(headCx + headRx * px, headCy + headRy * py, r * 0.19f, fillPaint)
                }
            }
            4 -> { // Slicked back with bun
                val topRect = RectF(
                    headCx - headRx * 1.04f,
                    headCy - headRy * 1.08f,
                    headCx + headRx * 1.04f,
                    headCy - headRy * 0.18f
                )
                canvas.drawArc(topRect, 180f, 180f, true, fillPaint)
            }
            5 -> { // Spiky
                val spikePath = Path().apply {
                    moveTo(headCx - headRx * 1.04f, headCy - headRy * 0.25f)
                    lineTo(headCx - headRx * 0.90f, headCy - headRy * 1.08f)
                    lineTo(headCx - headRx * 0.45f, headCy - headRy * 0.78f)
                    lineTo(headCx - headRx * 0.12f, headCy - headRy * 1.26f)
                    lineTo(headCx + headRx * 0.26f, headCy - headRy * 0.84f)
                    lineTo(headCx + headRx * 0.74f, headCy - headRy * 1.18f)
                    lineTo(headCx + headRx * 1.04f, headCy - headRy * 0.25f)
                    close()
                }
                canvas.drawPath(spikePath, fillPaint)
            }
            7 -> { // Side sweep
                val topRect = RectF(
                    headCx - headRx * 1.06f,
                    headCy - headRy * 1.12f,
                    headCx + headRx * 1.06f,
                    headCy - headRy * 0.18f
                )
                canvas.drawArc(topRect, 180f, 180f, true, fillPaint)
                val sweepPath = Path().apply {
                    moveTo(headCx - headRx * 0.95f, headCy - headRy * 0.72f)
                    quadTo(headCx + headRx * 0.15f, headCy - headRy * 0.10f, headCx + headRx * 0.96f, headCy - headRy * 0.65f)
                    lineTo(headCx + headRx * 0.85f, headCy - headRy * 1.02f)
                    lineTo(headCx - headRx * 0.85f, headCy - headRy * 1.02f)
                    close()
                }
                canvas.drawPath(sweepPath, fillPaint)
            }
        }

        // 9) Accessories
        when (config.accessoryIndex) {
            1 -> { // Round Glasses
                strokePaint.color = 0xFF262436.toInt()
                strokePaint.strokeWidth = r * 0.045f
                canvas.drawCircle(headCx - eyeOffsetX, eyeY, r * 0.14f, strokePaint)
                canvas.drawCircle(headCx + eyeOffsetX, eyeY, r * 0.14f, strokePaint)
                canvas.drawLine(headCx - eyeOffsetX + r * 0.14f, eyeY, headCx + eyeOffsetX - r * 0.14f, eyeY, strokePaint)
            }
            2 -> { // Sunglasses
                fillPaint.color = 0xFF1A1926.toInt()
                val leftLens = RectF(headCx - eyeOffsetX - r * 0.16f, eyeY - r * 0.11f, headCx - eyeOffsetX + r * 0.15f, eyeY + r * 0.11f)
                val rightLens = RectF(headCx + eyeOffsetX - r * 0.15f, eyeY - r * 0.11f, headCx + eyeOffsetX + r * 0.16f, eyeY + r * 0.11f)
                canvas.drawRoundRect(leftLens, r * 0.06f, r * 0.06f, fillPaint)
                canvas.drawRoundRect(rightLens, r * 0.06f, r * 0.06f, fillPaint)
                strokePaint.color = 0xFF1A1926.toInt()
                strokePaint.strokeWidth = r * 0.045f
                canvas.drawLine(leftLens.right, eyeY - r * 0.03f, rightLens.left, eyeY - r * 0.03f, strokePaint)
                // Lens shine
                strokePaint.color = AndroidColor.argb(120, 255, 255, 255)
                strokePaint.strokeWidth = r * 0.025f
                canvas.drawLine(leftLens.left + r * 0.05f, leftLens.top + r * 0.04f, leftLens.left + r * 0.11f, leftLens.bottom - r * 0.04f, strokePaint)
                canvas.drawLine(rightLens.left + r * 0.05f, rightLens.top + r * 0.04f, rightLens.left + r * 0.11f, rightLens.bottom - r * 0.04f, strokePaint)
            }
            3 -> { // Cap
                fillPaint.color = 0xFFFF5252.toInt()
                val capDome = RectF(headCx - headRx * 1.06f, headCy - headRy * 1.24f, headCx + headRx * 1.06f, headCy - headRy * 0.20f)
                canvas.drawArc(capDome, 180f, 180f, true, fillPaint)
                fillPaint.color = 0xFFD32F2F.toInt()
                val visor = RectF(headCx - headRx * 0.85f, headCy - headRy * 0.78f, headCx + headRx * 1.38f, headCy - headRy * 0.48f)
                canvas.drawRoundRect(visor, r * 0.08f, r * 0.08f, fillPaint)
            }
            4 -> { // Crown
                fillPaint.color = 0xFFFFCA28.toInt()
                val baseY = headCy - headRy * 0.84f
                val crownPath = Path().apply {
                    moveTo(headCx - r * 0.28f, baseY)
                    lineTo(headCx - r * 0.34f, baseY - r * 0.26f)
                    lineTo(headCx - r * 0.12f, baseY - r * 0.12f)
                    lineTo(headCx, baseY - r * 0.32f)
                    lineTo(headCx + r * 0.12f, baseY - r * 0.12f)
                    lineTo(headCx + r * 0.34f, baseY - r * 0.26f)
                    lineTo(headCx + r * 0.28f, baseY)
                    close()
                }
                canvas.drawPath(crownPath, fillPaint)
                fillPaint.color = 0xFFFF5252.toInt()
                canvas.drawCircle(headCx, baseY - r * 0.08f, r * 0.04f, fillPaint)
            }
            5 -> { // Headphones
                strokePaint.color = 0xFF2D2A42.toInt()
                strokePaint.strokeWidth = r * 0.085f
                val band = RectF(headCx - headRx * 1.12f, headCy - headRy * 1.16f, headCx + headRx * 1.12f, headCy + headRy * 0.30f)
                canvas.drawArc(band, 185f, 170f, false, strokePaint)
                fillPaint.color = 0xFFFF6584.toInt()
                canvas.drawRoundRect(
                    RectF(headCx - headRx * 1.24f, headCy - headRy * 0.16f, headCx - headRx * 0.88f, headCy + headRy * 0.34f),
                    r * 0.08f, r * 0.08f, fillPaint
                )
                canvas.drawRoundRect(
                    RectF(headCx + headRx * 0.88f, headCy - headRy * 0.16f, headCx + headRx * 1.24f, headCy + headRy * 0.34f),
                    r * 0.08f, r * 0.08f, fillPaint
                )
            }
            6 -> { // Cute heart clip
                val hx = headCx + headRx * 0.62f
                val hy = headCy - headRy * 0.68f
                fillPaint.color = 0xFFFF4081.toInt()
                val hr = r * 0.08f
                canvas.drawCircle(hx - hr * 0.6f, hy, hr * 0.72f, fillPaint)
                canvas.drawCircle(hx + hr * 0.6f, hy, hr * 0.72f, fillPaint)
                val heartBottom = Path().apply {
                    moveTo(hx - hr * 1.28f, hy + hr * 0.2f)
                    lineTo(hx + hr * 1.28f, hy + hr * 0.2f)
                    lineTo(hx, hy + hr * 1.65f)
                    close()
                }
                canvas.drawPath(heartBottom, fillPaint)
            }
        }
    }

    private fun drawStar(canvas: Canvas, cx: Float, cy: Float, radius: Float, paint: Paint) {
        val path = Path()
        val innerRadius = radius * 0.46f
        for (i in 0 until 10) {
            val angle = Math.toRadians((i * 36 - 90).toDouble())
            val rad = if (i % 2 == 0) radius else innerRadius
            val x = cx + (rad * cos(angle)).toFloat()
            val y = cy + (rad * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun lightenColor(color: Int, factor: Float): Int {
        val r = (AndroidColor.red(color) + (255 - AndroidColor.red(color)) * factor).toInt().coerceIn(0, 255)
        val g = (AndroidColor.green(color) + (255 - AndroidColor.green(color)) * factor).toInt().coerceIn(0, 255)
        val b = (AndroidColor.blue(color) + (255 - AndroidColor.blue(color)) * factor).toInt().coerceIn(0, 255)
        return AndroidColor.rgb(r, g, b)
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        val r = (AndroidColor.red(color) * (1f - factor)).toInt().coerceIn(0, 255)
        val g = (AndroidColor.green(color) * (1f - factor)).toInt().coerceIn(0, 255)
        val b = (AndroidColor.blue(color) * (1f - factor)).toInt().coerceIn(0, 255)
        return AndroidColor.rgb(r, g, b)
    }
}

@Composable
fun SenaAvatar(
    config: AvatarConfig,
    size: Dp,
    modifier: Modifier = Modifier,
    showOnlineDot: Boolean = false,
    isOnline: Boolean = false,
    borderColor: Color? = null
) {
    val density = LocalDensity.current
    val sizePx = with(density) { size.roundToPx().coerceAtLeast(48) }
    val bitmap = remember(config, sizePx) {
        AvatarRenderer.renderAvatarBitmap(config, sizePx)
    }

    Box(modifier = modifier.size(size)) {
        val imgModifier = Modifier
            .fillMaxSize()
            .clip(CircleShape)
            .let { base ->
                if (borderColor != null) base.border(2.dp, borderColor, CircleShape) else base
            }

        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Avatar",
            contentScale = ContentScale.Crop,
            modifier = imgModifier
        )

        if (showOnlineDot) {
            val dotSize = (size * 0.28f).coerceIn(9.dp, 16.dp)
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .align(Alignment.BottomEnd)
                    .offset(x = 1.dp, y = 1.dp)
                    .clip(CircleShape)
                    .background(if (isOnline) Color(0xFF2ECC71) else Color(0xFF9E9E9E))
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
    }
}
