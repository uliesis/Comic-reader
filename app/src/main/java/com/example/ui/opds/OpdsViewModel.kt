package com.example.ui.opds

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.opds.OpdsClient
import com.example.data.opds.OpdsConnectionTestResult
import com.example.data.opds.OpdsDownloadOutcome
import com.example.data.opds.OpdsDownloadRepository
import com.example.data.opds.OpdsEntry
import com.example.data.opds.OpdsParseException
import com.example.data.opds.OpdsServer
import com.example.data.opds.OpdsServerStore
import com.example.data.opds.OpdsUnsupportedFormatException
import com.example.ui.i18n.AppLocaleManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URL

@Immutable
data class OpdsFeedCrumb(
    val title: String,
    val url: String
)

@Immutable
data class OpdsDownloadProgressUi(
    val title: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
}

@Immutable
data class OpdsBrowserUiState(
    val server: OpdsServer? = null,
    val serverOriginUrl: String? = null,
    val basicAuthHeader: String? = null,
    val breadcrumbs: List<OpdsFeedCrumb> = emptyList(),
    val entries: List<OpdsEntry> = emptyList(),
    val nextPageUrl: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadMoreError: Boolean = false,
    val hasConnectionError: Boolean = false,
    val connectionErrorMessage: String? = null,
    val downloadProgress: OpdsDownloadProgressUi? = null,
    val downloadError: String? = null,
    val pendingFolderPickerEntry: OpdsEntry? = null,
    val readyToOpenDocumentUri: String? = null
) {
    val currentTitle: String
        get() = breadcrumbs.lastOrNull()?.title?.takeIf { it.isNotBlank() }
            ?: server?.name.orEmpty()

    val isAtRoot: Boolean
        get() = breadcrumbs.size <= 1
}

class OpdsViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val serverStore = OpdsServerStore(appContext)
    private val opdsClient = OpdsClient()
    private val downloadRepo = OpdsDownloadRepository(appContext, opdsClient = opdsClient)

    val servers: StateFlow<List<OpdsServer>> = serverStore.servers.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _browserState = MutableStateFlow(OpdsBrowserUiState())
    val browserState: StateFlow<OpdsBrowserUiState> = _browserState.asStateFlow()

    private var activePassword: String = ""
    private var activeFeedJob: Job? = null
    private var activeLoadMoreJob: Job? = null
    private var activeDownloadJob: Job? = null

    suspend fun testConnection(
        url: String,
        username: String,
        password: String
    ): OpdsConnectionTestResult {
        return opdsClient.testConnection(url = url, username = username, password = password)
    }

    fun addServer(
        name: String,
        url: String,
        username: String,
        password: String
    ) {
        viewModelScope.launch {
            serverStore.saveServer(
                name = name,
                url = url,
                username = username,
                password = password,
                isConnected = true
            )
        }
    }

    fun deleteServer(serverId: String) {
        viewModelScope.launch {
            serverStore.deleteServer(serverId)
        }
    }

    fun openServer(serverId: String) {
        activeFeedJob?.cancel()
        activeLoadMoreJob?.cancel()
        activeDownloadJob?.cancel()

        viewModelScope.launch {
            val server = serverStore.getServerById(serverId)
            if (server == null) {
                _browserState.value = OpdsBrowserUiState(hasConnectionError = true)
                return@launch
            }
            val password = serverStore.readPasswordForRequest(server.id)
            activePassword = password
            val authHeader = OpdsClient.buildBasicAuthHeader(server.username, password)
            val rootCrumb = OpdsFeedCrumb(title = server.name, url = server.url)
            _browserState.value = OpdsBrowserUiState(
                server = server,
                serverOriginUrl = server.url,
                basicAuthHeader = authHeader,
                breadcrumbs = listOf(rootCrumb),
                isLoading = true
            )
            loadFeedUrl(server, password, server.url, updateRootTitle = false)
        }
    }

    fun openSubsection(entry: OpdsEntry) {
        val targetUrl = entry.subsectionUrl ?: return
        val server = _browserState.value.server ?: return
        activeLoadMoreJob?.cancel()
        val crumb = OpdsFeedCrumb(title = entry.title, url = targetUrl)
        _browserState.update {
            it.copy(
                breadcrumbs = it.breadcrumbs + crumb,
                entries = emptyList(),
                nextPageUrl = null,
                isLoading = true,
                isLoadingMore = false,
                loadMoreError = false,
                hasConnectionError = false,
                connectionErrorMessage = null
            )
        }
        loadFeedUrl(server, activePassword, targetUrl, updateRootTitle = false)
    }

    fun navigateUpInCatalog(): Boolean {
        val crumbs = _browserState.value.breadcrumbs
        if (crumbs.size <= 1) return false
        val server = _browserState.value.server ?: return false
        val popped = crumbs.dropLast(1)
        val target = popped.last()
        activeLoadMoreJob?.cancel()
        _browserState.update {
            it.copy(
                breadcrumbs = popped,
                entries = emptyList(),
                nextPageUrl = null,
                isLoading = true,
                isLoadingMore = false,
                loadMoreError = false,
                hasConnectionError = false,
                connectionErrorMessage = null
            )
        }
        loadFeedUrl(server, activePassword, target.url, updateRootTitle = false)
        return true
    }

    fun retryCurrentFeed() {
        val state = _browserState.value
        val server = state.server ?: return
        val currentUrl = state.breadcrumbs.lastOrNull()?.url ?: server.url
        _browserState.update {
            it.copy(
                isLoading = true,
                loadMoreError = false,
                hasConnectionError = false,
                connectionErrorMessage = null
            )
        }
        loadFeedUrl(server, activePassword, currentUrl, updateRootTitle = false)
    }

    fun loadNextPage() {
        val state = _browserState.value
        val server = state.server ?: return
        val nextUrl = state.nextPageUrl ?: return
        if (state.isLoading || state.isLoadingMore) return

        activeLoadMoreJob?.cancel()
        activeLoadMoreJob = viewModelScope.launch {
            _browserState.update { it.copy(isLoadingMore = true, loadMoreError = false) }
            try {
                val nextFeed = opdsClient.fetchFeed(
                    url = nextUrl,
                    username = server.username,
                    password = activePassword
                )
                _browserState.update { current ->
                    val existingKeys = current.entries.map { entryDedupKey(it) }.toHashSet()
                    val appended = nextFeed.entries.filter { entry ->
                        existingKeys.add(entryDedupKey(entry))
                    }
                    current.copy(
                        entries = current.entries + appended,
                        nextPageUrl = nextFeed.nextPageUrl?.takeIf { it != nextUrl },
                        isLoadingMore = false,
                        loadMoreError = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _browserState.update {
                    it.copy(
                        isLoadingMore = false,
                        loadMoreError = true
                    )
                }
            }
        }
    }

    private fun entryDedupKey(entry: OpdsEntry): String {
        return "${entry.id}|${entry.isSectionHeader}|${entry.title}|${entry.acquisitionUrl ?: entry.subsectionUrl.orEmpty()}"
    }

    fun onEntryClicked(entry: OpdsEntry) {
        if (!entry.isAcquisition) {
            if (!entry.subsectionUrl.isNullOrBlank()) {
                openSubsection(entry)
            }
            return
        }
        if (!OpdsClient.isSupportedAcquisition(entry)) {
            _browserState.update {
                it.copy(
                    downloadError = AppLocaleManager.getString(
                        appContext,
                        R.string.opds_unsupported_format
                    )
                )
            }
            return
        }
        if (_browserState.value.downloadProgress != null) return

        viewModelScope.launch {
            val savedFolderUri = getAccessibleDownloadFolderUri()
            // Check if already downloaded locally (by name + size) BEFORE asking for folder or downloading
            val existingLocalUri = downloadRepo.findExistingLocalBookUri(entry, savedFolderUri)
            if (existingLocalUri != null) {
                _browserState.update { it.copy(readyToOpenDocumentUri = existingLocalUri) }
                return@launch
            }

            if (savedFolderUri == null) {
                _browserState.update { it.copy(pendingFolderPickerEntry = entry) }
            } else {
                startDownload(entry, savedFolderUri)
            }
        }
    }

    fun onDownloadFolderSelected(treeUri: Uri?) {
        val pendingEntry = _browserState.value.pendingFolderPickerEntry
        _browserState.update { it.copy(pendingFolderPickerEntry = null) }
        if (treeUri == null) return

        viewModelScope.launch {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            serverStore.setDownloadFolderUri(treeUri.toString())
            if (pendingEntry != null) {
                startDownload(pendingEntry, treeUri)
            }
        }
    }

    fun dismissFolderPickerPrompt() {
        _browserState.update { it.copy(pendingFolderPickerEntry = null) }
    }

    fun cancelActiveDownload() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        _browserState.update { it.copy(downloadProgress = null) }
    }

    fun dismissDownloadError() {
        _browserState.update { it.copy(downloadError = null) }
    }

    fun consumeReadyToOpenUri() {
        _browserState.update { it.copy(readyToOpenDocumentUri = null) }
    }

    fun authHeaderForThumbnail(thumbnailUrl: String?): String? {
        if (thumbnailUrl.isNullOrBlank()) return null
        val state = _browserState.value
        val header = state.basicAuthHeader ?: return null
        val originStr = state.serverOriginUrl ?: return null
        return runCatching {
            if (OpdsClient.isSameOrigin(URL(originStr), URL(thumbnailUrl))) header else null
        }.getOrNull()
    }

    private fun startDownload(entry: OpdsEntry, destinationFolderTreeUri: Uri) {
        val server = _browserState.value.server ?: return
        activeDownloadJob?.cancel()
        activeDownloadJob = viewModelScope.launch {
            _browserState.update {
                it.copy(
                    downloadProgress = OpdsDownloadProgressUi(
                        title = entry.title,
                        downloadedBytes = 0L,
                        totalBytes = entry.fileSizeBytes ?: -1L
                    ),
                    downloadError = null
                )
            }
            try {
                val outcome = downloadRepo.downloadOrOpenEntry(
                    entry = entry,
                    username = server.username,
                    password = activePassword,
                    destinationFolderTreeUri = destinationFolderTreeUri,
                    onProgress = { downloaded, total ->
                        _browserState.update { current ->
                            current.copy(
                                downloadProgress = OpdsDownloadProgressUi(
                                    title = entry.title,
                                    downloadedBytes = downloaded,
                                    totalBytes = total
                                )
                            )
                        }
                    }
                )
                when (outcome) {
                    is OpdsDownloadOutcome.ReadyToOpen -> {
                        _browserState.update {
                            it.copy(
                                downloadProgress = null,
                                readyToOpenDocumentUri = outcome.documentUri
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                _browserState.update { it.copy(downloadProgress = null) }
                throw e
            } catch (_: OpdsUnsupportedFormatException) {
                _browserState.update {
                    it.copy(
                        downloadProgress = null,
                        downloadError = AppLocaleManager.getString(
                            appContext,
                            R.string.opds_unsupported_format
                        )
                    )
                }
            } catch (e: Throwable) {
                _browserState.update {
                    it.copy(
                        downloadProgress = null,
                        downloadError = e.localizedMessage?.take(180) ?: ""
                    )
                }
            }
        }
    }

    private suspend fun getAccessibleDownloadFolderUri(): Uri? {
        val stored = serverStore.getDownloadFolderUriOnce() ?: return null
        val uri = runCatching { Uri.parse(stored) }.getOrNull() ?: return null
        val hasAccess = runCatching {
            val doc = DocumentFile.fromTreeUri(appContext, uri)
            doc != null && doc.exists() && doc.canWrite()
        }.getOrDefault(false)
        return if (hasAccess) uri else null
    }

    private fun loadFeedUrl(
        server: OpdsServer,
        password: String,
        url: String,
        updateRootTitle: Boolean
    ) {
        activeFeedJob?.cancel()
        activeFeedJob = viewModelScope.launch {
            try {
                val feed = opdsClient.fetchFeed(
                    url = url,
                    username = server.username,
                    password = password
                )
                serverStore.updateConnectionStatus(server.id, true)
                _browserState.update { current ->
                    val updatedCrumbs = if (updateRootTitle && current.breadcrumbs.size == 1 && feed.title.isNotBlank()) {
                        listOf(current.breadcrumbs.first().copy(title = feed.title))
                    } else {
                        current.breadcrumbs
                    }
                    current.copy(
                        server = current.server?.copy(isConnected = true),
                        breadcrumbs = updatedCrumbs,
                        entries = feed.entries,
                        nextPageUrl = feed.nextPageUrl?.takeIf { it != url },
                        isLoading = false,
                        hasConnectionError = false,
                        connectionErrorMessage = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val detailMessage = if (t is OpdsParseException) {
                    AppLocaleManager.getString(
                        appContext,
                        R.string.opds_parse_error_content_type,
                        t.receivedContentType
                    )
                } else {
                    null
                }
                serverStore.updateConnectionStatus(server.id, false)
                _browserState.update { current ->
                    current.copy(
                        server = current.server?.copy(isConnected = false),
                        entries = emptyList(),
                        nextPageUrl = null,
                        isLoading = false,
                        hasConnectionError = true,
                        connectionErrorMessage = detailMessage
                    )
                }
            }
        }
    }
}
