package com.familyhub.display.ui.photos

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.familyhub.display.data.model.ContentSource
import com.familyhub.display.data.model.PhotoItem
import com.familyhub.display.data.model.FamilyMember
import com.familyhub.display.ui.viewmodel.AgendaItem
import com.familyhub.display.ui.viewmodel.PhotoViewModel
import com.familyhub.display.ui.viewmodel.TodayAgendaUiState
import com.familyhub.display.ui.viewmodel.WeatherUiState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlinx.coroutines.delay

@Composable
fun PhotoSlideshowScreen(
    viewModel: PhotoViewModel,
    defaultDurationSeconds: Int,
    showClockWeatherOverlay: Boolean = true,
    kenBurnsEnabled: Boolean = true,
    weather: WeatherUiState = WeatherUiState(),
    showTodayAgenda: Boolean = true,
    todayAgenda: TodayAgendaUiState = TodayAgendaUiState(),
    members: List<FamilyMember> = emptyList(),
    onToggleAgendaItemDone: (AgendaItem) -> Unit = {},
    onSetAgendaDismissed: (Boolean) -> Unit = {},
    onDoubleTapToCalendar: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val photos = uiState.photos
    val currentPhoto = photos.getOrNull(uiState.currentIndex)
    val durationSeconds = (currentPhoto?.displayDurationSeconds ?: defaultDurationSeconds).coerceAtLeast(3)

    LaunchedEffect(uiState.currentIndex, photos.size) {
        if (photos.isEmpty()) return@LaunchedEffect
        delay(durationSeconds * 1000L)
        viewModel.advancePhoto()
    }

    // Gentle Ken Burns zoom effect per slide
    val zoomAnim = remember { Animatable(1f) }
    LaunchedEffect(uiState.currentIndex, kenBurnsEnabled, durationSeconds) {
        zoomAnim.snapTo(1f)
        if (kenBurnsEnabled) {
            zoomAnim.animateTo(
                targetValue = 1.07f,
                animationSpec = tween(
                    durationMillis = durationSeconds * 1000,
                    easing = LinearEasing,
                ),
            )
        }
    }

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(showClockWeatherOverlay) {
        if (!showClockWeatherOverlay) return@LaunchedEffect
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(15_000L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onDoubleTapToCalendar() })
            }
            .pointerInput(photos.size) {
                var totalDrag = 0f
                val swipeThreshold = 48.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        totalDrag += dragAmount
                        change.consume()
                    },
                    onDragEnd = {
                        if (abs(totalDrag) >= swipeThreshold) {
                            if (totalDrag < 0) viewModel.advancePhoto() else viewModel.previousPhoto()
                        }
                    },
                )
            }
            .background(Color.Black),
    ) {
        if (photos.isEmpty()) {
            EmptyPhotosState(onAddPhoto = viewModel::showAddDialog)
        } else {
            Crossfade(
                targetState = uiState.currentIndex,
                animationSpec = tween(durationMillis = 700),
                label = "photo_crossfade",
            ) { index ->
                val photo = photos.getOrNull(index) ?: return@Crossfade
                Box(modifier = Modifier.fillMaxSize()) {
                    // Blurred ambient backdrop so portrait photos never leave harsh black bars
                    AsyncImage(
                        model = photo.uri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(28.dp),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.38f)),
                    )
                    // Foreground image with full framing + subtle Ken Burns motion
                    AsyncImage(
                        model = photo.uri,
                        contentDescription = photo.caption.ifBlank { "Family photo" },
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val scale = if (kenBurnsEnabled) zoomAnim.value else 1f
                                scaleX = scale
                                scaleY = scale
                            },
                    )
                }
            }

            if (showClockWeatherOverlay) {
                AmbientClockWeatherOverlay(
                    nowMillis = nowMillis,
                    weather = weather,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(24.dp),
                )
            }

            if (showTodayAgenda && todayAgenda.totalCount > 0) {
                val agendaModifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 68.dp, end = 24.dp)
                if (todayAgenda.dismissed) {
                    TodayAgendaChip(
                        agenda = todayAgenda,
                        onClick = { onSetAgendaDismissed(false) },
                        modifier = agendaModifier,
                    )
                } else {
                    TodayAgendaPanel(
                        agenda = todayAgenda,
                        members = members,
                        onToggleDone = onToggleAgendaItemDone,
                        onClose = { onSetAgendaDismissed(true) },
                        modifier = agendaModifier,
                    )
                }
            }

            if (!currentPhoto?.caption.isNullOrBlank()) {
                Card(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(24.dp)
                        .fillMaxWidth(0.45f),
                    colors = CardDefaults.cardColors(
                        containerColor = Color.Black.copy(alpha = 0.65f),
                    ),
                ) {
                    Text(
                        text = currentPhoto?.caption.orEmpty(),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Text(
                text = "Swipe for next photo  •  Double tap for calendar",
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 20.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }

    if (uiState.showAddDialog) {
        PhotoEditorDialog(
            initialPhoto = uiState.editingPhoto,
            defaultDurationSeconds = defaultDurationSeconds,
            onDismiss = viewModel::dismissDialog,
            onSave = viewModel::savePhoto,
            onDelete = viewModel::deletePhoto,
        )
    }
}

@Composable
private fun AmbientClockWeatherOverlay(
    nowMillis: Long,
    weather: WeatherUiState,
    modifier: Modifier = Modifier,
) {
    val zoned = remember(nowMillis) {
        Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault())
    }
    val timeText = remember(zoned) {
        zoned.format(DateTimeFormatter.ofPattern("h:mm a"))
    }
    val dateText = remember(zoned) {
        zoned.format(DateTimeFormatter.ofPattern("EEEE, MMM d"))
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.Black.copy(alpha = 0.58f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = timeText,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = dateText,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.9f),
            )
            val snapshot = weather.snapshot
            val error = weather.errorMessage
            when {
                snapshot != null -> Text(
                    text = buildString {
                        append("${snapshot.temperatureLabel} • ${snapshot.conditionLabel}")
                        if (snapshot.locationName.isNotBlank()) {
                            append(" • ${snapshot.locationName}")
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                )
                error != null -> Text(
                    text = if (weather.isLoading) "Weather: retrying… ($error)" else "Weather unavailable: $error",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFFCC80),
                    modifier = Modifier.widthIn(max = 360.dp),
                )
                else -> Text(
                    text = "Locating weather…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun EmptyPhotosState(onAddPhoto: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Add photos to start the slideshow",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = onAddPhoto) {
            Text("Add photo")
        }
    }
}

@Composable
private fun PhotoEditorDialog(
    initialPhoto: PhotoItem?,
    defaultDurationSeconds: Int,
    onDismiss: () -> Unit,
    onSave: (PhotoItem) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var uri by remember(initialPhoto) { mutableStateOf(initialPhoto?.uri.orEmpty()) }
    var caption by remember(initialPhoto) { mutableStateOf(initialPhoto?.caption.orEmpty()) }
    var duration by remember(initialPhoto) {
        mutableIntStateOf(initialPhoto?.displayDurationSeconds ?: defaultDurationSeconds)
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { pickedUri: Uri? ->
        pickedUri?.let { uri = it.toString() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialPhoto == null) "Add photo" else "Edit photo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = uri,
                    onValueChange = { uri = it },
                    label = { Text("Image URI or URL") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    label = { Text("Caption") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Display duration: ${duration}s")
                Slider(
                    value = duration.toFloat(),
                    onValueChange = { duration = it.toInt() },
                    valueRange = 3f..60f,
                    steps = 57,
                )
                FilledTonalButton(
                    onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                ) {
                    Text("Pick from device")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (uri.isBlank()) return@Button
                    onSave(
                        PhotoItem(
                            id = initialPhoto?.id ?: 0L,
                            uri = uri.trim(),
                            caption = caption.trim(),
                            displayDurationSeconds = duration,
                            sortOrder = initialPhoto?.sortOrder ?: 0,
                            source = initialPhoto?.source ?: ContentSource.LOCAL,
                            remoteId = initialPhoto?.remoteId,
                        ),
                    )
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (initialPhoto != null) {
                    TextButton(onClick = { onDelete(initialPhoto.id) }) {
                        Text("Delete")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}
