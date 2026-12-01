package com.familyhub.display.ui.chores

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.familyhub.display.data.model.ChoreFrequency
import com.familyhub.display.data.model.ChoreTask
import com.familyhub.display.data.model.FamilyMember
import com.familyhub.display.data.repository.ChoreRepository
import com.familyhub.display.ui.theme.GeneralEventColor
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoresScreen(
    chores: List<ChoreTask>,
    members: List<FamilyMember>,
    rewardGoalPoints: Int,
    onBack: () -> Unit,
    onToggleChore: (ChoreTask) -> Unit,
    onSaveChore: (ChoreTask) -> Unit,
    onDeleteChore: (Long) -> Unit,
    onAddMember: (String) -> Unit,
) {
    var showEditor by remember { mutableStateOf(false) }
    var editingChore by remember { mutableStateOf<ChoreTask?>(null) }
    val today = remember { LocalDate.now() }
    val goal = rewardGoalPoints.coerceAtLeast(5)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Chores & Reward Stars") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Calendar")
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = {
                            editingChore = null
                            showEditor = true
                        },
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Add chore")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Reward scoreboard row across family members
            if (members.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    members.forEach { member ->
                        val memberChores = chores.filter { it.memberId == member.id }
                        val totalPoints = memberChores.sumOf { it.completedDates.size * it.points }
                        val progressInGoal = totalPoints % goal
                        val rewardsEarned = totalPoints / goal
                        val doneToday = memberChores.count { ChoreRepository.isCompletedInCurrentPeriod(it, today) }

                        Card(
                            modifier = Modifier.width(240.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = Color(member.colorArgb).copy(alpha = 0.14f),
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(Color(member.colorArgb)),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = member.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        Icons.Default.Star,
                                        contentDescription = null,
                                        tint = Color(0xFFEAB308),
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "$totalPoints",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { progressInGoal.toFloat() / goal.toFloat() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(999.dp)),
                                    color = Color(member.colorArgb),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "$progressInGoal / $goal ⭐ to reward",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = if (rewardsEarned > 0) "🏆 $rewardsEarned won" else "$doneToday/${memberChores.size} done",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Grouped chore columns/lists
            val groups = buildList<Pair<FamilyMember?, List<ChoreTask>>> {
                members.forEach { member ->
                    val list = chores.filter { it.memberId == member.id }
                    if (list.isNotEmpty()) add(member to list)
                }
                val unassigned = chores.filter { c -> members.none { it.id == c.memberId } }
                if (unassigned.isNotEmpty() || isEmpty()) {
                    add(null to unassigned)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                groups.forEach { (member, groupChores) ->
                    val accentColor = Color(member?.colorArgb ?: GeneralEventColor)
                    Card(
                        modifier = Modifier
                            .width(340.dp)
                            .fillMaxHeight(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(bottom = 10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(accentColor),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = member?.name ?: "Shared / Family Chores",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                val doneCount = groupChores.count {
                                    ChoreRepository.isCompletedInCurrentPeriod(it, today)
                                }
                                Text(
                                    text = "$doneCount / ${groupChores.size}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            if (groupChores.isEmpty()) {
                                Text(
                                    text = "No chores yet. Tap \"Add chore\" to create one.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 16.dp),
                                )
                            } else {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(groupChores, key = { it.id }) { chore ->
                                        val completed = ChoreRepository.isCompletedInCurrentPeriod(chore, today)
                                        ChoreCard(
                                            chore = chore,
                                            completed = completed,
                                            accentColor = accentColor,
                                            onToggle = { onToggleChore(chore) },
                                            onEdit = {
                                                editingChore = chore
                                                showEditor = true
                                            },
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

    if (showEditor) {
        ChoreEditorDialog(
            initialChore = editingChore,
            members = members,
            onAddMember = onAddMember,
            onDismiss = { showEditor = false },
            onSave = { updated ->
                onSaveChore(updated)
                showEditor = false
            },
            onDelete = { id ->
                onDeleteChore(id)
                showEditor = false
            },
        )
    }
}

@Composable
private fun ChoreCard(
    chore: ChoreTask,
    completed: Boolean,
    accentColor: Color,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        colors = CardDefaults.cardColors(
            containerColor = if (completed) {
                accentColor.copy(alpha = 0.16f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = completed,
                onCheckedChange = { onToggle() },
            )
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chore.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    textDecoration = if (completed) TextDecoration.LineThrough else TextDecoration.None,
                )
                Text(
                    text = "${chore.frequency.name.lowercase().replaceFirstChar { it.titlecase() }}  •  +${chore.points} ⭐",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onEdit) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = "Edit chore",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ChoreEditorDialog(
    initialChore: ChoreTask?,
    members: List<FamilyMember>,
    onAddMember: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (ChoreTask) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var title by remember(initialChore) { mutableStateOf(initialChore?.title.orEmpty()) }
    var memberId by remember(initialChore) { mutableStateOf(initialChore?.memberId) }
    var frequency by remember(initialChore) {
        mutableStateOf(initialChore?.frequency ?: ChoreFrequency.DAILY)
    }
    var points by remember(initialChore) { mutableIntStateOf(initialChore?.points ?: 1) }
    var addingMember by remember { mutableStateOf(false) }
    var newMemberName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialChore == null) "Add chore" else "Edit chore") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Chore title") },
                    placeholder = { Text("e.g. Make bed, Feed dog, Practice piano") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Assigned to", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf<FamilyMember?>(null) + members).chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { member ->
                                FilterChip(
                                    selected = memberId == member?.id,
                                    onClick = { memberId = member?.id },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(Color(member?.colorArgb ?: GeneralEventColor)),
                                        )
                                    },
                                    label = { Text(member?.name ?: "Shared") },
                                )
                            }
                        }
                    }
                }
                if (addingMember) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = newMemberName,
                            onValueChange = { newMemberName = it },
                            label = { Text("New member name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                val trimmed = newMemberName.trim()
                                if (trimmed.isNotEmpty()) onAddMember(trimmed)
                                newMemberName = ""
                                addingMember = false
                            },
                            enabled = newMemberName.isNotBlank(),
                        ) { Text("Add") }
                    }
                } else {
                    TextButton(onClick = { addingMember = true }) { Text("+ Add family member") }
                }

                Text("Frequency", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoreFrequency.entries.forEach { option ->
                        FilterChip(
                            selected = frequency == option,
                            onClick = { frequency = option },
                            leadingIcon = if (frequency == option) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else {
                                null
                            },
                            label = { Text(option.name.lowercase().replaceFirstChar { it.titlecase() }) },
                        )
                    }
                }

                Text("Reward stars", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 5).forEach { pts ->
                        FilterChip(
                            selected = points == pts,
                            onClick = { points = pts },
                            label = { Text("$pts ⭐") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isBlank()) return@Button
                    onSave(
                        ChoreTask(
                            id = initialChore?.id ?: 0L,
                            title = title.trim(),
                            memberId = memberId,
                            points = points,
                            frequency = frequency,
                            completedDates = initialChore?.completedDates ?: emptySet(),
                        ),
                    )
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                if (initialChore != null) {
                    TextButton(onClick = { onDelete(initialChore.id) }) { Text("Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
