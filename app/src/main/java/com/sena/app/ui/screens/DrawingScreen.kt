package com.sena.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sena.app.util.GallerySaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class DrawStroke(
    val points: List<Offset>,
    val color: Color,
    val strokeWidth: Float,
    val isEraser: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrawingScreen(
    onBack: () -> Unit,
    onSendDrawing: (caption: String, imageBytes: ByteArray) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val brushColors = remember {
        listOf(
            Color(0xFF1A1926),
            Color(0xFFFFFFFF),
            Color(0xFFFF3B5C),
            Color(0xFFFF7A2F),
            Color(0xFFFFCA28),
            Color(0xFF2ECC71),
            Color(0xFF00BCD4),
            Color(0xFF2979FF),
            Color(0xFF6B5CE7),
            Color(0xFFAB47BC),
            Color(0xFFFF80AB),
            Color(0xFF795548)
        )
    }

    val canvasBackgrounds = remember {
        listOf(
            Color(0xFFFFFFFF),
            Color(0xFFFFF8E7),
            Color(0xFFFFECF2),
            Color(0xFFEBF5FF),
            Color(0xFF1E1D2B)
        )
    }

    val strokes = remember { mutableStateListOf<DrawStroke>() }
    var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var selectedColor by remember { mutableStateOf(brushColors.first()) }
    var bgIndex by remember { mutableIntStateOf(0) }
    var strokeWidth by remember { mutableFloatStateOf(12f) }
    var isEraser by remember { mutableStateOf(false) }
    var caption by remember { mutableStateOf("") }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var isExporting by remember { mutableStateOf(false) }

    val canvasBg = canvasBackgrounds[bgIndex]

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Nouveau dessin", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
                        },
                        enabled = strokes.isNotEmpty()
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Annuler")
                    }
                    IconButton(
                        onClick = { strokes.clear() },
                        enabled = strokes.isNotEmpty()
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Tout effacer")
                    }
                    IconButton(
                        onClick = {
                            if (strokes.isEmpty()) {
                                scope.launch { snackbarHostState.showSnackbar("Dessine quelque chose avant d'enregistrer !") }
                                return@IconButton
                            }
                            scope.launch {
                                val bmp = withContext(Dispatchers.Default) {
                                    renderDrawingBitmap(strokes.toList(), canvasSize, canvasBg)
                                }
                                val saved = withContext(Dispatchers.IO) {
                                    GallerySaver.saveBitmapToGallery(context, bmp)
                                }
                                snackbarHostState.showSnackbar(
                                    if (saved) "Dessin enregistré dans la galerie (Pictures/Sena)"
                                    else "Impossible d'enregistrer dans la galerie"
                                )
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = "Enregistrer")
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
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Drawing Canvas Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .aspectRatio(1f),
                shape = RoundedCornerShape(24.dp),
                shadowElevation = 3.dp,
                color = canvasBg
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                strokes.add(
                                    DrawStroke(
                                        points = listOf(offset, offset + Offset(0.5f, 0.5f)),
                                        color = selectedColor,
                                        strokeWidth = strokeWidth,
                                        isEraser = isEraser
                                    )
                                )
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    activePoints = listOf(offset)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    activePoints = activePoints + change.position
                                },
                                onDragEnd = {
                                    if (activePoints.isNotEmpty()) {
                                        strokes.add(
                                            DrawStroke(
                                                points = activePoints,
                                                color = selectedColor,
                                                strokeWidth = strokeWidth,
                                                isEraser = isEraser
                                            )
                                        )
                                    }
                                    activePoints = emptyList()
                                },
                                onDragCancel = {
                                    activePoints = emptyList()
                                }
                            )
                        }
                ) {
                    strokes.forEach { stroke ->
                        val drawColor = if (stroke.isEraser) canvasBg else stroke.color
                        drawStrokeOnCanvas(stroke.points, drawColor, stroke.strokeWidth)
                    }
                    if (activePoints.isNotEmpty()) {
                        val drawColor = if (isEraser) canvasBg else selectedColor
                        drawStrokeOnCanvas(activePoints, drawColor, strokeWidth)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Color Palette Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                brushColors.forEach { color ->
                    val isSelected = !isEraser && selectedColor == color
                    Box(
                        modifier = Modifier
                            .size(if (isSelected) 36.dp else 30.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = CircleShape
                            )
                            .clickable {
                                selectedColor = color
                                isEraser = false
                            }
                    )
                }
            }

            // Brush size + Eraser + Background color
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalIconButton(
                    onClick = { isEraser = !isEraser },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(
                        imageVector = if (isEraser) Icons.Rounded.AutoFixHigh else Icons.Rounded.Brush,
                        contentDescription = if (isEraser) "Gomme active" else "Pinceau actif",
                        tint = if (isEraser) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                    )
                }

                FilledTonalIconButton(
                    onClick = { bgIndex = (bgIndex + 1) % canvasBackgrounds.size },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FormatColorFill,
                        contentDescription = "Changer la couleur de fond"
                    )
                }

                Box(
                    modifier = Modifier
                        .size(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size((strokeWidth / 2f).coerceIn(4f, 24f).dp)
                            .clip(CircleShape)
                            .background(if (isEraser) MaterialTheme.colorScheme.outline else selectedColor)
                    )
                }

                Slider(
                    value = strokeWidth,
                    onValueChange = { strokeWidth = it },
                    valueRange = 4f..44f,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Caption + Send button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    placeholder = { Text("Ajouter un petit mot (optionnel)...") },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f)
                )

                FilledIconButton(
                    onClick = {
                        if (isExporting) return@FilledIconButton
                        if (strokes.isEmpty()) {
                            scope.launch { snackbarHostState.showSnackbar("Fais d'abord un petit dessin !") }
                            return@FilledIconButton
                        }
                        isExporting = true
                        scope.launch {
                            val bytes = withContext(Dispatchers.Default) {
                                val bmp = renderDrawingBitmap(strokes.toList(), canvasSize, canvasBg)
                                ByteArrayOutputStream().use { out ->
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 84, out)
                                    out.toByteArray()
                                }
                            }
                            isExporting = false
                            onSendDrawing(caption, bytes)
                        }
                    },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Envoyer le dessin")
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStrokeOnCanvas(
    points: List<Offset>,
    color: Color,
    width: Float
) {
    if (points.size == 1) {
        drawCircle(color = color, radius = width / 2f, center = points.first())
        return
    }
    val path = Path().apply {
        moveTo(points.first().x, points.first().y)
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            quadraticTo(prev.x, prev.y, (prev.x + curr.x) / 2f, (prev.y + curr.y) / 2f)
        }
        lineTo(points.last().x, points.last().y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun renderDrawingBitmap(
    strokes: List<DrawStroke>,
    canvasSize: IntSize,
    backgroundColor: Color,
    outputSize: Int = 900
): Bitmap {
    val bitmap = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    canvas.drawColor(backgroundColor.toArgb())

    val scaleX = outputSize.toFloat() / canvasSize.width.coerceAtLeast(1)
    val scaleY = outputSize.toFloat() / canvasSize.height.coerceAtLeast(1)
    val strokeScale = (scaleX + scaleY) / 2f

    val paint = AndroidPaint().apply {
        isAntiAlias = true
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
    }

    strokes.forEach { stroke ->
        paint.color = if (stroke.isEraser) backgroundColor.toArgb() else stroke.color.toArgb()
        paint.strokeWidth = stroke.strokeWidth * strokeScale

        if (stroke.points.size == 1) {
            val pt = stroke.points.first()
            paint.style = AndroidPaint.Style.FILL
            canvas.drawCircle(pt.x * scaleX, pt.y * scaleY, (stroke.strokeWidth * strokeScale) / 2f, paint)
            paint.style = AndroidPaint.Style.STROKE
        } else if (stroke.points.size > 1) {
            val path = AndroidPath().apply {
                val first = stroke.points.first()
                moveTo(first.x * scaleX, first.y * scaleY)
                for (i in 1 until stroke.points.size) {
                    val prev = stroke.points[i - 1]
                    val curr = stroke.points[i]
                    quadTo(
                        prev.x * scaleX,
                        prev.y * scaleY,
                        ((prev.x + curr.x) / 2f) * scaleX,
                        ((prev.y + curr.y) / 2f) * scaleY
                    )
                }
                val last = stroke.points.last()
                lineTo(last.x * scaleX, last.y * scaleY)
            }
            canvas.drawPath(path, paint)
        }
    }

    return bitmap
}
