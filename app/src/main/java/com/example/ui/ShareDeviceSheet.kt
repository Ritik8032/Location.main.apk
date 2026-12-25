package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.DeviceCodeUtils
import com.example.ui.components.BadgeTone
import com.example.ui.components.GlassCard
import com.example.ui.components.MetricPill
import com.example.ui.components.StatusBadge
import com.example.ui.theme.GlassBorderCyan
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkOnCyan
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalAmberContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SignalRose

@Composable
fun ShareDeviceSheet(
    state: StarlightUiState,
    onCopyCode: () -> Unit,
    onToggleSharing: () -> Unit,
    onOpenPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val badgeTone = when {
        state.isSharing && state.senderFix != null -> BadgeTone.ONLINE
        state.isSharing -> BadgeTone.PAUSED
        !state.permissions.foregroundLocation -> BadgeTone.ERROR
        else -> BadgeTone.PAUSED
    }
    val badgeLabel = when {
        state.isSharing && state.senderFix != null -> stringResource(R.string.status_online)
        state.isSharing -> stringResource(R.string.status_waiting)
        else -> stringResource(R.string.status_paused)
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = if (state.isSharing) SignalEmerald.copy(alpha = 0.55f) else GlassBorderCyan
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.your_device_code).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = InkMuted
                )
                Text(
                    text = stringResource(R.string.share_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = InkPrimary
                )
            }
            StatusBadge(label = badgeLabel, tone = badgeTone)
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xA6070B14))
                .border(1.dp, GlassBorderCyan, RoundedCornerShape(16.dp))
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = state.myCode,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.4.sp,
                    fontSize = 23.sp
                ),
                color = NeonCyan,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = SignalEmeraldContainer,
                border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = SignalEmerald,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = stringResource(R.string.code_locked),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = SignalEmerald
                    )
                }
            }
            IconButton(
                onClick = onCopyCode,
                modifier = Modifier.testTag("copy_code_button")
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = stringResource(R.string.copy_code),
                    tint = NeonCyan,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val allOk = state.permissions.allGranted
        val shieldColor = if (allOk) SignalEmerald else SignalAmber
        val shieldBg = if (allOk) SignalEmeraldContainer else SignalAmberContainer
        Surface(
            modifier = Modifier
                .testTag("background_shield_button")
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenPermissions),
            shape = RoundedCornerShape(14.dp),
            color = shieldBg,
            border = BorderStroke(1.dp, shieldColor.copy(alpha = 0.42f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = shieldColor,
                    modifier = Modifier.size(19.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (allOk) {
                            "Background Shield Active"
                        } else {
                            "Allow Background & Battery (${state.permissions.grantedCount}/4)"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = InkPrimary
                    )
                    Text(
                        text = if (allOk) {
                            "Always saves live location in background."
                        } else {
                            "Tap to grant GPS, background & unrestricted battery."
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                        color = InkSecondary
                    )
                }
                Text(
                    text = if (allOk) "4/4" else "FIX",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = shieldColor
                )
            }
        }

        AnimatedVisibility(visible = !state.senderNotice.isNullOrBlank()) {
            Text(
                text = state.senderNotice.orEmpty(),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = SignalAmber,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricPill(
                label = stringResource(R.string.metric_accuracy),
                value = state.senderFix?.let { DeviceCodeUtils.formatAccuracy(it.accuracyMeters) } ?: "--",
                modifier = Modifier.weight(1f),
                valueColor = if (state.senderFix != null) NeonCyan else InkSecondary
            )
            MetricPill(
                label = stringResource(R.string.metric_speed),
                value = state.senderFix?.let { DeviceCodeUtils.formatSpeedKmh(it.speedMetersPerSec) } ?: "--",
                modifier = Modifier.weight(1f)
            )
            MetricPill(
                label = stringResource(R.string.metric_updated),
                value = DeviceCodeUtils.formatRelativeAge(state.senderLastUploadedMillis, state.nowMillis),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = onToggleSharing,
            modifier = Modifier
                .testTag("toggle_sharing_button")
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.isSharing) SignalRose else NeonCyan,
                contentColor = InkOnCyan
            )
        ) {
            Icon(
                imageVector = if (state.isSharing) Icons.Default.Stop else Icons.Default.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (state.isSharing) {
                    stringResource(R.string.stop_sharing)
                } else {
                    stringResource(R.string.start_sharing)
                },
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1
            )
        }
    }
}
