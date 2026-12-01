package com.sena.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.sena.app.MainActivity
import com.sena.app.R
import com.sena.app.model.MessageType
import com.sena.app.model.SenaMessage

object NotificationHelper {
    const val CHANNEL_CONNECTION = "sena_connection_channel"
    const val CHANNEL_MESSAGES = "sena_messages_channel"
    const val SERVICE_NOTIFICATION_ID = 1001

    fun createChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val connectionChannel = NotificationChannel(
            CHANNEL_CONNECTION,
            "Connexion Sena",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Maintient la connexion au salon en arrière-plan"
            setShowBadge(false)
        }

        val messageChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            "Messages et médias",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications lors de la réception d'un message, dessin, photo ou vidéo"
            enableVibration(true)
        }

        manager.createNotificationChannel(connectionChannel)
        manager.createNotificationChannel(messageChannel)
    }

    fun buildServiceNotification(context: Context, roomCode: String, statusText: String): Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_CONNECTION)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Sena • Salon $roomCode")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun showIncomingMessageNotification(context: Context, message: SenaMessage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            message.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(message.senderName)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)

        when (message.type) {
            MessageType.DRAWING, MessageType.PHOTO, MessageType.VIDEO -> {
                val defaultLabel = when (message.type) {
                    MessageType.DRAWING -> "T'a envoyé un nouveau dessin"
                    MessageType.PHOTO -> "T'a envoyé une photo"
                    MessageType.VIDEO -> "T'a envoyé une vidéo (${message.durationSec}s)"
                    else -> ""
                }
                val caption = message.text.ifBlank { defaultLabel }
                builder.setContentText(caption)
                val bitmap = message.imagePath?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() }
                if (bitmap != null) {
                    builder.setLargeIcon(bitmap)
                    builder.setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(bitmap)
                            .setSummaryText(caption)
                    )
                }
            }

            MessageType.LOCATION -> {
                val label = message.locationLabel?.ifBlank { null } ?: "T'a partagé sa position"
                builder.setContentText("📍 $label")
                builder.setStyle(NotificationCompat.BigTextStyle().bigText("📍 $label"))
            }

            MessageType.TEXT -> {
                builder.setContentText(message.text)
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(message.text))
            }
        }

        runCatching {
            NotificationManagerCompat.from(context)
                .notify(message.id.hashCode(), builder.build())
        }
    }
}
