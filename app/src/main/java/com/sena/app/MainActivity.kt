package com.sena.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.sena.app.model.ThemeMode
import com.sena.app.service.SenaConnectionService
import com.sena.app.ui.screens.ChatScreen
import com.sena.app.ui.screens.DrawingScreen
import com.sena.app.ui.screens.PairingScreen
import com.sena.app.ui.theme.SenaTheme
import com.sena.app.util.MediaProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppScreen {
    PAIRING,
    CHAT,
    DRAWING
}

private enum class PendingCameraAction {
    PHOTO,
    VIDEO
}

class MainActivity : ComponentActivity() {
    private val snackbarMessageFlow = MutableStateFlow<String?>(null)
    private var pendingCameraAction: PendingCameraAction? = null
    private var pendingCaptureUri: Uri? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Continue smoothly either way */ }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingCameraAction
        pendingCameraAction = null
        if (granted) {
            when (action) {
                PendingCameraAction.PHOTO -> launchCameraPhoto()
                PendingCameraAction.VIDEO -> launchCameraVideo()
                null -> Unit
            }
        } else {
            snackbarMessageFlow.value = "Autorisation caméra refusée."
        }
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCaptureUri
        pendingCaptureUri = null
        if (success && uri != null) {
            handleSelectedPhoto(uri)
        }
    }

    private val captureVideoLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val fallbackUri = pendingCaptureUri
        pendingCaptureUri = null
        if (result.resultCode == Activity.RESULT_OK) {
            val videoUri = result.data?.data ?: fallbackUri
            if (videoUri != null) {
                handleSelectedVideo(videoUri)
            }
        }
    }

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) handleSelectedPhoto(uri)
    }

    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) handleSelectedVideo(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as SenaApplication

        setContent {
            val scope = rememberCoroutineScope()
            var themeMode by remember { mutableStateOf(app.preferences.themeMode) }
            var currentRoomCode by remember { mutableStateOf(app.preferences.roomCode) }
            var currentScreen by remember {
                mutableStateOf(
                    if (app.preferences.roomCode.isNotBlank() && app.preferences.displayName.isNotBlank()) {
                        AppScreen.CHAT
                    } else {
                        AppScreen.PAIRING
                    }
                )
            }

            if (currentScreen == AppScreen.CHAT && currentRoomCode.isNotBlank()) {
                LaunchedEffect(currentRoomCode) {
                    requestNotificationPermissionIfNeeded()
                    SenaConnectionService.start(this@MainActivity, currentRoomCode)
                }
            }

            val messages by app.repository.messages.collectAsState()
            val connectionStatus by app.mqttManager.status.collectAsState()
            val uploadState by app.uploadState.collectAsState()
            val snackbarMessage by snackbarMessageFlow.collectAsState()

            val toggleTheme: () -> Unit = {
                val next = when (themeMode) {
                    ThemeMode.SYSTEM -> ThemeMode.DARK
                    ThemeMode.DARK -> ThemeMode.LIGHT
                    ThemeMode.LIGHT -> ThemeMode.DARK
                }
                themeMode = next
                app.preferences.themeMode = next
            }

            SenaTheme(themeMode = themeMode) {
                when (currentScreen) {
                    AppScreen.PAIRING -> {
                        PairingScreen(
                            initialName = app.preferences.displayName,
                            initialRoomCode = currentRoomCode,
                            themeMode = themeMode,
                            onToggleTheme = toggleTheme,
                            onJoinRoom = { name, code ->
                                app.preferences.displayName = name
                                app.preferences.roomCode = code
                                currentRoomCode = code
                                requestNotificationPermissionIfNeeded()
                                SenaConnectionService.start(this@MainActivity, code)
                                currentScreen = AppScreen.CHAT
                            }
                        )
                    }

                    AppScreen.CHAT -> {
                        ChatScreen(
                            roomCode = currentRoomCode,
                            messages = messages,
                            connectionStatus = connectionStatus,
                            uploadState = uploadState,
                            snackbarMessage = snackbarMessage,
                            onSnackbarConsumed = { snackbarMessageFlow.value = null },
                            themeMode = themeMode,
                            onToggleTheme = toggleTheme,
                            onSendText = { text ->
                                scope.launch {
                                    app.sendTextMessage(currentRoomCode, text)
                                }
                            },
                            onOpenDrawing = {
                                currentScreen = AppScreen.DRAWING
                            },
                            onTakePhoto = { requestCameraAndRun(PendingCameraAction.PHOTO) },
                            onRecordVideo = { requestCameraAndRun(PendingCameraAction.VIDEO) },
                            onPickPhoto = { pickPhotoLauncher.launch("image/*") },
                            onPickVideo = { pickVideoLauncher.launch("video/*") },
                            onClearHistory = {
                                app.repository.clearRoomHistory(currentRoomCode)
                            },
                            onLeaveRoom = {
                                SenaConnectionService.stop(this@MainActivity)
                                app.preferences.clearRoom()
                                currentRoomCode = ""
                                currentScreen = AppScreen.PAIRING
                            }
                        )
                    }

                    AppScreen.DRAWING -> {
                        BackHandler {
                            currentScreen = AppScreen.CHAT
                        }
                        DrawingScreen(
                            onBack = { currentScreen = AppScreen.CHAT },
                            onSendDrawing = { caption, imageBytes ->
                                scope.launch {
                                    app.sendDrawingMessage(currentRoomCode, caption, imageBytes)
                                    currentScreen = AppScreen.CHAT
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as SenaApplication).isAppInForeground = true
    }

    override fun onStop() {
        (application as SenaApplication).isAppInForeground = false
        super.onStop()
    }

    private fun requestCameraAndRun(action: PendingCameraAction) {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            when (action) {
                PendingCameraAction.PHOTO -> launchCameraPhoto()
                PendingCameraAction.VIDEO -> launchCameraVideo()
            }
        } else {
            pendingCameraAction = action
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCameraPhoto() {
        val file = MediaProcessor.createTempCaptureFile(this, "photo", "jpg")
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        pendingCaptureUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun launchCameraVideo() {
        val file = MediaProcessor.createTempCaptureFile(this, "video", "mp4")
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        pendingCaptureUri = uri
        val intent = Intent(MediaStore.ACTION_VIDEO_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            putExtra(MediaStore.EXTRA_DURATION_LIMIT, MediaProcessor.MAX_VIDEO_DURATION_SEC)
            putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 0)
            putExtra(MediaStore.EXTRA_SIZE_LIMIT, 8L * 1024L * 1024L)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            captureVideoLauncher.launch(intent)
        }.onFailure {
            snackbarMessageFlow.value = "Aucune application caméra vidéo trouvée."
        }
    }

    private fun handleSelectedPhoto(uri: Uri) {
        val app = application as SenaApplication
        val roomCode = app.preferences.roomCode
        if (roomCode.isBlank()) return

        lifecycleScope.launch {
            val photoBytes = withContext(Dispatchers.IO) {
                MediaProcessor.preparePhotoFromUri(this@MainActivity, uri)
            }
            if (photoBytes == null) {
                snackbarMessageFlow.value = "Impossible de lire cette photo."
                return@launch
            }
            val ok = app.sendPhotoMessage(roomCode, "", photoBytes)
            if (!ok) {
                snackbarMessageFlow.value = "Photo sauvegardée en local, mais non envoyée (vérifie la connexion)."
            }
        }
    }

    private fun handleSelectedVideo(uri: Uri) {
        val app = application as SenaApplication
        val roomCode = app.preferences.roomCode
        if (roomCode.isBlank()) return

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                MediaProcessor.prepareVideoFromUri(this@MainActivity, uri)
            }
            result.onFailure { err ->
                snackbarMessageFlow.value = err.message ?: "Vidéo invalide."
            }.onSuccess { prepared ->
                val ok = app.sendVideoMessage(
                    roomCode = roomCode,
                    caption = "",
                    videoBytes = prepared.videoBytes,
                    thumbBytes = prepared.thumbBytes,
                    durationSec = prepared.durationSec
                )
                if (!ok) {
                    snackbarMessageFlow.value = "Vidéo sauvegardée en local, mais non envoyée (vérifie la connexion)."
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
