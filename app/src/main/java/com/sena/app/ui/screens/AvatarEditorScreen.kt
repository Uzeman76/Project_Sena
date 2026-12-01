package com.sena.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sena.app.model.AvatarConfig
import com.sena.app.model.AvatarMode
import com.sena.app.util.AvatarRenderer
import com.sena.app.util.SenaAvatar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AvatarEditorScreen(
    initialAvatar: AvatarConfig,
    displayName: String,
    onBack: () -> Unit,
    onSave: (AvatarConfig) -> Unit
) {
    var draft by remember(initialAvatar) { mutableStateOf(initialAvatar) }
    val density = LocalDensity.current.density
    val safeName = displayName.ifBlank { "Moi" }

    val mapPinPreviewBitmap = remember(draft, safeName, density) {
        AvatarRenderer.renderMapMarkerBitmap(
            config = draft,
            displayName = safeName,
            isOnline = true,
            isSelected = true,
            density = density
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mon avatar", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val random = AvatarConfig.random(draft.mode)
                            draft = random.copy(statusText = draft.statusText)
                        }
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = "Aléatoire")
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = { onSave(draft) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .height(52.dp)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Enregistrer mon avatar",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Live Preview Card (Avatar + Map Pin preview)
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        SenaAvatar(
                            config = draft,
                            size = 96.dp,
                            showOnlineDot = true,
                            isOnline = true,
                            borderColor = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Profil",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(
                            bitmap = mapPinPreviewBitmap.asImageBitmap(),
                            contentDescription = "Aperçu sur la carte",
                            modifier = Modifier.height(106.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Sur la carte",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Mode selector: Personnage vs Mascotte
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = draft.mode == AvatarMode.CHARACTER,
                    onClick = { draft = draft.copy(mode = AvatarMode.CHARACTER) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.Rounded.Face, contentDescription = null, modifier = Modifier.size(18.dp)) }
                ) {
                    Text("Personnage")
                }
                SegmentedButton(
                    selected = draft.mode == AvatarMode.MASCOT,
                    onClick = { draft = draft.copy(mode = AvatarMode.MASCOT) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Rounded.EmojiEmotions, contentDescription = null, modifier = Modifier.size(18.dp)) }
                ) {
                    Text("Mascotte")
                }
            }

            // Background color
            EditorSectionTitle("Couleur de fond")
            ColorCircleRow(
                colors = AvatarConfig.BG_COLORS,
                selectedIndex = draft.bgColorIndex,
                onSelect = { draft = draft.copy(bgColorIndex = it) }
            )

            if (draft.mode == AvatarMode.CHARACTER) {
                EditorSectionTitle("Teint / Peau")
                ColorCircleRow(
                    colors = AvatarConfig.SKIN_COLORS,
                    selectedIndex = draft.skinColorIndex,
                    onSelect = { draft = draft.copy(skinColorIndex = it) }
                )

                EditorSectionTitle("Coiffure")
                ChipSelectorRow(
                    labels = AvatarConfig.HAIR_STYLE_LABELS,
                    selectedIndex = draft.hairStyleIndex,
                    onSelect = { draft = draft.copy(hairStyleIndex = it) }
                )

                if (draft.hairStyleIndex != 0) {
                    EditorSectionTitle("Couleur des cheveux")
                    ColorCircleRow(
                        colors = AvatarConfig.HAIR_COLORS,
                        selectedIndex = draft.hairColorIndex,
                        onSelect = { draft = draft.copy(hairColorIndex = it) }
                    )
                }

                EditorSectionTitle("Couleur du haut")
                ColorCircleRow(
                    colors = AvatarConfig.SHIRT_COLORS,
                    selectedIndex = draft.shirtColorIndex,
                    onSelect = { draft = draft.copy(shirtColorIndex = it) }
                )

                EditorSectionTitle("Yeux")
                ChipSelectorRow(
                    labels = AvatarConfig.EYE_STYLE_LABELS,
                    selectedIndex = draft.eyeStyleIndex,
                    onSelect = { draft = draft.copy(eyeStyleIndex = it) }
                )

                EditorSectionTitle("Bouche")
                ChipSelectorRow(
                    labels = AvatarConfig.MOUTH_STYLE_LABELS,
                    selectedIndex = draft.mouthStyleIndex,
                    onSelect = { draft = draft.copy(mouthStyleIndex = it) }
                )

                EditorSectionTitle("Accessoire")
                ChipSelectorRow(
                    labels = AvatarConfig.ACCESSORY_LABELS,
                    selectedIndex = draft.accessoryIndex,
                    onSelect = { draft = draft.copy(accessoryIndex = it) }
                )
            } else {
                EditorSectionTitle("Choisis ta mascotte")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AvatarConfig.MASCOT_EMOJIS.forEach { emoji ->
                        val selected = draft.mascotEmoji == emoji
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { draft = draft.copy(mascotEmoji = emoji) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = emoji, fontSize = 24.sp)
                        }
                    }
                }
            }

            // Mood bubble shown above avatar on the interactive map
            EditorSectionTitle("Bulle d'humeur sur la carte")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AvatarConfig.MOOD_EMOJIS.forEach { mood ->
                    val selected = draft.moodEmoji == mood
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                shape = CircleShape
                            )
                            .clickable { draft = draft.copy(moodEmoji = mood) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mood.ifBlank { "—" },
                            fontSize = if (mood.isBlank()) 16.sp else 20.sp
                        )
                    }
                }
            }

            // Short status text shown on the map & members list
            EditorSectionTitle("Statut court (optionnel)")
            OutlinedTextField(
                value = draft.statusText,
                onValueChange = { draft = draft.copy(statusText = it.take(32)) },
                placeholder = { Text("Ex : En balade, Au café, À la maison...") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun EditorSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun ColorCircleRow(
    colors: List<Int>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        colors.forEachIndexed { index, colorInt ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .size(if (selected) 40.dp else 34.dp)
                    .clip(CircleShape)
                    .background(Color(colorInt))
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        shape = CircleShape
                    )
                    .clickable { onSelect(index) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipSelectorRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        labels.forEachIndexed { index, label ->
            FilterChip(
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
                label = { Text(label) }
            )
        }
    }
}
