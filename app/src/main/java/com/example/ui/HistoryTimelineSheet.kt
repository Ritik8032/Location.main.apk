package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.DeviceCodeUtils
import com.example.data.HistoryDateUtils
import com.example.data.HistoryVisit
import com.example.ui.components.GlassActionChip
import com.example.ui.components.GlassCard
import com.example.ui.components.MetricPill
import com.example.ui.theme.CardSlateSurface
import com.example.ui.theme.GlassBorderCyan
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.GlassCardFill
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkOnCyan
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalRose
import com.example.ui.theme.StarlightIndigo

@Composable
fun DaySelectorBar(
    selectedDayOffset: Int,
    dayPointCounts: Map<Int, Int>,
    onSelectDay: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val days = (0..HistoryDateUtils.MAX_HISTORY_DAYS).toList()

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 14.dp)
    ) {
        items(days, key = { it }) { offset ->
            val selected = offset == selectedDayOffset
            val count = dayPointCounts[offset] ?: 0
            val bg = if (selected) {
                Brush.horizontalGradient(
                    listOf(NeonCyan.copy(alpha = 0.90f), StarlightIndigo.copy(alpha = 0.90f))
                )
            } else {
                Brush.horizontalGradient(listOf(GlassCardFill, GlassCardFill))
            }
            val borderColor = if (selected) NeonCyan else GlassBorderSubtle
            val textColor = if (selected) InkOnCyan else InkPrimary

            Row(
                modifier = Modifier
                    .testTag("day_chip_$offset")
                    .height(48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(bg)
                    .border(1.dp, borderColor, RoundedCornerShape(999.dp))
                    .clickable { onSelectDay(offset) }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (count > 0) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (selected) InkOnCyan else SignalEmerald)
                    )
                }
                Text(
                    text = HistoryDateUtils.shortDayChipLabel(offset),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                    ),
                    color = textColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun HistoryTimelineSheet(
    state: StarlightUiState,
    onSearchChange: (String) -> Unit,
    onVisitClick: (HistoryVisit) -> Unit,
    onExportJson: () -> Unit,
    onExportGpx: () -> Unit,
    onClearClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSearching = state.historySearchQuery.isNotBlank()
    val visitsToShow = if (isSearching) state.filteredAllVisits else state.selectedDayVisits
    val totalStayMillis = visitsToShow.sumOf { it.durationMillis }
    val selectedDayPts = state.selectedDayPoints
    val distanceMeters = if (isSearching) 0.0 else state.selectedDayDistanceMeters

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = GlassBorderCyan
    ) {
        // Header + quick export/clear chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isSearching) {
                        "SEARCHING LAST 7 DAYS"
                    } else {
                        HistoryDateUtils.fullDateLabel(state.selectedDayOffset, state.nowMillis).uppercase()
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = NeonCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.history_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = InkPrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Search bar across all 7 days
        OutlinedTextField(
            value = state.historySearchQuery,
            onValueChange = onSearchChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.search_history_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted,
                    maxLines = 1
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = NeonCyan,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (state.historySearchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = InkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = InkPrimary),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = NeonCyan,
                unfocusedBorderColor = GlassBorderSubtle,
                focusedContainerColor = Color(0x88070B14),
                unfocusedContainerColor = Color(0x88070B14),
                cursorColor = NeonCyan
            ),
            modifier = Modifier
                .testTag("history_search_input")
                .fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Summary pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MetricPill(
                label = "Stops",
                value = visitsToShow.size.toString(),
                valueColor = NeonCyan,
                modifier = Modifier.weight(1f)
            )
            MetricPill(
                label = "Stay Time",
                value = HistoryDateUtils.formatDuration(totalStayMillis),
                modifier = Modifier.weight(1f)
            )
            MetricPill(
                label = if (isSearching) "Days" else "Distance",
                value = if (isSearching) {
                    visitsToShow.map { it.dayKey }.distinct().size.toString()
                } else {
                    DeviceCodeUtils.formatDistance(distanceMeters)
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Action row: Export JSON, Export GPX, Clear
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            item {
                GlassActionChip(
                    label = stringResource(R.string.export_json),
                    onClick = onExportJson,
                    leadingIcon = Icons.Default.Download,
                    accent = NeonCyan,
                    modifier = Modifier.testTag("export_json_button")
                )
            }
            item {
                GlassActionChip(
                    label = stringResource(R.string.export_gpx),
                    onClick = onExportGpx,
                    leadingIcon = Icons.Default.Download,
                    accent = SignalEmerald,
                    modifier = Modifier.testTag("export_gpx_button")
                )
            }
            item {
                GlassActionChip(
                    label = stringResource(R.string.clear_history),
                    onClick = onClearClick,
                    leadingIcon = Icons.Default.DeleteOutline,
                    accent = SignalRose,
                    modifier = Modifier.testTag("clear_history_button")
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Visits timeline list or empty state
        if (visitsToShow.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x66070B14))
                    .border(1.dp, GlassBorderSubtle, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        tint = InkMuted,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isSearching) {
                            stringResource(R.string.no_search_matches)
                        } else {
                            stringResource(R.string.no_history_day)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = InkPrimary
                    )
                    if (!isSearching && selectedDayPts.isEmpty()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(R.string.no_history_hint),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                            color = InkSecondary
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(visitsToShow, key = { it.id }) { visit ->
                    val isSelected = visit.id == state.selectedStopId
                    VisitTimelineRow(
                        visit = visit,
                        showDateBadge = isSearching,
                        isSelected = isSelected,
                        onClick = { onVisitClick(visit) }
                    )
                }
            }
        }

        AnimatedVisibility(visible = state.isGeocodingHistory) {
            Text(
                text = "Resolving place names…",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = InkMuted,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

@Composable
private fun VisitTimelineRow(
    visit: HistoryVisit,
    showDateBadge: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val bg = if (isSelected) Color(0x3322D3EE) else Color(0x80070B14)
    val borderColor = if (isSelected) NeonCyan else GlassBorderSubtle

    Row(
        modifier = Modifier
            .testTag("visit_row_${visit.stopNumber}")
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        if (isSelected) listOf(NeonCyan, StarlightIndigo)
                        else listOf(Color(0xFF0E7490), StarlightIndigo)
                    )
                )
                .border(1.5.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = visit.stopNumber.toString(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = if (isSelected) InkOnCyan else Color.White
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = visit.placeName,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = InkMuted,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = if (showDateBadge) {
                        "${visit.dateLabel} · ${visit.timeRangeText}"
                    } else {
                        visit.timeRangeText
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                    color = InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = NeonCyan.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.4f))
        ) {
            Text(
                text = visit.durationText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = NeonCyan,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                maxLines = 1
            )
        }
    }
}

@Composable
fun ClearHistoryDialog(
    selectedDayLabel: String,
    onClearDay: () -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSlateSurface,
        titleContentColor = InkPrimary,
        textContentColor = InkSecondary,
        title = { Text(text = stringResource(R.string.clear_history_title)) },
        text = { Text(text = stringResource(R.string.clear_history_body)) },
        confirmButton = {
            TextButton(
                onClick = onClearAll,
                colors = ButtonDefaults.textButtonColors(contentColor = SignalRose)
            ) {
                Text(text = stringResource(R.string.clear_all_days))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onClearDay,
                    colors = ButtonDefaults.textButtonColors(contentColor = NeonCyan)
                ) {
                    Text(text = "Clear $selectedDayLabel")
                }
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.cancel), color = InkSecondary)
                }
            }
        }
    )
}
