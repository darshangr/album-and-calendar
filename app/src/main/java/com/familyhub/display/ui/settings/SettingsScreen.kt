package com.familyhub.display.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.familyhub.display.data.google.GoogleAccountState
import com.familyhub.display.data.model.FamilyMember
import com.familyhub.display.data.remote.WeatherResult
import com.familyhub.display.data.remote.WeatherService
import com.familyhub.display.data.settings.AppSettings
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    googleAccount: GoogleAccountState,
    members: List<FamilyMember>,
    onBack: () -> Unit,
    onSave: (AppSettings) -> Unit,
    onSync: () -> Unit,
    onSwitchToPhotosNow: (AppSettings) -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit,
    onLockToApp: () -> Unit,
    onAddMember: (String) -> Unit,
    onDeleteMember: (Long) -> Unit,
    onRecolorMember: (FamilyMember) -> Unit,
    onTestReminder: () -> Unit = {},
) {
    // Not keyed on `settings`: background writes (e.g. lastSyncEpochMillis after a sync) must not wipe unsaved edits.
    var draft by remember { mutableStateOf(settings) }
    var newMemberName by remember { mutableStateOf("") }
    var showDiscardDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var weatherCheckMessage by remember { mutableStateOf<String?>(null) }
    var isCheckingWeather by remember { mutableStateOf(false) }

    val pendingSettings = draft.copy(lastSyncEpochMillis = settings.lastSyncEpochMillis)
    val hasUnsavedChanges = pendingSettings != settings

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Save changes?") },
            text = { Text("You have unsaved settings changes.") },
            confirmButton = {
                Button(onClick = {
                    showDiscardDialog = false
                    onSave(pendingSettings)
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    onBack()
                }) { Text("Discard") }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = { if (hasUnsavedChanges) showDiscardDialog = true else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(4.dp))

            SectionTitle("Google account & two-way sync")
            if (googleAccount.isSignedIn) {
                Text(
                    text = "Signed in as ${googleAccount.email ?: googleAccount.displayName ?: "Google account"}",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = "Calendar syncs from this account. Photos come from shared Google Drive folders.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Two-way Google Calendar sync (push tablet edits to Google)",
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = draft.twoWayGoogleSync,
                        onCheckedChange = { draft = draft.copy(twoWayGoogleSync = it) },
                    )
                }
                OutlinedTextField(
                    value = draft.driveFolderId,
                    onValueChange = { draft = draft.copy(driveFolderId = it) },
                    label = { Text("Google Drive photo folders (one link/ID per line)") },
                    placeholder = { Text("https://drive.google.com/drive/folders/…") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Paste one or more Drive folder links (one per line). Subfolders are " +
                        "included automatically, so you can also point at a single parent folder. " +
                        "Share each folder with this account. Images are downloaded and cached for " +
                        "the slideshow; new photos appear on the next sync.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onSignOutGoogle, modifier = Modifier.fillMaxWidth()) {
                    Text("Sign out")
                }
            } else {
                Text(
                    text = "Sign in with your family Gmail account to sync Google Calendar events and " +
                        "photos from a shared Google Drive folder.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onSignInWithGoogle, modifier = Modifier.fillMaxWidth()) {
                    Text("Sign in with Google")
                }
            }

            SectionTitle("Apple iCloud / Outlook / Cozi calendars (.ics)")
            OutlinedTextField(
                value = draft.icsCalendarUrls,
                onValueChange = { draft = draft.copy(icsCalendarUrls = it) },
                label = { Text("iCalendar (.ics or webcal://) feed URLs (one per line)") },
                placeholder = { Text("webcal://p12-caldav.icloud.com/published/2/…") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "Paste shared .ics or webcal:// links from Apple iCloud, Microsoft Outlook, " +
                    "Yahoo, or Cozi (one per line). Events merge directly onto the family calendar " +
                    "with no backend required.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SectionTitle("Family members")
            Text(
                text = "Add each family member. When adding an event or chore you can assign it to a " +
                    "member (color-coded) or leave it as a general/family item.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            members.forEach { member ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(member.colorArgb))
                            .clickable { onRecolorMember(member) },
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(member.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Recolor",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { onRecolorMember(member) }
                            .padding(horizontal = 8.dp),
                    )
                    IconButton(onClick = { onDeleteMember(member.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove ${member.name}")
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = newMemberName,
                    onValueChange = { newMemberName = it },
                    label = { Text("Add family member") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        onAddMember(newMemberName)
                        newMemberName = ""
                    },
                    enabled = newMemberName.isNotBlank(),
                ) {
                    Text("Add")
                }
            }

            SectionTitle("Voice alerts & event reminders")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Speak upcoming event reminders aloud (TTS)")
                Switch(
                    checked = draft.voiceRemindersEnabled,
                    onCheckedChange = { draft = draft.copy(voiceRemindersEnabled = it) },
                )
            }
            Text("Remind before event starts: ${draft.reminderLeadMinutes} min")
            Slider(
                value = draft.reminderLeadMinutes.toFloat(),
                onValueChange = { draft = draft.copy(reminderLeadMinutes = it.toInt()) },
                valueRange = 5f..60f,
                steps = 10,
            )
            OutlinedButton(
                onClick = onTestReminder,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Test voice & screen reminder")
            }

            SectionTitle("Chores & rewards")
            Text("Stars required per reward milestone: ${draft.choreRewardGoalPoints} ⭐")
            Slider(
                value = draft.choreRewardGoalPoints.toFloat(),
                onValueChange = { draft = draft.copy(choreRewardGoalPoints = it.toInt()) },
                valueRange = 5f..100f,
                steps = 18,
            )

            SectionTitle("Display & photo frame")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Default to weekly view (off = monthly)")
                Switch(
                    checked = draft.weeklyViewDefault,
                    onCheckedChange = { draft = draft.copy(weeklyViewDefault = it) },
                )
            }
            Text("Switch to photos after inactivity: ${draft.calendarIdleTimeoutMinutes} min")
            Slider(
                value = draft.calendarIdleTimeoutMinutes.toFloat(),
                onValueChange = { draft = draft.copy(calendarIdleTimeoutMinutes = it.toInt()) },
                valueRange = 1f..60f,
                steps = 58,
            )

            Text("Default photo duration: ${draft.defaultPhotoDurationSeconds} sec")
            Slider(
                value = draft.defaultPhotoDurationSeconds.toFloat(),
                onValueChange = { draft = draft.copy(defaultPhotoDurationSeconds = it.toInt()) },
                valueRange = 3f..60f,
                steps = 57,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Show clock, date & live weather on photo slideshow")
                Switch(
                    checked = draft.photoClockWeatherOverlay,
                    onCheckedChange = { draft = draft.copy(photoClockWeatherOverlay = it) },
                )
            }
            if (draft.photoClockWeatherOverlay) {
                OutlinedTextField(
                    value = draft.weatherCity,
                    onValueChange = { draft = draft.copy(weatherCity = it) },
                    label = { Text("Weather city (leave blank for auto-detect)") },
                    placeholder = { Text("e.g. Chicago, Austin, Seattle") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        enabled = !isCheckingWeather,
                        onClick = {
                            isCheckingWeather = true
                            weatherCheckMessage = "Checking…"
                            scope.launch {
                                weatherCheckMessage = when (
                                    val result = WeatherService.fetchWeather(context, draft.weatherCity)
                                ) {
                                    is WeatherResult.Success -> with(result.snapshot) {
                                        "✓ $temperatureLabel • $conditionLabel" +
                                            if (locationName.isNotBlank()) " • $locationName" else ""
                                    }
                                    is WeatherResult.Failure -> "✗ ${result.reason}"
                                }
                                isCheckingWeather = false
                            }
                        },
                    ) {
                        Text("Check weather")
                    }
                    weatherCheckMessage?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (message.startsWith("✗")) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Show today's events & to-dos on photo slideshow")
                Switch(
                    checked = draft.photoTodayAgendaOverlay,
                    onCheckedChange = { draft = draft.copy(photoTodayAgendaOverlay = it) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Gentle photo zoom motion (Ken Burns effect)")
                Switch(
                    checked = draft.photoKenBurnsEnabled,
                    onCheckedChange = { draft = draft.copy(photoKenBurnsEnabled = it) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Keep screen on while plugged in")
                Switch(
                    checked = draft.keepScreenOn,
                    onCheckedChange = { draft = draft.copy(keepScreenOn = it) },
                )
            }

            SectionTitle("Fullscreen (kiosk)")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Hide status & navigation bars")
                Switch(
                    checked = draft.immersiveFullscreen,
                    onCheckedChange = { draft = draft.copy(immersiveFullscreen = it) },
                )
            }
            Text(
                text = "Hides the top notification bar and bottom buttons for a clean wall display. " +
                    "To fully lock the tablet to this app, use \"Lock to this app\" below (Android " +
                    "screen pinning — you can exit by holding Back + Recents).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onLockToApp, modifier = Modifier.fillMaxWidth()) {
                Text("Lock to this app (screen pinning)")
            }

            SectionTitle("Night sleep")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Sleep the screen at night")
                Switch(
                    checked = draft.nightSleepEnabled,
                    onCheckedChange = { draft = draft.copy(nightSleepEnabled = it) },
                )
            }
            if (draft.nightSleepEnabled) {
                Text("Sleep at: %02d:00".format(draft.sleepStartHour % 24))
                Slider(
                    value = draft.sleepStartHour.toFloat(),
                    onValueChange = { draft = draft.copy(sleepStartHour = it.toInt()) },
                    valueRange = 0f..23f,
                    steps = 22,
                )
                Text("Wake at: %02d:00".format(draft.wakeHour % 24))
                Slider(
                    value = draft.wakeHour.toFloat(),
                    onValueChange = { draft = draft.copy(wakeHour = it.toInt()) },
                    valueRange = 0f..23f,
                    steps = 22,
                )
                Text(
                    text = "The screen goes dark during these hours. Tap it to wake for 5 minutes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionTitle("Custom cloud sync (optional)")
            Text(
                text = "Used only when Google is not signed in.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = draft.cloudBaseUrl,
                onValueChange = { draft = draft.copy(cloudBaseUrl = it) },
                label = { Text("Cloud API base URL") },
                placeholder = { Text("https://api.example.com/v1/") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = draft.cloudApiKey,
                onValueChange = { draft = draft.copy(cloudApiKey = it) },
                label = { Text("API key") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Background sync interval: every ${draft.syncIntervalHours} hours")
            Slider(
                value = draft.syncIntervalHours.toFloat(),
                onValueChange = { draft = draft.copy(syncIntervalHours = it.toInt()) },
                valueRange = 1f..24f,
                steps = 22,
            )

            if (settings.lastSyncEpochMillis > 0L) {
                val formatted = Instant.ofEpochMilli(settings.lastSyncEpochMillis)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a"))
                Text(
                    text = "Last sync: $formatted",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(onClick = onSync, modifier = Modifier.fillMaxWidth()) {
                Text("Sync now")
            }

            Button(
                onClick = { onSwitchToPhotosNow(pendingSettings) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Save & switch to photos")
            }

            Button(
                onClick = { onSave(pendingSettings) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Save settings")
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}
