package com.example.ui.telegram

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.telegram.TelegramAuthState
import com.example.data.telegram.TelegramGroupInfo

data class TelegramSettingsActions(
    val onApiIdChange: (String) -> Unit = {},
    val onApiHashChange: (String) -> Unit = {},
    val onPhoneNumberChange: (String) -> Unit = {},
    val onAuthCodeChange: (String) -> Unit = {},
    val onPasswordChange: (String) -> Unit = {},
    val onConnect: () -> Unit = {},
    val onSubmitAuthCode: () -> Unit = {},
    val onSubmitPassword: () -> Unit = {},
    val onDisconnect: () -> Unit = {},
    val onRefreshGroups: () -> Unit = {},
    val onSelectGroup: (TelegramGroupInfo) -> Unit = {},
    val onOpenTelegramFiles: () -> Unit = {}
)

private const val TELEGRAM_API_PORTAL_URL = "https://my.telegram.org"

@Composable
fun TelegramSettingsSection(
    state: TelegramUiState,
    actions: TelegramSettingsActions,
    eInkMode: Boolean,
    onDismissSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showApiHash by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }

    val authState = state.authState
    val isConnected = authState is TelegramAuthState.Connected
    val isConnecting = authState is TelegramAuthState.Connecting
    val isWaitingCode = authState is TelegramAuthState.WaitingCode
    val isWaitingPassword = authState is TelegramAuthState.WaitingPassword

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_telegram_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.prefs_section_telegram),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )

            val statusText = when (authState) {
                is TelegramAuthState.Connected -> stringResource(
                    R.string.telegram_status_connected_as,
                    authState.userName
                )
                TelegramAuthState.Connecting -> stringResource(R.string.telegram_status_connecting)
                else -> stringResource(R.string.telegram_status_not_connected)
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (isConnected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                border = if (eInkMode) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                } else {
                    null
                }
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isConnected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("telegram_connection_status")
                )
            }
        }

        Text(
            text = stringResource(R.string.telegram_setup_instructions),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_API_PORTAL_URL))
                        context.startActivity(intent)
                    }
                }
                .padding(vertical = 4.dp)
                .testTag("telegram_my_org_link")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.telegram_open_portal_link),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                textDecoration = TextDecoration.Underline
            )
        }

        val errorMessage = resolveTelegramErrorMessage(state.errorKind, state.errorDetail)
        if (errorMessage != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("telegram_error_banner"),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = if (eInkMode) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                } else {
                    null
                }
            ) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        if (!isConnected) {
            OutlinedTextField(
                value = state.apiIdInput,
                onValueChange = actions.onApiIdChange,
                label = { Text(stringResource(R.string.telegram_api_id_label)) },
                placeholder = { Text(stringResource(R.string.telegram_api_id_placeholder)) },
                singleLine = true,
                enabled = !isConnecting,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("telegram_api_id_input")
            )

            OutlinedTextField(
                value = state.apiHashInput,
                onValueChange = actions.onApiHashChange,
                label = { Text(stringResource(R.string.telegram_api_hash_label)) },
                placeholder = { Text(stringResource(R.string.telegram_api_hash_placeholder)) },
                singleLine = true,
                enabled = !isConnecting,
                visualTransformation = if (showApiHash) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(
                        onClick = { showApiHash = !showApiHash },
                        modifier = Modifier.testTag("telegram_toggle_hash_visibility")
                    ) {
                        Icon(
                            imageVector = if (showApiHash) {
                                Icons.Outlined.VisibilityOff
                            } else {
                                Icons.Outlined.Visibility
                            },
                            contentDescription = stringResource(R.string.telegram_toggle_hash_visibility)
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("telegram_api_hash_input")
            )

            OutlinedTextField(
                value = state.phoneNumberInput,
                onValueChange = actions.onPhoneNumberChange,
                label = { Text(stringResource(R.string.telegram_phone_label)) },
                placeholder = { Text(stringResource(R.string.telegram_phone_placeholder)) },
                singleLine = true,
                enabled = !isConnecting,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("telegram_phone_input")
            )

            if (isWaitingCode) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("telegram_code_card"),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (eInkMode) 1f else 0.55f),
                    border = BorderStroke(
                        1.dp,
                        if (eInkMode) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.telegram_code_helper),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = state.authCodeInput,
                            onValueChange = actions.onAuthCodeChange,
                            label = { Text(stringResource(R.string.telegram_code_label)) },
                            singleLine = true,
                            enabled = !state.isSubmittingCode,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("telegram_code_input")
                        )
                        Button(
                            onClick = actions.onSubmitAuthCode,
                            enabled = !state.isSubmittingCode && state.authCodeInput.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("telegram_submit_code_button")
                        ) {
                            Text(stringResource(R.string.telegram_code_submit))
                        }
                    }
                }
            } else if (authState is TelegramAuthState.WaitingPassword) {
                val hint = authState.passwordHint
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("telegram_password_card"),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (eInkMode) 1f else 0.55f),
                    border = BorderStroke(
                        1.dp,
                        if (eInkMode) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (hint.isNotBlank()) {
                            Text(
                                text = stringResource(R.string.telegram_password_hint, hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedTextField(
                            value = state.passwordInput,
                            onValueChange = actions.onPasswordChange,
                            label = { Text(stringResource(R.string.telegram_password_label)) },
                            singleLine = true,
                            enabled = !state.isSubmittingCode,
                            visualTransformation = if (showPassword) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) {
                                            Icons.Outlined.VisibilityOff
                                        } else {
                                            Icons.Outlined.Visibility
                                        },
                                        contentDescription = stringResource(R.string.telegram_toggle_hash_visibility)
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("telegram_password_input")
                        )
                        Button(
                            onClick = actions.onSubmitPassword,
                            enabled = !state.isSubmittingCode && state.passwordInput.isNotEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("telegram_submit_password_button")
                        ) {
                            Text(stringResource(R.string.telegram_password_submit))
                        }
                    }
                }
            } else {
                Button(
                    onClick = actions.onConnect,
                    enabled = !isConnecting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("telegram_connect_button")
                ) {
                    if (isConnecting && !eInkMode) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        if (isConnecting) {
                            stringResource(R.string.telegram_status_connecting)
                        } else {
                            stringResource(R.string.telegram_connect_button)
                        }
                    )
                }
            }
        } else {
            // Connected state: group selector + View Telegram files + Disconnect
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.telegram_groups_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = actions.onRefreshGroups,
                    enabled = !state.isLoadingGroups,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("telegram_refresh_groups_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.telegram_groups_refresh))
                }
            }

            if (state.isLoadingGroups) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    if (!eInkMode) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    }
                    Text(
                        text = stringResource(R.string.telegram_groups_loading),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (state.groups.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("telegram_groups_list"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.groups.forEach { group ->
                        val isSelected = group.chatId == state.selectedChatId
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { actions.onSelectGroup(group) }
                                .testTag("telegram_group_item_${group.chatId}"),
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else if (eInkMode) {
                                    MaterialTheme.colorScheme.outline
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { actions.onSelectGroup(group) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = group.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(R.string.telegram_group_members, group.memberCount),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = stringResource(R.string.telegram_group_selected_badge),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (!state.selectedChatTitle.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(
                        1.dp,
                        if (eInkMode) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Group,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.telegram_groups_selected_summary,
                                state.selectedChatTitle
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.telegram_groups_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = {
                    onDismissSheet()
                    actions.onOpenTelegramFiles()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("telegram_view_files_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.telegram_view_files_button))
            }

            OutlinedButton(
                onClick = actions.onDisconnect,
                enabled = !state.isDisconnecting,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("telegram_disconnect_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.LinkOff,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (state.isDisconnecting) {
                        stringResource(R.string.telegram_disconnecting)
                    } else {
                        stringResource(R.string.telegram_disconnect_button)
                    }
                )
            }
        }
    }
}

@Composable
internal fun resolveTelegramErrorMessage(
    errorKind: TelegramErrorKind,
    detail: String?
): String? {
    return when (errorKind) {
        TelegramErrorKind.NONE -> null
        TelegramErrorKind.NO_INTERNET -> stringResource(R.string.telegram_error_no_internet)
        TelegramErrorKind.INVALID_CODE -> stringResource(R.string.telegram_error_invalid_code)
        TelegramErrorKind.INVALID_PASSWORD -> stringResource(R.string.telegram_error_invalid_password)
        TelegramErrorKind.INVALID_CREDENTIALS -> stringResource(R.string.telegram_error_invalid_credentials)
        TelegramErrorKind.GENERIC -> {
            if (!detail.isNullOrBlank()) {
                stringResource(R.string.telegram_error_generic, detail)
            } else {
                stringResource(R.string.telegram_error_generic_fallback)
            }
        }
    }
}
