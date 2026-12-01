package com.sena.app.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.sena.app.SenaApplication
import com.sena.app.model.ConnectionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class SenaConnectionService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var statusJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val app = application as SenaApplication

        if (action == ACTION_STOP) {
            app.stopLocationSharing(clearPreference = false)
            app.mqttManager.disconnect()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val roomCode = intent?.getStringExtra(EXTRA_ROOM_CODE)
            ?: app.preferences.roomCode

        if (roomCode.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        NotificationHelper.createChannels(this)
        val initialNotif = NotificationHelper.buildServiceNotification(this, roomCode, "Connexion au salon...")
        val startedFg = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NotificationHelper.SERVICE_NOTIFICATION_ID,
                    initialNotif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NotificationHelper.SERVICE_NOTIFICATION_ID, initialNotif)
            }
            true
        }.getOrDefault(false)
        if (!startedFg) {
            stopSelf()
            return START_NOT_STICKY
        }

        app.connectToRoom(roomCode)

        statusJob?.cancel()
        statusJob = serviceScope.launch {
            app.mqttManager.status.collectLatest { status ->
                val text = when (status) {
                    ConnectionStatus.CONNECTED -> "Connecté • Salon actif"
                    ConnectionStatus.CONNECTING -> "Connexion en cours..."
                    ConnectionStatus.RECONNECTING -> "Reconnexion en cours..."
                    ConnectionStatus.ERROR -> "Erreur réseau • Nouvelle tentative..."
                    ConnectionStatus.DISCONNECTED -> "Déconnecté"
                }
                val notif = NotificationHelper.buildServiceNotification(this@SenaConnectionService, roomCode, text)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NotificationHelper.SERVICE_NOTIFICATION_ID, notif)
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        statusJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.sena.app.ACTION_START"
        const val ACTION_STOP = "com.sena.app.ACTION_STOP"
        const val EXTRA_ROOM_CODE = "extra_room_code"

        fun start(context: Context, roomCode: String) {
            val intent = Intent(context, SenaConnectionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ROOM_CODE, roomCode)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SenaConnectionService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
