package com.sena.app.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RectF
import android.net.Uri
import android.view.MotionEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sena.app.location.LocationSharingManager
import com.sena.app.model.AvatarConfig
import com.sena.app.model.RoomMember
import com.sena.app.model.ThemeMode
import com.sena.app.util.AvatarRenderer
import com.sena.app.util.SenaAvatar
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File
import java.util.Locale

data class FocusedLocationPin(
    val senderName: String,
    val latitude: Double,
    val longitude: Double,
    val label: String,
    val avatar: AvatarConfig? = null
)

private data class RenderedMapPin(
    val id: String?,
    val point: GeoPoint,
    val bitmap: Bitmap
)

/**
 * Pure Canvas Overlay that draws the peer connection line and customizable avatar pins
 * directly onto MapView without instantiating osmdroid's Marker/InfoWindow XML views.
 */
private class SenaPinsOverlay(
    private val density: Float,
    private val onPinTapped: (memberId: String?, point: GeoPoint) -> Unit
) : Overlay() {

    var pins: List<RenderedMapPin> = emptyList()
    var connectionSegment: Pair<GeoPoint, GeoPoint>? = null

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xAA6B5CE7.toInt()
        strokeWidth = 5f * density.coerceAtLeast(1f)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tmpPointA = Point()
    private val tmpPointB = Point()

    override fun draw(canvas: Canvas?, mapView: MapView?, shadow: Boolean) {
        if (shadow || canvas == null || mapView == null) return
        runCatching {
            val proj = mapView.projection ?: return

            // 1) Draw connection line between me and peer
            connectionSegment?.let { (start, end) ->
                proj.toPixels(start, tmpPointA)
                proj.toPixels(end, tmpPointB)
                canvas.drawLine(
                    tmpPointA.x.toFloat(),
                    tmpPointA.y.toFloat(),
                    tmpPointB.x.toFloat(),
                    tmpPointB.y.toFloat(),
                    linePaint
                )
            }

            // 2) Draw avatar pins anchored at bottom-center
            for (pin in pins) {
                if (pin.bitmap.isRecycled) continue
                proj.toPixels(pin.point, tmpPointA)
                val left = tmpPointA.x - pin.bitmap.width / 2f
                val top = tmpPointA.y - pin.bitmap.height.toFloat()
                canvas.drawBitmap(pin.bitmap, left, top, bitmapPaint)
            }
        }
    }

    override fun onSingleTapConfirmed(e: MotionEvent?, mapView: MapView?): Boolean {
        if (e == null || mapView == null) return false
        return runCatching {
            val proj = mapView.projection ?: return false
            // Iterate in reverse so topmost drawn pin wins
            for (pin in pins.asReversed()) {
                proj.toPixels(pin.point, tmpPointA)
                val hitRect = RectF(
                    tmpPointA.x - pin.bitmap.width / 2f,
                    tmpPointA.y - pin.bitmap.height.toFloat(),
                    tmpPointA.x + pin.bitmap.width / 2f,
                    tmpPointA.y.toFloat()
                )
                if (hitRect.contains(e.x, e.y)) {
                    onPinTapped(pin.id, pin.point)
                    return true
                }
            }
            false
        }.getOrDefault(false)
    }
}

private fun safeGeoPoint(lat: Double, lng: Double): GeoPoint? {
    if (!lat.isFinite() || !lng.isFinite()) return null
    return GeoPoint(lat.coerceIn(-85.0, 85.0), lng.coerceIn(-180.0, 180.0))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    roomCode: String,
    members: List<RoomMember>,
    isLocationSharing: Boolean,
    initialFocusMemberId: String? = null,
    focusedPin: FocusedLocationPin? = null,
    themeMode: ThemeMode,
    snackbarMessage: String?,
    onSnackbarConsumed: () -> Unit,
    onBack: () -> Unit,
    onToggleLocationSharing: (Boolean) -> Unit,
    onSendCurrentLocationToChat: () -> Unit,
    onOpenAvatarEditor: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val systemDark = isSystemInDarkTheme()
    var darkMapMode by remember(themeMode, systemDark) {
        mutableStateOf(
            when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> systemDark
            }
        )
    }

    val membersWithLocation = remember(members) {
        members.filter { member ->
            val loc = member.location
            member.isLocationSharing && loc != null && loc.latitude.isFinite() && loc.longitude.isFinite()
        }
    }
    val onlineCount = remember(members) { members.count { it.isOnline } }
    val meMember = remember(members) { members.firstOrNull { it.isMe } }

    var selectedMemberId by remember(initialFocusMemberId) { mutableStateOf(initialFocusMemberId) }
    var hasAutoCentered by remember { mutableStateOf(false) }

    val selectedMember = remember(membersWithLocation, selectedMemberId) {
        membersWithLocation.firstOrNull { it.deviceId == selectedMemberId }
    }

    LaunchedEffect(snackbarMessage) {
        if (!snackbarMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMessage)
            onSnackbarConsumed()
        }
    }

    // Create and configure MapView once per screen entry, after osmdroid Configuration is loaded
    val mapView = remember(context) {
        val appCtx = context.applicationContext
        val cfg = Configuration.getInstance()
        runCatching {
            cfg.load(appCtx, appCtx.getSharedPreferences("osmdroid_prefs", Context.MODE_PRIVATE))
            cfg.userAgentValue = appCtx.packageName
            val cacheBase = File(appCtx.cacheDir, "osmdroid").apply { mkdirs() }
            cfg.osmdroidBasePath = cacheBase
            cfg.osmdroidTileCache = File(cacheBase, "tiles").apply { mkdirs() }
        }

        MapView(context).apply {
            // Prevent temporary Compose view detachments from destroying MapView internals!
            setDestroyMode(false)
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 3.0
            maxZoomLevel = 19.5
            controller.setZoom(5.5)
            controller.setCenter(GeoPoint(46.603354, 1.888334))
        }
    }

    val currentSelectCallback by rememberUpdatedState<(String?, GeoPoint) -> Unit> { memberId, geoPoint ->
        if (memberId != null) {
            selectedMemberId = memberId
        }
        mapView.post {
            runCatching {
                mapView.controller.animateTo(geoPoint)
            }
        }
    }

    val pinsOverlay = remember(mapView, density) {
        SenaPinsOverlay(density = density) { memberId, point ->
            currentSelectCallback(memberId, point)
        }.also { overlay ->
            mapView.overlays.add(overlay)
        }
    }

    // Pre-render and cache marker bitmaps cleanly in Compose remember
    val renderedPins = remember(membersWithLocation, selectedMemberId, focusedPin, density) {
        buildList {
            focusedPin?.let { pin ->
                val geo = safeGeoPoint(pin.latitude, pin.longitude)
                if (geo != null) {
                    val pinAvatar = pin.avatar ?: AvatarConfig.defaultForSeed(pin.senderName)
                    val bmp = AvatarRenderer.renderMapMarkerBitmap(
                        config = pinAvatar.copy(moodEmoji = "📍"),
                        displayName = pin.label.ifBlank { pin.senderName },
                        isOnline = true,
                        isSelected = true,
                        density = density
                    )
                    add(RenderedMapPin(id = null, point = geo, bitmap = bmp))
                }
            }

            // Draw non-selected members first, selected member last so it sits on top
            val ordered = membersWithLocation.sortedBy { it.deviceId == selectedMemberId }
            ordered.forEach { member ->
                val loc = member.location ?: return@forEach
                val geo = safeGeoPoint(loc.latitude, loc.longitude) ?: return@forEach
                val isSel = member.deviceId == selectedMemberId
                val bmp = AvatarRenderer.renderMapMarkerBitmap(
                    config = member.avatar,
                    displayName = if (member.isMe) "${member.displayName} (Toi)" else member.displayName,
                    isOnline = member.isOnline,
                    isSelected = isSel,
                    density = density
                )
                add(RenderedMapPin(id = member.deviceId, point = geo, bitmap = bmp))
            }
        }
    }

    val connectionSegment = remember(meMember, selectedMember, membersWithLocation) {
        val myLoc = meMember?.takeIf { it.isLocationSharing }?.location
        val peerLoc = (selectedMember?.takeIf { !it.isMe } ?: membersWithLocation.firstOrNull { !it.isMe })?.location
        if (myLoc != null && peerLoc != null) {
            val start = safeGeoPoint(myLoc.latitude, myLoc.longitude)
            val end = safeGeoPoint(peerLoc.latitude, peerLoc.longitude)
            if (start != null && end != null) start to end else null
        } else {
            null
        }
    }

    // Manage MapView lifecycle safely
    DisposableEffect(lifecycleOwner, mapView) {
        runCatching { mapView.onResume() }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> runCatching { mapView.onResume() }
                Lifecycle.Event.ON_PAUSE -> runCatching { mapView.onPause() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching {
                mapView.onPause()
                mapView.onDetach()
            }
        }
    }

    fun moveCameraToPoint(point: GeoPoint, zoom: Double = 15.5) {
        mapView.post {
            runCatching {
                mapView.controller.setZoom(zoom)
                mapView.controller.animateTo(point)
            }
        }
    }

    fun fitAllPins() {
        val points = buildList {
            membersWithLocation.forEach { m ->
                m.location?.let { loc ->
                    safeGeoPoint(loc.latitude, loc.longitude)?.let { add(it) }
                }
            }
            focusedPin?.let { pin ->
                safeGeoPoint(pin.latitude, pin.longitude)?.let { add(it) }
            }
        }
        when {
            points.isEmpty() -> Unit
            points.size == 1 -> moveCameraToPoint(points.first(), 15.5)
            else -> {
                mapView.post {
                    runCatching {
                        val box = BoundingBox.fromGeoPoints(points)
                        if (box.diagonalLengthInMeters < 35.0 || mapView.width <= 0 || mapView.height <= 0) {
                            mapView.controller.setZoom(16.0)
                            mapView.controller.animateTo(points.first())
                        } else {
                            mapView.zoomToBoundingBox(box, true, (88 * density).toInt())
                        }
                    }
                }
            }
        }
    }

    // Auto-center once when first location or focused pin becomes available
    LaunchedEffect(membersWithLocation.size, focusedPin, initialFocusMemberId) {
        if (hasAutoCentered) return@LaunchedEffect

        val targetMember = initialFocusMemberId?.let { id ->
            membersWithLocation.firstOrNull { it.deviceId == id }
        }
        val focusedGeo = focusedPin?.let { safeGeoPoint(it.latitude, it.longitude) }
        val targetGeo = targetMember?.location?.let { safeGeoPoint(it.latitude, it.longitude) }

        when {
            focusedGeo != null -> {
                moveCameraToPoint(focusedGeo, 15.5)
                hasAutoCentered = true
            }
            targetGeo != null -> {
                moveCameraToPoint(targetGeo, 15.5)
                hasAutoCentered = true
            }
            membersWithLocation.isNotEmpty() -> {
                fitAllPins()
                hasAutoCentered = true
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Carte • $roomCode",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$onlineCount en ligne • ${membersWithLocation.size} sur la carte",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    Surface(
                        color = if (isLocationSharing) {
                            Color(0xFF2ECC71).copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { onToggleLocationSharing(!isLocationSharing) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (isLocationSharing) Icons.Rounded.LocationOn else Icons.Rounded.LocationOff,
                                contentDescription = null,
                                tint = if (isLocationSharing) Color(0xFF2ECC71) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isLocationSharing) "En direct" else "Partager",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isLocationSharing) Color(0xFF229954) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(onClick = onOpenAvatarEditor) {
                        Icon(Icons.Rounded.Face, contentDescription = "Personnaliser mon avatar")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Interactive OpenStreetMap View
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { mapView },
                update = { view ->
                    runCatching {
                        view.overlayManager.tilesOverlay.setColorFilter(
                            if (darkMapMode) TilesOverlay.INVERT_COLORS else null
                        )
                        pinsOverlay.pins = renderedPins
                        pinsOverlay.connectionSegment = connectionSegment
                        if (!view.overlays.contains(pinsOverlay)) {
                            view.overlays.add(pinsOverlay)
                        }
                        view.postInvalidate()
                    }
                }
            )

            // Right-side Floating Map Action Buttons
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = { darkMapMode = !darkMapMode },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Icon(Icons.Rounded.Contrast, contentDescription = "Mode carte clair/sombre")
                }

                SmallFloatingActionButton(
                    onClick = { fitAllPins() },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Icon(Icons.Rounded.ZoomOutMap, contentDescription = "Voir tout le monde")
                }

                SmallFloatingActionButton(
                    onClick = {
                        val myLoc = meMember?.takeIf { it.isLocationSharing }?.location
                        val geo = myLoc?.let { safeGeoPoint(it.latitude, it.longitude) }
                        if (meMember != null && geo != null) {
                            selectedMemberId = meMember.deviceId
                            moveCameraToPoint(geo, 16.0)
                        } else {
                            onToggleLocationSharing(true)
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = "Centrer sur ma position")
                }

                SmallFloatingActionButton(
                    onClick = onSendCurrentLocationToChat,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Icon(Icons.Rounded.AddLocationAlt, contentDescription = "Envoyer ma position dans le chat")
                }
            }

            // Bottom Interactive Overlay: Selected Member Card + Members Strip
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (selectedMember != null && selectedMember.location != null) {
                    val loc = selectedMember.location
                    val myLoc = meMember?.takeIf { it.isLocationSharing }?.location
                    val distanceLabel = if (!selectedMember.isMe && myLoc != null) {
                        LocationSharingManager.formatDistanceBetween(
                            myLoc.latitude,
                            myLoc.longitude,
                            loc.latitude,
                            loc.longitude
                        )
                    } else {
                        null
                    }
                    SelectedMemberMapCard(
                        member = selectedMember,
                        distanceLabel = distanceLabel,
                        onOpenExternalMaps = {
                            openExternalMaps(context, loc.latitude, loc.longitude, selectedMember.displayName)
                        },
                        onCustomizeSelf = onOpenAvatarEditor
                    )
                } else if (membersWithLocation.isEmpty() && focusedPin == null) {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Personne sur la carte",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Active le partage en direct pour afficher ton avatar personnalisé sur la carte.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { onToggleLocationSharing(true) },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text("Activer")
                            }
                        }
                    }
                }

                // Horizontal carousel of room members (tap to jump to their avatar on map!)
                if (members.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(members, key = { it.deviceId }) { member ->
                            val isSelected = member.deviceId == selectedMemberId
                            val memberLoc = member.location
                            val hasLoc = member.isLocationSharing && memberLoc != null
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
                                },
                                shadowElevation = 3.dp,
                                modifier = Modifier
                                    .border(
                                        width = if (isSelected) 2.dp else 0.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable {
                                        val geo = memberLoc?.let { safeGeoPoint(it.latitude, it.longitude) }
                                        if (hasLoc && geo != null) {
                                            selectedMemberId = member.deviceId
                                            moveCameraToPoint(geo, 15.5)
                                        } else if (member.isMe) {
                                            onToggleLocationSharing(true)
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SenaAvatar(
                                        config = member.avatar,
                                        size = 34.dp,
                                        showOnlineDot = true,
                                        isOnline = member.isOnline
                                    )
                                    Column {
                                        Text(
                                            text = if (member.isMe) "${member.displayName} (Toi)" else member.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = when {
                                                hasLoc -> "📍 Position en direct"
                                                member.isOnline -> "En ligne • Position masquée"
                                                else -> "Hors ligne"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (hasLoc) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedMemberMapCard(
    member: RoomMember,
    distanceLabel: String?,
    onOpenExternalMaps: () -> Unit,
    onCustomizeSelf: () -> Unit
) {
    val loc = member.location ?: return
    val updatedLabel = remember(loc.updatedAt) {
        LocationSharingManager.formatRelativeTime(loc.updatedAt)
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SenaAvatar(
                config = member.avatar,
                size = 52.dp,
                showOnlineDot = true,
                isOnline = member.isOnline,
                borderColor = MaterialTheme.colorScheme.primary
            )

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (member.isMe) "${member.displayName} (Toi)" else member.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (member.avatar.moodEmoji.isNotBlank()) {
                        Text(text = member.avatar.moodEmoji)
                    }
                }

                if (member.avatar.statusText.isNotBlank()) {
                    Text(
                        text = member.avatar.statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val metaText = buildString {
                    if (distanceLabel != null) {
                        append("À $distanceLabel • ")
                    }
                    append("Mis à jour $updatedLabel")
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (member.isMe) {
                FilledTonalIconButton(onClick = onCustomizeSelf) {
                    Icon(Icons.Rounded.Face, contentDescription = "Modifier mon avatar")
                }
            } else {
                FilledTonalButton(
                    onClick = onOpenExternalMaps,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Y aller")
                }
            }
        }
    }
}

private fun openExternalMaps(context: Context, lat: Double, lng: Double, label: String) {
    val encodedLabel = Uri.encode(label)
    val uri = Uri.parse(
        String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", lat, lng, lat, lng, encodedLabel)
    )
    val intent = Intent(Intent.ACTION_VIEW, uri)
    runCatching { context.startActivity(intent) }
}
