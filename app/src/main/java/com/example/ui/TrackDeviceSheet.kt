package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.DeviceCodeUtils
import com.example.data.RecentCode
import com.example.data.UiState
import com.example.ui.components.BadgeTone
import com.example.ui.components.GlassCard
import com.example.ui.components.MetricPill
import com.example.ui.components.StatusBadge
import com.example.ui.theme.GlassBorderCyan
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.GlassCardFill
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkOnCyan
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalRose

@Composable
fun TrackSearchBar(
    state: StarlightUiState,
    recentCodesState: UiState<List<RecentCode>>,
    onInputChange: (String) -> Unit,
    onTrackClick: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val recentCodes = (recentCodesState as? UiState.Success)?.data.orEmpty()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = GlassCardFill,
            border = BorderStroke(1.dp, GlassBorderCyan)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = state.searchInput,
                    onValueChange = onInputChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.track_hint),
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
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        color = InkPrimary
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboard?.hide()
                            onTrackClick(state.searchInput)
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        cursorColor = NeonCyan
                    ),
                    modifier = Modifier
                        .testTag("track_code_input")
                        .weight(1f)
                )

                Button(
                    onClick = {
                        keyboard?.hide()
                        onTrackClick(state.searchInput)
                    },
                    modifier = Modifier
                        .testTag("track_live_button")
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonCyan,
                        contentColor = InkOnCyan
                    )
                ) {
                    Text(
                        text = stringResource(R.string.track_live),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
            }
        }

        if (recentCodes.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp)
            ) {
                items(recentCodes, key = { it.code }) { recent ->
                    Surface(
                        modifier = Modifier
                            .testTag("recent_code_${recent.code}")
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onTrackClick(recent.code) },
                        shape = RoundedCornerShape(999.dp),
                        color = if (state.trackedCode == recent.code) {
                            NeonCyan.copy(alpha = 0.22f)
                        } else {
                            GlassCardFill
                        },
                        border = BorderStroke(
                            1.dp,
                            if (state.trackedCode == recent.code) NeonCyan else GlassBorderSubtle
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .padding(start = 14.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = recent.code,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp
                                ),
                                color = InkPrimary,
                                maxLines = 1
                            )
                            IconButton(
                                onClick = { onRemoveRecent(recent.code) }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.remove_recent),
                                    tint = InkMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrackInfoCard(
    state: StarlightUiState,
    onCenterClick: () -> Unit,
    onClearClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activePos = state.activeMapPosition

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = when {
            state.trackedBeacon?.sharing == true -> SignalEmerald.copy(alpha = 0.55f)
            state.trackedError != null -> SignalRose.copy(alpha = 0.45f)
            else -> GlassBorderCyan
        }
    ) {
        when {
            state.isTrackingLoading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = NeonCyan,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Connecting to ${state.trackedCode.orEmpty()}...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = InkPrimary
                    )
                }
            }

            state.trackedCode == null -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.tracking_prompt_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.tracking_prompt_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary
                    )
                }
            }

            state.trackedError != null && activePos == null -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        StatusBadge(label = "NOT FOUND", tone = BadgeTone.ERROR)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = state.trackedError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkPrimary
                        )
                    }
                    IconButton(onClick = onClearClick) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear",
                            tint = InkSecondary
                        )
                    }
                }
            }

            else -> {
                val badgeTone = if (state.trackedBeacon?.sharing == true) {
                    BadgeTone.ONLINE
                } else {
                    BadgeTone.OFFLINE
                }
                val badgeLabel = if (state.trackedBeacon?.sharing == true) {
                    stringResource(R.string.status_online)
                } else {
                    stringResource(R.string.status_offline)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = (state.trackedBeacon?.label ?: "LIVE BEACON").uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = InkMuted
                        )
                        Text(
                            text = state.trackedCode.orEmpty(),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.sp
                            ),
                            color = NeonCyan
                        )
                    }
                    StatusBadge(label = badgeLabel, tone = badgeTone)
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricPill(
                        label = stringResource(R.string.metric_speed),
                        value = activePos?.let { DeviceCodeUtils.formatSpeedKmh(it.speedMetersPerSec) } ?: "--",
                        modifier = Modifier.weight(1f),
                        valueColor = NeonCyan
                    )
                    MetricPill(
                        label = stringResource(R.string.metric_accuracy),
                        value = activePos?.let { DeviceCodeUtils.formatAccuracy(it.accuracyMeters) } ?: "--",
                        modifier = Modifier.weight(1f)
                    )
                    MetricPill(
                        label = stringResource(R.string.metric_distance),
                        value = state.distanceToTrackedMeters?.let { DeviceCodeUtils.formatDistance(it) } ?: "--",
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Last updated",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = InkMuted
                        )
                        Text(
                            text = DeviceCodeUtils.formatRelativeAge(
                                activePos?.timestampMillis,
                                state.nowMillis
                            ),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = InkPrimary
                        )
                    }

                    Button(
                        onClick = onCenterClick,
                        modifier = Modifier
                            .testTag("center_on_device_button")
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonCyan,
                            contentColor = InkOnCyan
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.center_on_device),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }

                AnimatedVisibility(visible = activePos != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x66070B14))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        val coords = activePos?.let {
                            String.format(java.util.Locale.US, "%.5f, %.5f", it.lat, it.lng)
                        } ?: ""
                        Text(
                            text = "COORDS  $coords",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = InkSecondary
                        )
                    }
                }
            }
        }
    }
}
