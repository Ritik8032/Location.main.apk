package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.ui.theme.CardSlateSurface
import com.example.ui.theme.GlassBorderCyan
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkOnCyan
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald
import com.example.util.PermissionSnapshot

@Composable
fun BackgroundPermissionsDialog(
    snapshot: PermissionSnapshot,
    onRequestForegroundLocation: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = CardSlateSurface,
            border = BorderStroke(1.dp, GlassBorderCyan)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(NeonCyan.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = NeonCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.bg_shield_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = InkPrimary
                        )
                        Text(
                            text = stringResource(R.string.bg_shield_subtitle),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = InkSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                PermissionRow(
                    icon = Icons.Default.MyLocation,
                    title = stringResource(R.string.perm_gps_title),
                    subtitle = stringResource(R.string.perm_gps_desc),
                    granted = snapshot.foregroundLocation,
                    testTag = "perm_gps_button",
                    onAllow = onRequestForegroundLocation
                )
                Spacer(modifier = Modifier.height(10.dp))

                PermissionRow(
                    icon = Icons.Default.LocationOn,
                    title = stringResource(R.string.perm_bg_title),
                    subtitle = stringResource(R.string.perm_bg_desc),
                    granted = snapshot.backgroundLocation,
                    enabled = snapshot.foregroundLocation,
                    testTag = "perm_bg_button",
                    onAllow = onRequestBackgroundLocation
                )
                Spacer(modifier = Modifier.height(10.dp))

                PermissionRow(
                    icon = Icons.Default.NotificationsActive,
                    title = stringResource(R.string.perm_notif_title),
                    subtitle = stringResource(R.string.perm_notif_desc),
                    granted = snapshot.notifications,
                    testTag = "perm_notif_button",
                    onAllow = onRequestNotifications
                )
                Spacer(modifier = Modifier.height(10.dp))

                PermissionRow(
                    icon = Icons.Default.BatteryChargingFull,
                    title = stringResource(R.string.perm_battery_title),
                    subtitle = stringResource(R.string.perm_battery_desc),
                    granted = snapshot.batteryUnrestricted,
                    testTag = "perm_battery_button",
                    onAllow = onRequestBatteryUnrestricted
                )

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (snapshot.allGranted) "Done" else "Later",
                            color = InkSecondary
                        )
                    }
                    if (!snapshot.allGranted) {
                        Button(
                            onClick = {
                                when {
                                    !snapshot.foregroundLocation -> onRequestForegroundLocation()
                                    !snapshot.backgroundLocation -> onRequestBackgroundLocation()
                                    !snapshot.notifications -> onRequestNotifications()
                                    !snapshot.batteryUnrestricted -> onRequestBatteryUnrestricted()
                                }
                            },
                            modifier = Modifier
                                .testTag("perm_grant_next_button")
                                .weight(1.4f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonCyan,
                                contentColor = InkOnCyan
                            )
                        ) {
                            Text(
                                text = stringResource(R.string.perm_allow_next),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    testTag: String,
    enabled: Boolean = true,
    onAllow: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color(0x99070B14),
        border = BorderStroke(
            1.dp,
            if (granted) SignalEmerald.copy(alpha = 0.45f) else GlassBorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) SignalEmerald else NeonCyan,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    color = InkPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                    color = InkMuted
                )
            }
            if (granted) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Granted",
                    tint = SignalEmerald,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                OutlinedButton(
                    onClick = onAllow,
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (enabled) SignalAmber else InkMuted),
                    modifier = Modifier.testTag(testTag)
                ) {
                    Text(
                        text = "Allow",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (enabled) SignalAmber else InkMuted
                    )
                }
            }
        }
    }
}
