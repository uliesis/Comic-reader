package com.example.ui.opds

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.opds.OpdsConnectionTestResult
import com.example.ui.i18n.LocalizedAlertDialog as AlertDialog
import com.example.ui.i18n.ProvideAppLocale
import kotlinx.coroutines.launch

@Composable
fun AddOpdsServerDialog(
    onDismiss: () -> Unit,
    onTestConnection: suspend (url: String, username: String, password: String) -> OpdsConnectionTestResult,
    onSaveServer: (name: String, url: String, username: String, password: String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<OpdsConnectionTestResult?>(null) }

    val canTest = !isTesting && url.isNotBlank()
    val canSave = !isTesting &&
        testResult?.success == true &&
        name.trim().isNotEmpty() &&
        url.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            ProvideAppLocale {
                Text(
                    text = stringResource(R.string.opds_add_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            ProvideAppLocale {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.opds_field_name)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("opds_input_name")
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = {
                            url = it
                            testResult = null
                        },
                        label = { Text(stringResource(R.string.opds_field_url)) },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.opds_field_url_placeholder),
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("opds_input_url")
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = {
                            username = it
                            testResult = null
                        },
                        label = { Text(stringResource(R.string.opds_field_username)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("opds_input_username")
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            testResult = null
                        },
                        label = { Text(stringResource(R.string.opds_field_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("opds_input_password")
                    )

                    OutlinedButton(
                        onClick = {
                            isTesting = true
                            testResult = null
                            val rawUrl = url.trim()
                            val rawUser = username.trim()
                            val rawPass = password
                            coroutineScope.launch {
                                val result = runCatching {
                                    onTestConnection(rawUrl, rawUser, rawPass)
                                }.getOrElse { err ->
                                    OpdsConnectionTestResult(
                                        success = false,
                                        serverMessage = err.localizedMessage?.take(140)
                                    )
                                }
                                testResult = result
                                isTesting = false
                            }
                        },
                        enabled = canTest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("opds_test_connection_button")
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.opds_testing_connection))
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.WifiFind,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.opds_test_connection))
                        }
                    }

                    testResult?.let { result ->
                        val statusColor = if (result.success) {
                            Color(0xFF2E7D32)
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                        val statusText = when {
                            result.success -> stringResource(R.string.opds_test_connected)
                            !result.serverMessage.isNullOrBlank() -> stringResource(
                                R.string.opds_test_error_detail,
                                result.serverMessage
                            )
                            else -> stringResource(R.string.opds_test_error)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (result.success) {
                                    Icons.Outlined.CheckCircle
                                } else {
                                    Icons.Outlined.ErrorOutline
                                },
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = statusColor,
                                modifier = Modifier.testTag("opds_test_status_text")
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            ProvideAppLocale {
                Button(
                    onClick = {
                        onSaveServer(
                            name.trim(),
                            url.trim(),
                            username.trim(),
                            password
                        )
                    },
                    enabled = canSave,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("opds_save_server_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        },
        dismissButton = {
            ProvideAppLocale {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("opds_cancel_add_button")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}
