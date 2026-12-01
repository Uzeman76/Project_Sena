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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.sena.app.model.ThemeMode
import com.sena.app.service.SenaConnectionService
import com.sena.app.ui.screens.AvatarEditorScreen
import com.sena.app.ui.screens.ChatScreen
import com.sena.app.ui.screens.DrawingScreen
import com.sena.app.ui.screens.FocusedLocationPin
import com.sena.app.ui.screens.MapScreen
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
    DRAWING,
    MAP,
    AVATAR_EDITOR
}

private enum class PendingCameraAction {
    PHOTO,
    VIDEO
}

private enum class PendingLocationAction {
    START_LIVE_SHARING,
    SEND_SINGLE_LOCATION
}

class MainActivity : ComponentActivity() {
    private val snackbarMessageFlow = MutableStateFlow<String?>(null)
    private var pendingCameraAction: PendingCameraAction? = null
    private var pendingLocationAction: PendingLocationAction? = null
    private var pendingCaptureUri: Uri? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Continue smoothly either way */ }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        runCatching {
            val action = pendingLocationAction
            pendingLocationAction = null
            val app = application as SenaApplication
            val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                app.locationSharingManager.hasLocationPermission()

            if (granted) {
                when (action) {
                    PendingLocationAction.START_LIVE_SHARING -> startLiveLocationSharingInternal()
                    PendingLocationAction.SEND_SINGLE_LOCATION -> sendCurrentLocationMessageInternal()
                    null -> startLiveLocationSharingInternal()
                }
            } else {
                snackbarMessageFlow.value = "Autorisation de localisation refusée."
            }
        }.onFailure {
            snackbarMessageFlow.value = "Erreur lors de l'activation de la localisation."
        }
    }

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

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingLocationAction?.let { outState.putString(STATE_PENDING_LOC_ACTION, it.name) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        savedInstanceState?.getString(STATE_PENDING_LOC_ACTION)?.let { savedName ->
            pendingLocationAction = runCatching { PendingLocationAction.valueOf(savedName) }.getOrNull()
        }

        val app = application as SenaApplication

        setContent {
            val scope = rememberCoroutineScope()
            var themeMode by remember { mutableStateOf(app.preferences.themeMode) }
            var currentRoomCode by rememberSaveable { mutableStateOf(app.preferences.roomCode) }
            var pairingDraftName by rememberSaveable { mutableStateOf(app.preferences.displayName) }
            var pairingDraftCode by rememberSaveable { mutableStateOf(app.preferences.roomCode) }
            var currentScreenName by rememberSaveable {
                mutableStateOf(
                    if (app.preferences.roomCode.isNotBlank() && app.preferences.displayName.isNotBlank()) {
                        AppScreen.CHAT.name
                    } else {
                        AppScreen.PAIRING.name
                    }
                )
            }
            var avatarReturnScreenName by rememberSaveable { mutableStateOf(AppScreen.CHAT.name) }
            var mapFocusMemberId by rememberSaveable { mutableStateOf<String?>(null) }
            var mapFocusedPin by remember { mutableStateOf<FocusedLocationPin?>(null) }

            val currentScreen = runCatching { AppScreen.valueOf(currentScreenName) }.getOrDefault(AppScreen.CHAT)
            val avatarReturnScreen = runCatching { AppScreen.valueOf(avatarReturnScreenName) }.getOrDefault(AppScreen.CHAT)

            if (currentScreen != AppScreen.PAIRING && currentRoomCode.isNotBlank()) {
                LaunchedEffect(currentRoomCode) {
                    requestNotificationPermissionIfNeeded()
                    app.connectToRoom(currentRoomCode)
                    SenaConnectionService.start(this@MainActivity, currentRoomCode)
                }
            }

            val messages by app.repository.messages.collectAsState()
            val roomMembers by app.roomMembers.collectAsState()
            val avatarConfig by app.avatarConfig.collectAsState()
            val isLocationSharing by app.locationSharingManager.isSharing.collectAsState()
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
                            initialName = pairingDraftName,
                            initialRoomCode = pairingDraftCode,
                            avatarConfig = avatarConfig,
                            themeMode = themeMode,
                            onToggleTheme = toggleTheme,
                            onOpenAvatarEditor = { draftName, draftCode ->
                                pairingDraftName = draftName
                                pairingDraftCode = draftCode
                                avatarReturnScreenName = AppScreen.PAIRING.name
                                currentScreenName = AppScreen.AVATAR_EDITOR.name
                            },
                            onJoinRoom = { name, code ->
                                pairingDraftName = name
                                pairingDraftCode = code
                                app.preferences.displayName = name
                                app.preferences.roomCode = code
                                currentRoomCode = code
                                requestNotificationPermissionIfNeeded()
                                app.connectToRoom(code)
                                SenaConnectionService.start(this@MainActivity, code)
                                currentScreenName = AppScreen.CHAT.name
                            }
                        )
                    }

                    AppScreen.CHAT -> {
                        ChatScreen(
                            roomCode = currentRoomCode,
                            messages = messages,
                            roomMembers = roomMembers,
                            isLocationSharing = isLocationSharing,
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
                                currentScreenName = AppScreen.DRAWING.name
                            },
                            onOpenMap = { focusId, pin ->
                                mapFocusMemberId = focusId
                                mapFocusedPin = pin
                                currentScreenName = AppScreen.MAP.name
                            },
                            onOpenAvatarEditor = {
                                avatarReturnScreenName = AppScreen.CHAT.name
                                currentScreenName = AppScreen.AVATAR_EDITOR.name
                            },
                            onSendCurrentLocation = {
                                requestLocationAndRun(PendingLocationAction.SEND_SINGLE_LOCATION)
                            },
                            onTakePhoto = { requestCameraAndRun(PendingCameraAction.PHOTO) },
                            onRecordVideo = { requestCameraAndRun(PendingCameraAction.VIDEO) },
                            onPickPhoto = { pickPhotoLauncher.launch("image/*") },
                            onPickVideo = { pickVideoLauncher.launch("video/*") },
                            onClearHistory = {
                                app.repository.clearRoomHistory(currentRoomCode)
                            },
                            onLeaveRoom = {
                                app.leaveCurrentRoom()
                                SenaConnectionService.stop(this@MainActivity)
                                currentRoomCode = ""
                                pairingDraftCode = ""
                                currentScreenName = AppScreen.PAIRING.name
                            }
                        )
                    }

                    AppScreen.DRAWING -> {
                        BackHandler {
                            currentScreenName = AppScreen.CHAT.name
                        }
                        DrawingScreen(
                            onBack = { currentScreenName = AppScreen.CHAT.name },
                            onSendDrawing = { caption, imageBytes ->
                                scope.launch {
                                    app.sendDrawingMessage(currentRoomCode, caption, imageBytes)
                                    currentScreenName = AppScreen.CHAT.name
                                }
                            }
                        )
                    }

                    AppScreen.MAP -> {
                        BackHandler {
                            mapFocusMemberId = null
                            mapFocusedPin = null
                            currentScreenName = AppScreen.CHAT.name
                        }
                        MapScreen(
                            roomCode = currentRoomCode,
                            members = roomMembers,
                            isLocationSharing = isLocationSharing,
                            initialFocusMemberId = mapFocusMemberId,
                            focusedPin = mapFocusedPin,
                            themeMode = themeMode,
                            snackbarMessage = snackbarMessage,
                            onSnackbarConsumed = { snackbarMessageFlow.value = null },
                            onBack = {
                                mapFocusMemberId = null
                                mapFocusedPin = null
                                currentScreenName = AppScreen.CHAT.name
                            },
                            onToggleLocationSharing = { enable ->
                                if (enable) {
                                    requestLocationAndRun(PendingLocationAction.START_LIVE_SHARING)
                                } else {
                                    app.stopLocationSharing(clearPreference = true)
                                    snackbarMessageFlow.value = "Partage de position arrêté."
                                }
                            },
                            onSendCurrentLocationToChat = {
                                requestLocationAndRun(PendingLocationAction.SEND_SINGLE_LOCATION)
                            },
                            onOpenAvatarEditor = {
                                avatarReturnScreenName = AppScreen.MAP.name
                                currentScreenName = AppScreen.AVATAR_EDITOR.name
                            }
                        )
                    }

                    AppScreen.AVATAR_EDITOR -> {
                        BackHandler {
                            currentScreenName = avatarReturnScreen.name
                        }
                        AvatarEditorScreen(
                            initialAvatar = avatarConfig,
                            displayName = pairingDraftName.ifBlank { app.preferences.displayName },
                            onBack = { currentScreenName = avatarReturnScreen.name },
                            onSave = { updated ->
                                app.updateMyAvatar(updated)
                                snackbarMessageFlow.value = "Avatar enregistré !"
                                currentScreenName = avatarReturnScreen.name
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

    private fun requestLocationAndRun(action: PendingLocationAction) {
        val app = application as SenaApplication
        if (app.locationSharingManager.hasLocationPermission()) {
            when (action) {
                PendingLocationAction.START_LIVE_SHARING -> startLiveLocationSharingInternal()
                PendingLocationAction.SEND_SINGLE_LOCATION -> sendCurrentLocationMessageInternal()
            }
        } else {
            pendingLocationAction = action
            runCatching {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }.onFailure {
                snackbarMessageFlow.value = "Impossible d'ouvrir la demande de localisation."
            }
        }
    }

    private fun startLiveLocationSharingInternal() {
        val app = application as SenaApplication
        if (!app.locationSharingManager.isLocationProviderEnabled()) {
            snackbarMessageFlow.value = "Active le GPS du téléphone pour partager ta position."
            return
        }
        val started = runCatching { app.startLocationSharing() }.getOrDefault(false)
        snackbarMessageFlow.value = if (started) {
            "Partage de position en direct activé !"
        } else {
            "Impossible de démarrer la localisation."
        }
    }

    private fun sendCurrentLocationMessageInternal() {
        val app = application as SenaApplication
        val roomCode = app.preferences.roomCode
        if (roomCode.isBlank()) return
        if (!app.locationSharingManager.isLocationProviderEnabled()) {
            snackbarMessageFlow.value = "Active le GPS du téléphone pour envoyer ta position."
            return
        }
        snackbarMessageFlow.value = "Recherche de ta position..."
        app.locationSharingManager.fetchCurrentLocationOnce { loc ->
            if (loc == null) {
                snackbarMessageFlow.value = "Impossible d'obtenir ta position actuelle."
                return@fetchCurrentLocationOnce
            }
            lifecycleScope.launch {
                val ok = app.sendLocationMessage(
                    roomCode = roomCode,
                    latitude = loc.latitude,
                    longitude = loc.longitude,
                    label = "Position actuelle"
                )
                snackbarMessageFlow.value = if (ok) {
                    "Position envoyée dans le salon !"
                } else {
                    "Position enregistrée en local, vérifie ta connexion."
                }
            }
        }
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
                runCatching {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    companion object {
        private const val STATE_PENDING_LOC_ACTION = "state_pending_loc_action"
    }
}
