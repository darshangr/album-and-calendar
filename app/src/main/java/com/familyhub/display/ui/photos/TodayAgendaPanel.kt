package com.familyhub.display.ui.photos

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.familyhub.display.data.model.FamilyMember
import com.familyhub.display.ui.theme.GeneralEventColor
import com.familyhub.display.ui.viewmodel.AgendaItem
import com.familyhub.display.ui.viewmodel.AgendaItemKind
import com.familyhub.display.ui.viewmodel.TodayAgendaUiState
import java.time.format.DateTimeFormatter

private val PanelBackground = Color.Black.copy(alpha = 0.62f)
private val DoneGreen = Color(0xFF81C784)
private val NowAmber = Color(0xFFFFCC80)

@Composable
fun TodayAgendaPanel(
    agenda: TodayAgendaUiState,
    members: List<FamilyMember>,
    onToggleDone: (AgendaItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val remaining = agenda.remainingCount
    Card(
        modifier = modifier.width(380.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = PanelBackground),
    ) {
        Column(modifier = Modifier.padding(start = 18.dp, end = 6.dp, top = 12.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Today",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = buildString {
                            append(agenda.date.format(DateTimeFormatter.ofPattern("EEEE, MMM d")))
                            append("  •  ")
                            append(if (remaining == 0) "All done!" else "$remaining left")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (remaining == 0) DoneGreen else Color.White.copy(alpha = 0.8f),
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close today's list",
                        tint = Color.White.copy(alpha = 0.85f),
                    )
                }
            }

            val singleItem = (agenda.events + agenda.todos).singleOrNull()
            if (singleItem != null) {
                AgendaRow(
                    item = singleItem,
                    member = members.firstOrNull { it.id == singleItem.memberId },
                    prominent = true,
                    onToggleDone = { onToggleDone(singleItem) },
                    modifier = Modifier.padding(top = 10.dp, end = 12.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .padding(top = 6.dp, end = 12.dp)
                        .heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (agenda.events.isNotEmpty()) {
                        item(key = "header-events") { SectionLabel("Events") }
                        items(agenda.events, key = { it.key }) { item ->
                            AgendaRow(
                                item = item,
                                member = members.firstOrNull { it.id == item.memberId },
                                onToggleDone = { onToggleDone(item) },
                            )
                        }
                    }
                    if (agenda.todos.isNotEmpty()) {
                        item(key = "header-todos") { SectionLabel("To-dos") }
                        items(agenda.todos, key = { it.key }) { item ->
                            AgendaRow(
                                item = item,
                                member = members.firstOrNull { it.id == item.memberId },
                                onToggleDone = { onToggleDone(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TodayAgendaChip(
    agenda: TodayAgendaUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val remaining = agenda.remainingCount
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(PanelBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Event,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = if (remaining == 0) "Today  •  All done" else "Today  •  $remaining left",
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = Color.White.copy(alpha = 0.6f),
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun AgendaRow(
    item: AgendaItem,
    member: FamilyMember?,
    onToggleDone: () -> Unit,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
) {
    val accent = Color(member?.colorArgb ?: GeneralEventColor)
    val dimmed = item.isDone || (item.isPast && item.kind == AgendaItemKind.EVENT)
    val rowBackground by animateColorAsState(
        targetValue = if (item.isOngoing && !item.isDone) {
            Color.White.copy(alpha = 0.16f)
        } else {
            Color.White.copy(alpha = 0.07f)
        },
        label = "agenda_row_bg",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(rowBackground)
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(5.dp)
                .height(if (prominent) 72.dp else 56.dp)
                .background(accent.copy(alpha = if (dimmed) 0.4f else 1f)),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title,
                style = if (prominent) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = if (dimmed) 0.55f else 1f),
                textDecoration = if (item.isDone) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (item.isOngoing && !item.isDone) {
                    Text(
                        text = "NOW",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(NowAmber)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
                Text(
                    text = buildString {
                        append(item.timeLabel)
                        member?.let { append("  •  ${it.name}") }
                        if (item.kind == AgendaItemKind.CHORE && item.points > 0) {
                            append("  •  ${item.points} ★")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = if (dimmed) 0.5f else 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onToggleDone) {
            if (item.isDone) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Mark \"${item.title}\" not done",
                    tint = DoneGreen,
                    modifier = Modifier.size(30.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = "Mark \"${item.title}\" done",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}
