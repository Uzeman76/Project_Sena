package com.sena.app.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sena.app.UploadProgressState
import com.sena.app.location.LocationSharingManager
import com.sena.app.model.AvatarConfig
import com.sena.app.model.ConnectionStatus
import com.sena.app.model.MessageType
import com.sena.app.model.RoomMember
import com.sena.app.model.SenaMessage
import com.sena.app.model.ThemeMode
import com.sena.app.util.GallerySaver
import com.sena.app.util.SenaAvatar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    roomCode: String,
    messages: List<SenaMessage>,
    roomMembers: List<RoomMember>,
    isLocationSharing: Boolean,
    connectionStatus: ConnectionStatus,
    uploadState: UploadProgressState?,
    snackbarMessage: String?,
    onSnackbarConsumed: () -> Unit,
    themeMode: ThemeMode,
    onToggleTheme: () -> Unit,
    onSendText: (String) -> Unit,
    onOpenDrawing: () -> Unit,
    onOpenMap: (focusMemberId: String?, focusedPin: FocusedLocationPin?) -> Unit,
    onOpenAvatarEditor: () -> Unit,
    onSendCurrentLocation: () -> Unit,
    onTakePhoto: () -> Unit,
    onRecordVideo: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickVideo: () -> Unit,
    onClearHistory: () -> Unit,
    onLeaveRoom: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var showMediaSheet by remember { mutableStateOf(false) }
    var showMembersSheet by remember { mutableStateOf(false) }
    var previewImagePath by remember { mutableStateOf<String?>(null) }
    var previewVideoPath by remember { mutableStateOf<String?>(null) }

    val onlineCount = remember(roomMembers) { roomMembers.count { it.isOnline } }
    val activeLocationCount = remember(roomMembers) {
        roomMembers.count { it.isLocationSharing && it.location != null }
    }
    val memberById = remember(roomMembers) { roomMembers.associateBy { it.deviceId } }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    LaunchedEffect(snackbarMessage) {
        if (!snackbarMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMessage)
            onSnackbarConsumed()
        }
    }

    val (statusLabel, statusColor) = when (connectionStatus) {
        ConnectionStatus.CONNECTED -> "Connecté" to Color(0xFF2ECC71)
        ConnectionStatus.CONNECTING -> "Connexion..." to Color(0xFFFFB300)
        ConnectionStatus.RECONNECTING -> "Reconnexion..." to Color(0xFFFFB300)
        ConnectionStatus.ERROR -> "Erreur réseau" to Color(0xFFE53935)
        ConnectionStatus.DISCONNECTED -> "Hors ligne" to Color(0xFF9E9E9E)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showMembersSheet = true }
                            .padding(vertical = 2.dp, horizontal = 2.dp)
                    ) {
                        Text(
                            text = "Salon $roomCode",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            val onlineSubtitle = if (onlineCount > 0) {
                                "$statusLabel • $onlineCount en ligne"
                            } else {
                                statusLabel
                            }
                            Text(
                                text = onlineSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    // Interactive Map button with live indicator badge
                    IconButton(onClick = { onOpenMap(null, null) }) {
                        BadgedBox(
                            badge = {
                                if (activeLocationCount > 0 || isLocationSharing) {
                                    Badge(containerColor = Color(0xFF2ECC71))
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Map, contentDescription = "Carte interactive")
                        }
                    }

                    // Connected Room Members button with online count badge
                    IconButton(onClick = { showMembersSheet = true }) {
                        BadgedBox(
                            badge = {
                                if (onlineCount > 0) {
                                    Badge { Text(onlineCount.toString()) }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Group, contentDescription = "Membres connectés")
                        }
                    }

                    IconButton(onClick = onToggleTheme) {
                        Icon(
                            imageVector = if (themeMode == ThemeMode.DARK) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "Changer de thème"
                        )
                    }

                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Menu")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Personnaliser mon avatar") },
                                leadingIcon = { Icon(Icons.Rounded.Face, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenAvatarEditor()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Carte interactive") },
                                leadingIcon = { Icon(Icons.Rounded.Map, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenMap(null, null)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Membres connectés ($onlineCount)") },
                                leadingIcon = { Icon(Icons.Rounded.Group, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    showMembersSheet = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Partager le code du salon") },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "Rejoins mon salon Sena avec le code : $roomCode"
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Partager le code Sena"))
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Effacer l'historique local") },
                                leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onClearHistory()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Changer de salon") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onLeaveRoom()
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            if (uploadState != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = uploadState.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "${(uploadState.progress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { uploadState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Brush,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Votre espace Sena est prêt !",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Partage le code $roomCode à tes proches, puis envoie un message, un dessin, une photo, une vidéo ou partage ta position sur la carte interactive.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        val senderAvatar = memberById[msg.senderId]?.avatar
                            ?: AvatarConfig.defaultForSeed(msg.senderId.ifBlank { msg.senderName })
                        MessageBubble(
                            message = msg,
                            senderAvatar = senderAvatar,
                            onImageClick = { path -> previewImagePath = path },
                            onVideoClick = { path -> previewVideoPath = path },
                            onLocationClick = { lat, lng, label ->
                                onOpenMap(
                                    null,
                                    FocusedLocationPin(
                                        senderName = msg.senderName,
                                        latitude = lat,
                                        longitude = lng,
                                        label = label,
                                        avatar = senderAvatar
                                    )
                                )
                            },
                            onSaveImage = { path ->
                                scope.launch {
                                    val saved = withContext(Dispatchers.IO) {
                                        GallerySaver.saveImageFileToGallery(context, path)
                                    }
                                    snackbarHostState.showSnackbar(
                                        if (saved) "Enregistré dans la galerie (Pictures/Sena) !"
                                        else "Erreur lors de l'enregistrement"
                                    )
                                }
                            },
                            onSaveVideo = { path ->
                                scope.launch {
                                    val saved = withContext(Dispatchers.IO) {
                                        GallerySaver.saveVideoFileToGallery(context, path)
                                    }
                                    snackbarHostState.showSnackbar(
                                        if (saved) "Vidéo enregistrée dans la galerie (Movies/Sena) !"
                                        else "Erreur lors de l'enregistrement vidéo"
                                    )
                                }
                            }
                        )
                    }
                }
            }

            // Bottom Composer Bar
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = onOpenDrawing,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Brush,
                            contentDescription = "Créer un dessin"
                        )
                    }

                    FilledTonalIconButton(
                        onClick = { showMediaSheet = true },
                        enabled = uploadState == null,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = "Photo, vidéo ou position"
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("Écrire un message...") },
                        maxLines = 4,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.weight(1f)
                    )

                    FilledIconButton(
                        onClick = {
                            val trimmed = inputText.trim()
                            if (trimmed.isNotEmpty()) {
                                inputText = ""
                                onSendText(trimmed)
                            }
                        },
                        enabled = inputText.isNotBlank(),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Envoyer"
                        )
                    }
                }
            }
        }
    }

    // Room Members Bottom Sheet (see who is connected to the room!)
    if (showMembersSheet) {
        ModalBottomSheet(onDismissRequest = { showMembersSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Membres du salon",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$onlineCount connecté${if (onlineCount > 1) "s" else ""} • Salon $roomCode",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            showMembersSheet = false
                            onOpenAvatarEditor()
                        },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Face, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Mon avatar")
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                if (roomMembers.isEmpty()) {
                    Text(
                        text = "Aucun membre détecté pour le moment.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
                    )
                } else {
                    roomMembers.forEach { member ->
                        val statusLine = buildString {
                            if (member.isOnline) {
                                append("En ligne")
                            } else {
                                append("Hors ligne • vu ${LocationSharingManager.formatRelativeTime(member.lastSeen)}")
                            }
                            if (member.avatar.statusText.isNotBlank()) {
                                append(" • ${member.avatar.statusText}")
                            }
                        }

                        ListItem(
                            leadingContent = {
                                SenaAvatar(
                                    config = member.avatar,
                                    size = 44.dp,
                                    showOnlineDot = true,
                                    isOnline = member.isOnline
                                )
                            },
                            headlineContent = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (member.isMe) "${member.displayName} (Toi)" else member.displayName,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (member.avatar.moodEmoji.isNotBlank()) {
                                        Text(text = member.avatar.moodEmoji)
                                    }
                                }
                            },
                            supportingContent = {
                                Text(
                                    text = statusLine,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingContent = {
                                if (member.isLocationSharing && member.location != null) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                showMembersSheet = false
                                                onOpenMap(member.deviceId, null)
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.LocationOn,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Carte",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // Media & Location Picker Bottom Sheet
    if (showMediaSheet) {
        ModalBottomSheet(onDismissRequest = { showMediaSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "Partager dans le salon",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                ListItem(
                    headlineContent = { Text("Envoyer ma position actuelle") },
                    supportingContent = { Text("Envoie un point cliquable dans le chat") },
                    leadingContent = {
                        Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = Color(0xFF2ECC71))
                    },
                    modifier = Modifier.clickable {
                        showMediaSheet = false
                        onSendCurrentLocation()
                    }
                )
                ListItem(
                    headlineContent = { Text("Ouvrir la carte interactive") },
                    supportingContent = { Text("Partager en direct & voir les avatars sur la carte") },
                    leadingContent = {
                        Icon(Icons.Rounded.Map, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.clickable {
                        showMediaSheet = false
                        onOpenMap(null, null)
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                ListItem(
                    headlineContent = { Text("Prendre une photo") },
                    supportingContent = { Text("Ouvre l'appareil photo") },
                    leadingContent = {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.clickable {
                        showMediaSheet = false
                        onTakePhoto()
                    }
                )
                ListItem(
                    headlineContent = { Text("Filmer une courte vidéo") },
                    supportingContent = { Text("30 secondes maximum") },
                    leadingContent = {
                        Icon(Icons.Rounded.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    },
                    modifier = Modifier.clickable {
                        showMediaSheet = false
                        onRecordVideo()
                    }
                )
                ListItem(
                    headlineContent = { Text("Choisir une photo") },
                    supportingContent = { Text("Depuis la galerie du téléphone") },
                    leadingContent = {
                        Icon(Icons.Rounded.Image, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                    },
                    modifier = Modifier.clickable {
                        showMediaSheet = false
                        onPickPhoto()
                    }
                )
                ListItem(
                    headlineContent = { Text("Choisir une vidéo (30 s max)") },
                    supportingContent = { Text("Depuis la galerie du téléphone") },
                    leadingContent = {
                        Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.clickable {
                        showMediaSheet = false
                        onPickVideo()
                    }
                )
            }
        }
    }

    // Fullscreen Image Preview Dialog
    previewImagePath?.let { path ->
        val bitmap = remember(path) { BitmapFactory.decodeFile(path) }
        if (bitmap != null) {
            Dialog(
                onDismissRequest = { previewImagePath = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.92f))
                        .clickable { previewImagePath = null }
                        .padding(16.dp)
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Aperçu plein écran",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(16.dp))
                    )

                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                scope.launch {
                                    val saved = withContext(Dispatchers.IO) {
                                        GallerySaver.saveImageFileToGallery(context, path)
                                    }
                                    snackbarHostState.showSnackbar(
                                        if (saved) "Enregistré dans la galerie !"
                                        else "Erreur lors de l'enregistrement"
                                    )
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = "Enregistrer")
                        }
                        FilledTonalIconButton(onClick = { previewImagePath = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Fermer")
                        }
                    }
                }
            }
        }
    }

    // Fullscreen Video Player Dialog
    previewVideoPath?.let { videoPath ->
        Dialog(
            onDismissRequest = { previewVideoPath = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoURI(Uri.fromFile(File(videoPath)))
                            setOnPreparedListener { mp ->
                                mp.isLooping = false
                                start()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.Center)
                )

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) {
                                    GallerySaver.saveVideoFileToGallery(context, videoPath)
                                }
                                snackbarHostState.showSnackbar(
                                    if (saved) "Vidéo enregistrée dans la galerie !"
                                    else "Erreur lors de l'enregistrement"
                                )
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = "Enregistrer la vidéo")
                    }
                    FilledTonalIconButton(onClick = { previewVideoPath = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fermer")
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: SenaMessage,
    senderAvatar: AvatarConfig,
    onImageClick: (String) -> Unit,
    onVideoClick: (String) -> Unit,
    onLocationClick: (lat: Double, lng: Double, label: String) -> Unit,
    onSaveImage: (String) -> Unit,
    onSaveVideo: (String) -> Unit
) {
    val timeText = remember(message.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }

    val alignment = if (message.isFromMe) Alignment.End else Alignment.Start
    val bubbleColor = if (message.isFromMe) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val textColor = if (message.isFromMe) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val bubbleShape = if (message.isFromMe) {
        RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)
    } else {
        RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            if (!message.isFromMe) {
                SenaAvatar(config = senderAvatar, size = 20.dp)
            }
            Text(
                text = "${message.senderName} • $timeText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (message.isFromMe) {
                SenaAvatar(config = senderAvatar, size = 20.dp)
            }
        }

        Card(
            shape = bubbleShape,
            colors = CardDefaults.cardColors(containerColor = bubbleColor),
            modifier = Modifier.widthIn(max = 290.dp)
        ) {
            when (message.type) {
                MessageType.DRAWING, MessageType.PHOTO -> {
                    val path = message.imagePath
                    val bitmap = remember(path) {
                        path?.let { BitmapFactory.decodeFile(it) }
                    }
                    Column(modifier = Modifier.padding(8.dp)) {
                        if (bitmap != null && path != null) {
                            Box {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = if (message.type == MessageType.PHOTO) "Photo" else "Dessin",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(if (message.type == MessageType.PHOTO) 4f / 3f else 1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onImageClick(path) }
                                )
                                FilledTonalIconButton(
                                    onClick = { onSaveImage(path) },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                        .size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Sauvegarder dans la galerie",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "[Image indisponible]",
                                color = textColor,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                        if (message.text.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = message.text,
                                color = textColor,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                MessageType.VIDEO -> {
                    val thumbBitmap = remember(message.imagePath) {
                        message.imagePath?.let { BitmapFactory.decodeFile(it) }
                    }
                    val videoPath = message.mediaPath
                    Column(modifier = Modifier.padding(8.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(4f / 3f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF1A1926))
                                .clickable(enabled = videoPath != null) {
                                    videoPath?.let(onVideoClick)
                                }
                        ) {
                            if (thumbBitmap != null) {
                                Image(
                                    bitmap = thumbBitmap.asImageBitmap(),
                                    contentDescription = "Miniature vidéo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.28f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .align(Alignment.Center),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Lire la vidéo",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            val durationLabel = String.format(
                                Locale.US,
                                "0:%02d",
                                message.durationSec.coerceIn(0, 30)
                            )
                            Surface(
                                color = Color.Black.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(8.dp)
                            ) {
                                Text(
                                    text = durationLabel,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            if (videoPath != null) {
                                FilledTonalIconButton(
                                    onClick = { onSaveVideo(videoPath) },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                        .size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Enregistrer la vidéo",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        if (message.text.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = message.text,
                                color = textColor,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                MessageType.LOCATION -> {
                    val lat = message.latitude
                    val lng = message.longitude
                    val label = message.locationLabel?.ifBlank { null }
                        ?: message.text.ifBlank { "Position partagée" }
                    Row(
                        modifier = Modifier
                            .clickable(enabled = lat != null && lng != null) {
                                if (lat != null && lng != null) {
                                    onLocationClick(lat, lng, label)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (message.isFromMe) Color.White.copy(alpha = 0.2f)
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = "Position",
                                tint = if (message.isFromMe) Color.White else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = label,
                                color = textColor,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (lat != null && lng != null) {
                                Text(
                                    text = String.format(Locale.US, "%.5f, %.5f", lat, lng),
                                    color = textColor.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Appuie pour voir sur la carte →",
                                color = textColor.copy(alpha = 0.92f),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                MessageType.TEXT -> {
                    Text(
                        text = message.text,
                        color = textColor,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}
