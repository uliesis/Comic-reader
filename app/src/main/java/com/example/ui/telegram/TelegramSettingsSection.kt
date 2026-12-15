package com.example.ui.telegram

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.telegram.TelegramAuthState
import com.example.data.telegram.TelegramGroupInfo
import com.example.ui.i18n.ProvideAppLocale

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
    val onOpenGroupPicker: () -> Unit = {},
    val onCloseGroupPicker: () -> Unit = {},
    val onGroupSearchQueryChange: (String) -> Unit = {},
    val onSelectGroupFromPicker: (TelegramGroupInfo) -> Unit = {},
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

        if (!isConnected) {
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
        }

        val errorMessage = resolveTelegramErrorMessage(state.errorKind, state.errorDetail)
        if (errorMessage != null && !state.isGroupPickerOpen) {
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
            // Compact connected state: status + selected group + Choose group + View files (if selected) + Disconnect
            val selectedTitle = state.selectedChatTitle?.takeIf { it.isNotBlank() }
            val hasSelectedGroup = state.selectedChatId != null && selectedTitle != null
            val selectedGroupDisplay = selectedTitle ?: stringResource(R.string.telegram_group_none)

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("telegram_selected_group_summary"),
                shape = RoundedCornerShape(12.dp),
                color = if (hasSelectedGroup) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                border = BorderStroke(
                    1.dp,
                    if (eInkMode) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Group,
                        contentDescription = null,
                        tint = if (hasSelectedGroup) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(
                            R.string.telegram_groups_selected_summary,
                            selectedGroupDisplay
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (hasSelectedGroup) FontWeight.Medium else FontWeight.Normal,
                        color = if (hasSelectedGroup) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = actions.onOpenGroupPicker,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("telegram_choose_group_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.telegram_choose_group_button))
            }

            if (hasSelectedGroup) {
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

    if (isConnected && state.isGroupPickerOpen) {
        TelegramFloatingGroupPickerDialog(
            state = state,
            eInkMode = eInkMode,
            onSearchQueryChange = actions.onGroupSearchQueryChange,
            onSelectGroup = actions.onSelectGroupFromPicker,
            onDismiss = actions.onCloseGroupPicker
        )
    }
}

@Composable
fun TelegramFloatingGroupPickerDialog(
    state: TelegramUiState,
    eInkMode: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSelectGroup: (TelegramGroupInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val displayedGroups = state.groupSearchResults ?: state.groups
    val trimmedQuery = state.groupSearchQuery.trim()
    val isBusy = state.isLoadingGroups || state.isSearchingGroups
    val errorMessage = resolveTelegramErrorMessage(state.errorKind, state.errorDetail)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        ProvideAppLocale {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 520.dp)
                    .testTag("telegram_group_picker_modal"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = if (eInkMode) 0.dp else 6.dp,
                shadowElevation = if (eInkMode) 0.dp else 10.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (eInkMode) {
                        MaterialTheme.colorScheme.outline
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Header: Title + Total count
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.telegram_choose_group_button),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val countLabel = if (displayedGroups.size == 1) {
                            stringResource(R.string.telegram_groups_count_single)
                        } else {
                            stringResource(R.string.telegram_groups_count, displayedGroups.size)
                        }
                        Text(
                            text = countLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("telegram_group_picker_count")
                        )
                    }

                    // Search bar
                    OutlinedTextField(
                        value = state.groupSearchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = {
                            Text(stringResource(R.string.telegram_group_search_placeholder))
                        },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null
                            )
                        },
                        trailingIcon = {
                            if (state.groupSearchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchQueryChange("") },
                                    modifier = Modifier.testTag("telegram_group_search_clear")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.telegram_group_search_clear)
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .testTag("telegram_group_search_input")
                    )

                    if (errorMessage != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp)
                                .testTag("telegram_picker_error_banner"),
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
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    HorizontalDivider(
                        color = if (eInkMode) {
                            MaterialTheme.colorScheme.outline
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )

                    // Independently scrollable list inside the floating modal
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 340.dp)
                            .testTag("telegram_group_picker_list"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isBusy) {
                            item(key = "picker_loading") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp, horizontal = 8.dp)
                                        .testTag("telegram_group_picker_loading"),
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
                                        text = if (state.isSearchingGroups) {
                                            stringResource(R.string.telegram_groups_searching)
                                        } else {
                                            stringResource(R.string.telegram_groups_loading)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        items(
                            items = displayedGroups,
                            key = { it.chatId }
                        ) { group ->
                            val isSelected = group.chatId == state.selectedChatId
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectGroup(group) }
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
                                        onClick = { onSelectGroup(group) }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = group.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val membersLabel = if (group.memberCount == 1) {
                                            stringResource(R.string.telegram_group_members_single)
                                        } else {
                                            stringResource(R.string.telegram_group_members, group.memberCount)
                                        }
                                        Text(
                                            text = membersLabel,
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

                        if (!isBusy && displayedGroups.isEmpty()) {
                            item(key = "picker_empty") {
                                Text(
                                    text = if (trimmedQuery.isNotEmpty()) {
                                        stringResource(R.string.telegram_group_not_found, trimmedQuery)
                                    } else {
                                        stringResource(R.string.telegram_groups_empty)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 16.dp)
                                        .testTag("telegram_group_picker_empty_message")
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        color = if (eInkMode) {
                            MaterialTheme.colorScheme.outline
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("telegram_picker_cancel_button")
                        ) {
                            Text(stringResource(R.string.telegram_group_picker_cancel))
                        }
                    }
                }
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
        TelegramErrorKind.INVALID_API_ID -> stringResource(R.string.telegram_error_invalid_api_id)
        TelegramErrorKind.INVALID_API_HASH -> stringResource(R.string.telegram_error_invalid_api_hash)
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
