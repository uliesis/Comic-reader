package com.example.ui.sync

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Wifi
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.LinkedFolderEntity
import com.example.data.sync.NearbyPermissionUtils
import com.example.data.sync.NearbySyncPhase
import com.example.data.sync.NearbySyncRole
import com.example.data.sync.NearbySyncState

@Composable
fun NearbySyncDialog(
    state: NearbySyncState,
    linkedFolders: List<LinkedFolderEntity>,
    eInkMode: Boolean,
    onPermissionsResult: (Boolean) -> Unit,
    onSelectDevice: (String) -> Unit,
    onConfirmCode: () -> Unit,
    onRejectCode: () -> Unit,
    onSelectDestinationFolder: (Uri) -> Unit,
    onCancelDestinationFolder: () -> Unit,
    onCancelTransfer: () -> Unit,
    onRetry: () -> Unit,
    onOpenReceivedComic: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val required = NearbyPermissionUtils.requiredPermissions()
        val allGranted = required.all { perm -> results[perm] == true }
        onPermissionsResult(allGranted)
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            onSelectDestinationFolder(uri)
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    val eInkPaper = if (isDark) Color.Black else Color.White
    val eInkInk = if (isDark) Color.White else Color.Black

    val containerColor = if (eInkMode) eInkPaper else colorScheme.surface
    val titleColor = if (eInkMode) eInkInk else colorScheme.onSurface
    val bodyColor = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
    val borderColor = if (eInkMode) eInkInk else colorScheme.outlineVariant

    val phase = state.phase
    val canDismissOutside = phase is NearbySyncPhase.Completed ||
        phase is NearbySyncPhase.Error ||
        phase is NearbySyncPhase.PermissionDenied ||
        phase is NearbySyncPhase.RequestingPermissions

    AlertDialog(
        onDismissRequest = {
            if (canDismissOutside) onDismiss()
        },
        containerColor = containerColor,
        titleContentColor = titleColor,
        textContentColor = bodyColor,
        modifier = Modifier.testTag("nearby_sync_dialog"),
        icon = {
            val iconVector = when (phase) {
                is NearbySyncPhase.Completed -> Icons.Outlined.CheckCircle
                is NearbySyncPhase.Error,
                is NearbySyncPhase.PermissionDenied -> Icons.Outlined.ErrorOutline
                is NearbySyncPhase.ConfirmingCode -> Icons.Outlined.Security
                is NearbySyncPhase.ChoosingDestinationFolder -> Icons.Outlined.Folder
                else -> Icons.Outlined.Sync
            }
            val iconTint = when {
                eInkMode -> eInkInk
                phase is NearbySyncPhase.Error || phase is NearbySyncPhase.PermissionDenied -> colorScheme.error
                else -> colorScheme.primary
            }
            Icon(
                imageVector = iconVector,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            val titleText = when (phase) {
                is NearbySyncPhase.RequestingPermissions -> stringResource(R.string.nearby_permissions_title)
                is NearbySyncPhase.PermissionDenied -> stringResource(R.string.nearby_title_permission_required)
                is NearbySyncPhase.Advertising -> when (phase.role) {
                    NearbySyncRole.SEND_SINGLE_COMIC -> stringResource(R.string.nearby_title_send_comic)
                    else -> stringResource(R.string.nearby_title_send_backup)
                }
                is NearbySyncPhase.Discovering -> stringResource(R.string.nearby_title_receive)
                is NearbySyncPhase.Connecting -> stringResource(R.string.nearby_title_connecting)
                is NearbySyncPhase.ConfirmingCode -> stringResource(R.string.nearby_title_confirm_code)
                is NearbySyncPhase.PreparingTransfer -> stringResource(R.string.nearby_title_preparing)
                is NearbySyncPhase.ChoosingDestinationFolder -> stringResource(R.string.nearby_choose_folder_title)
                is NearbySyncPhase.Transferring -> phase.title
                is NearbySyncPhase.Importing -> stringResource(R.string.nearby_title_importing)
                is NearbySyncPhase.Completed -> phase.title
                is NearbySyncPhase.Error -> stringResource(R.string.nearby_title_interrupted)
                NearbySyncPhase.Idle -> stringResource(R.string.nearby_title_idle)
            }
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = titleColor
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (phase) {
                    is NearbySyncPhase.RequestingPermissions -> {
                        Text(
                            text = stringResource(R.string.nearby_permissions_rationale),
                            style = MaterialTheme.typography.bodyMedium,
                            color = bodyColor
                        )
                        ProximityRequirementsCard(
                            bluetoothEnabled = state.bluetoothEnabled,
                            wifiEnabled = state.wifiEnabled,
                            eInkMode = eInkMode,
                            eInkPaper = eInkPaper,
                            eInkInk = eInkInk
                        )
                    }

                    is NearbySyncPhase.PermissionDenied -> {
                        Text(
                            text = phase.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = titleColor,
                            modifier = Modifier.testTag("nearby_permission_denied_text")
                        )
                    }

                    is NearbySyncPhase.Advertising -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (eInkMode) eInkPaper else colorScheme.primaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, borderColor),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.nearby_visible_as_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = bodyColor
                                )
                                Text(
                                    text = phase.deviceName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = titleColor,
                                    modifier = Modifier.testTag("nearby_advertising_name_text")
                                )
                                if (!phase.comicTitle.isNullOrBlank()) {
                                    Text(
                                        text = stringResource(R.string.nearby_comic_label, phase.comicTitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = bodyColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!eInkMode) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                            Text(
                                text = stringResource(R.string.nearby_advertising_instructions),
                                style = MaterialTheme.typography.bodySmall,
                                color = bodyColor
                            )
                        }

                        ProximityRequirementsCard(
                            bluetoothEnabled = state.bluetoothEnabled,
                            wifiEnabled = state.wifiEnabled,
                            eInkMode = eInkMode,
                            eInkPaper = eInkPaper,
                            eInkInk = eInkInk
                        )
                    }

                    is NearbySyncPhase.Discovering -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!eInkMode) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                            Text(
                                text = if (phase.devices.isEmpty()) {
                                    stringResource(R.string.nearby_discovering_title)
                                } else {
                                    stringResource(R.string.nearby_discovering_tap_to_connect)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = bodyColor
                            )
                        }

                        if (phase.devices.isNotEmpty()) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(phase.devices, key = { it.endpointId }) { device ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant,
                                        border = BorderStroke(1.dp, borderColor),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onSelectDevice(device.endpointId) }
                                            .testTag("nearby_device_${device.endpointId}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.PhoneAndroid,
                                                contentDescription = null,
                                                tint = if (eInkMode) eInkInk else colorScheme.primary
                                            )
                                            Text(
                                                text = device.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = titleColor,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        ProximityRequirementsCard(
                            bluetoothEnabled = state.bluetoothEnabled,
                            wifiEnabled = state.wifiEnabled,
                            eInkMode = eInkMode,
                            eInkPaper = eInkPaper,
                            eInkInk = eInkInk
                        )
                    }

                    is NearbySyncPhase.Connecting -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!eInkMode) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                            Text(
                                text = stringResource(R.string.nearby_connecting_title, phase.targetDeviceName),
                                style = MaterialTheme.typography.bodyMedium,
                                color = bodyColor
                            )
                        }
                    }

                    is NearbySyncPhase.ConfirmingCode -> {
                        Text(
                            text = stringResource(R.string.nearby_confirm_code_subtitle, phase.remoteDeviceName),
                            style = MaterialTheme.typography.bodyMedium,
                            color = bodyColor
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (eInkMode) eInkPaper else colorScheme.primaryContainer,
                            border = BorderStroke(1.5.dp, if (eInkMode) eInkInk else colorScheme.primary),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = phase.authCode,
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        fontFamily = FontFamily.Monospace,
                                        letterSpacing = 8.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (eInkMode) eInkInk else colorScheme.onPrimaryContainer,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.testTag("nearby_auth_code_text")
                                )
                            }
                        }
                        if (phase.localConfirmed) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (!eInkMode) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.nearby_confirm_code_waiting),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = bodyColor
                                )
                            }
                        }
                    }

                    is NearbySyncPhase.PreparingTransfer -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!eInkMode) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                            Text(
                                text = phase.statusText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = bodyColor
                            )
                        }
                    }

                    is NearbySyncPhase.ChoosingDestinationFolder -> {
                        Text(
                            text = stringResource(
                                R.string.nearby_choose_folder_prompt,
                                phase.comicTitle,
                                NearbyPermissionUtils.formatBytes(phase.fileSizeBytes)
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = bodyColor
                        )
                        if (linkedFolders.isNotEmpty()) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(linkedFolders, key = { it.treeUri }) { folder ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant,
                                        border = BorderStroke(1.dp, borderColor),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                onSelectDestinationFolder(Uri.parse(folder.treeUri))
                                            }
                                            .testTag("nearby_dest_folder_${folder.displayName}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Folder,
                                                contentDescription = null,
                                                tint = if (eInkMode) eInkInk else colorScheme.primary
                                            )
                                            Text(
                                                text = folder.displayName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = titleColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { folderPickerLauncher.launch(null) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("nearby_pick_other_folder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CreateNewFolder,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.nearby_pick_other_folder))
                        }
                    }

                    is NearbySyncPhase.Transferring -> {
                        Text(
                            text = phase.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = bodyColor
                        )
                        LinearProgressIndicator(
                            progress = { phase.fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .testTag("nearby_transfer_progress_bar")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${NearbyPermissionUtils.formatBytes(phase.bytesTransferred)} / ${NearbyPermissionUtils.formatBytes(phase.totalBytes)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = titleColor
                            )
                            Text(
                                text = "${(phase.fraction * 100f).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = titleColor
                            )
                        }
                        Text(
                            text = stringResource(R.string.nearby_keep_phones_close),
                            style = MaterialTheme.typography.bodySmall,
                            color = bodyColor
                        )
                    }

                    is NearbySyncPhase.Importing -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!eInkMode) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                            Text(
                                text = phase.statusText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = bodyColor
                            )
                        }
                    }

                    is NearbySyncPhase.Completed -> {
                        Text(
                            text = phase.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = titleColor,
                            modifier = Modifier.testTag("nearby_completed_summary_text")
                        )
                        if (!phase.relinkHint.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, borderColor),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Info,
                                        contentDescription = null,
                                        tint = if (eInkMode) eInkInk else colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = phase.relinkHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = bodyColor
                                    )
                                }
                            }
                        }
                    }

                    is NearbySyncPhase.Error -> {
                        Text(
                            text = phase.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = titleColor,
                            modifier = Modifier.testTag("nearby_error_text")
                        )
                    }

                    NearbySyncPhase.Idle -> Unit
                }
            }
        },
        confirmButton = {
            when (phase) {
                is NearbySyncPhase.RequestingPermissions -> {
                    Button(
                        onClick = {
                            permissionLauncher.launch(NearbyPermissionUtils.requiredPermissions().toTypedArray())
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("nearby_grant_permissions_button")
                    ) {
                        Text(stringResource(R.string.nearby_allow_and_continue))
                    }
                }

                is NearbySyncPhase.PermissionDenied -> {
                    Button(
                        onClick = {
                            permissionLauncher.launch(NearbyPermissionUtils.requiredPermissions().toTypedArray())
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("nearby_retry_permissions_button")
                    ) {
                        Text(stringResource(R.string.nearby_permissions_grant))
                    }
                }

                is NearbySyncPhase.ConfirmingCode -> {
                    Button(
                        onClick = onConfirmCode,
                        enabled = !phase.localConfirmed,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("nearby_confirm_code_button")
                    ) {
                        Text(stringResource(R.string.nearby_confirm_action))
                    }
                }

                is NearbySyncPhase.Completed -> {
                    if (!phase.receivedComicDocumentUri.isNullOrBlank()) {
                        Button(
                            onClick = { onOpenReceivedComic(phase.receivedComicDocumentUri) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("nearby_open_received_comic_button")
                        ) {
                            Text(stringResource(R.string.nearby_completed_open_comic))
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("nearby_done_button")
                        ) {
                            Text(stringResource(R.string.nearby_done_action))
                        }
                    }
                }

                is NearbySyncPhase.Error -> {
                    if (phase.canRetry) {
                        Button(
                            onClick = onRetry,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("nearby_retry_button")
                        ) {
                            Text(stringResource(R.string.nearby_retry_action))
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("nearby_error_close_button")
                        ) {
                            Text(stringResource(R.string.action_close))
                        }
                    }
                }

                else -> Unit
            }
        },
        dismissButton = {
            when (phase) {
                is NearbySyncPhase.ConfirmingCode -> {
                    TextButton(
                        onClick = onRejectCode,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("nearby_reject_code_button")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }

                is NearbySyncPhase.ChoosingDestinationFolder -> {
                    TextButton(
                        onClick = onCancelDestinationFolder,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("nearby_cancel_folder_button")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }

                is NearbySyncPhase.Transferring -> {
                    if (phase.canCancel) {
                        TextButton(
                            onClick = onCancelTransfer,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("nearby_cancel_transfer_button")
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }

                is NearbySyncPhase.Completed -> {
                    if (!phase.receivedComicDocumentUri.isNullOrBlank()) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.action_close))
                        }
                    }
                }

                is NearbySyncPhase.Importing -> Unit

                else -> {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("nearby_dismiss_button")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        }
    )
}

@Composable
private fun ProximityRequirementsCard(
    bluetoothEnabled: Boolean,
    wifiEnabled: Boolean,
    eInkMode: Boolean,
    eInkPaper: Color,
    eInkInk: Color
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (eInkMode) eInkPaper else colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, if (eInkMode) eInkInk else colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Bluetooth,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (eInkMode) eInkInk else if (bluetoothEnabled) colorScheme.primary else colorScheme.error
                )
                Text(
                    text = if (bluetoothEnabled) {
                        stringResource(R.string.nearby_bt_on)
                    } else {
                        stringResource(R.string.nearby_bt_off)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (eInkMode) eInkInk else if (bluetoothEnabled) colorScheme.onSurfaceVariant else colorScheme.error
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Wifi,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (eInkMode) eInkInk else if (wifiEnabled) colorScheme.primary else colorScheme.error
                )
                Text(
                    text = if (wifiEnabled) {
                        stringResource(R.string.nearby_wifi_on)
                    } else {
                        stringResource(R.string.nearby_wifi_off)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (eInkMode) eInkInk else if (wifiEnabled) colorScheme.onSurfaceVariant else colorScheme.error
                )
            }
            HorizontalDivider(color = if (eInkMode) eInkInk.copy(alpha = 0.25f) else colorScheme.outlineVariant)
            Text(
                text = stringResource(R.string.nearby_proximity_footer),
                style = MaterialTheme.typography.labelSmall,
                color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
            )
        }
    }
}
