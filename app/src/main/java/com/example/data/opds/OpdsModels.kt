package com.example.data.opds

import androidx.compose.runtime.Immutable

@Immutable
data class OpdsServer(
    val id: String,
    val name: String,
    val url: String,
    val username: String,
    val isConnected: Boolean = false,
    val createdAt: Long = 0L
)

@Immutable
data class OpdsConnectionTestResult(
    val success: Boolean,
    val serverMessage: String? = null,
    val statusCode: Int? = null
)

@Immutable
data class OpdsEntry(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val issueNumber: String? = null,
    val itemCount: Int? = null,
    val thumbnailUrl: String? = null,
    val subsectionUrl: String? = null,
    val acquisitionUrl: String? = null,
    val acquisitionMimeType: String? = null,
    val fileSizeBytes: Long? = null,
    val fileNameHint: String? = null,
    val isSectionHeader: Boolean = false
) {
    val isAcquisition: Boolean
        get() = !acquisitionUrl.isNullOrBlank()

    val isNavigation: Boolean
        get() = !subsectionUrl.isNullOrBlank() && !isAcquisition
}

@Immutable
data class OpdsFeed(
    val title: String,
    val entries: List<OpdsEntry>,
    val nextPageUrl: String? = null,
    val selfUrl: String? = null,
    val startUrl: String? = null
)
