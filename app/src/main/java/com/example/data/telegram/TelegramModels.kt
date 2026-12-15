package com.example.data.telegram

import java.text.NumberFormat
import java.util.Locale

enum class TelegramComicFormat(val label: String) {
    CBZ("CBZ"),
    CBR("CBR"),
    PDF("PDF")
}

sealed interface TelegramAuthState {
    data object Disconnected : TelegramAuthState
    data object Connecting : TelegramAuthState
    data class WaitingCode(val phoneNumber: String) : TelegramAuthState
    data class WaitingPassword(val passwordHint: String) : TelegramAuthState
    data class Connected(val userName: String) : TelegramAuthState
}

data class TelegramGroupInfo(
    val chatId: Long,
    val title: String,
    val memberCount: Int,
    val isChannel: Boolean
)

data class TelegramRawMessage(
    val messageId: Long,
    val dateSec: Int,
    val text: String?,
    val documentFileName: String? = null,
    val documentMimeType: String? = null,
    val documentSizeBytes: Long? = null,
    val documentFileId: Int? = null
)

data class TelegramComicFile(
    val messageId: Long,
    val fileId: Int,
    val displayName: String,
    val originalFileName: String,
    val sizeBytes: Long,
    val format: TelegramComicFormat,
    val messageDateSec: Int,
    val issueNumber: Double?
) {
    fun formattedSizeMiB(locale: Locale = Locale.getDefault()): String {
        val mib = sizeBytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0)
        val nf = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
            isGroupingUsed = false
        }
        return "${nf.format(mib)} MiB"
    }
}

data class TelegramSeriesGroup(
    val normalizedTag: String,
    val displayHashtag: String,
    val title: String,
    val authors: String,
    val synopsis: String,
    val headerMessageId: Long,
    val files: List<TelegramComicFile>,
    val isUnassigned: Boolean = false
)

data class TelegramStoredCredentials(
    val apiId: String = "",
    val apiHash: String = "",
    val phoneNumber: String = "",
    val selectedChatId: Long? = null,
    val selectedChatTitle: String? = null,
    val connectedUserName: String? = null,
    val isSessionAuthorized: Boolean = false
)
