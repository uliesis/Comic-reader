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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
                is NearbySyncPhase.RequestingPermissions -> "Permisos necesarios"
                is NearbySyncPhase.PermissionDenied -> "Permiso requerido"
                is NearbySyncPhase.Advertising -> when (phase.role) {
                    NearbySyncRole.SEND_SINGLE_COMIC -> "Enviar cómic"
                    else -> "Enviar respaldo"
                }
                is NearbySyncPhase.Discovering -> "Recibir de otro dispositivo"
                is NearbySyncPhase.Connecting -> "Conectando…"
                is NearbySyncPhase.ConfirmingCode -> "Confirma el código"
                is NearbySyncPhase.PreparingTransfer -> "Preparando envío"
                is NearbySyncPhase.ChoosingDestinationFolder -> "Elige carpeta de destino"
                is NearbySyncPhase.Transferring -> phase.title
                is NearbySyncPhase.Importing -> "Importando datos…"
                is NearbySyncPhase.Completed -> phase.title
                is NearbySyncPhase.Error -> "Transferencia interrumpida"
                NearbySyncPhase.Idle -> "Sincronización cercana"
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
                            text = NearbyPermissionUtils.PERMISSION_RATIONALE_MESSAGE,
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
                                    text = "Visible como:",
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
                                        text = "Cómic: ${phase.comicTitle}",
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
                                text = "En el otro teléfono abre PanelFlow → Ajustes → Respaldo → Recibir de otro dispositivo y elige este teléfono.",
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
                                    "Buscando teléfonos cercanos con PanelFlow…"
                                } else {
                                    "Toca un dispositivo para conectarte:"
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
                                text = "Solicitando conexión con ${phase.targetDeviceName}…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = bodyColor
                            )
                        }
                    }

                    is NearbySyncPhase.ConfirmingCode -> {
                        Text(
                            text = "Comprueba que este código de 4 dígitos sea idéntico en ${phase.remoteDeviceName}:",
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
                                    text = "Confirmado aquí. Esperando confirmación en el otro teléfono…",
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
                            text = "Vas a recibir \"${phase.comicTitle}\" (${NearbyPermissionUtils.formatBytes(phase.fileSizeBytes)}). Elige en qué carpeta guardarlo:",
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
                            Text("Elegir otra carpeta")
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
                            text = "Mantén ambos teléfonos cerca y con PanelFlow abierto hasta terminar.",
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
                        Text("Permitir y continuar")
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
                        Text("Dar permisos")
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
                        Text("Confirmar")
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
                            Text("Abrir cómic")
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("nearby_done_button")
                        ) {
                            Text("Listo")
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
                            Text("Reintentar")
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("nearby_error_close_button")
                        ) {
                            Text("Cerrar")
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
                        Text("Cancelar")
                    }
                }

                is NearbySyncPhase.ChoosingDestinationFolder -> {
                    TextButton(
                        onClick = onCancelDestinationFolder,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("nearby_cancel_folder_button")
                    ) {
                        Text("Cancelar")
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
                            Text("Cancelar")
                        }
                    }
                }

                is NearbySyncPhase.Completed -> {
                    if (!phase.receivedComicDocumentUri.isNullOrBlank()) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Cerrar")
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
                        Text("Cancelar")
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
                    text = if (bluetoothEnabled) "Bluetooth activo" else "Activa Bluetooth para conectar",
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
                    text = if (wifiEnabled) "WiFi activo (sin necesidad de internet)" else "Activa WiFi para transferencia rápida",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (eInkMode) eInkInk else if (wifiEnabled) colorScheme.onSurfaceVariant else colorScheme.error
                )
            }
            HorizontalDivider(color = if (eInkMode) eInkInk.copy(alpha = 0.25f) else colorScheme.outlineVariant)
            Text(
                text = "Ambos teléfonos deben estar cerca y con PanelFlow abierto.",
                style = MaterialTheme.typography.labelSmall,
                color = if (eInkMode) eInkInk else colorScheme.onSurfaceVariant
            )
        }
    }
}
