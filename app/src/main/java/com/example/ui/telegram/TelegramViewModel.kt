package com.example.ui.telegram

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.telegram.EncryptedTelegramStore
import com.example.data.telegram.TdLibClientGateway
import com.example.data.telegram.TelegramAuthState
import com.example.data.telegram.TelegramClientGateway
import com.example.data.telegram.TelegramGroupInfo
import com.example.data.telegram.TelegramMessageGrouper
import com.example.data.telegram.TelegramRawMessage
import com.example.data.telegram.TelegramSeriesGroup
import com.example.data.telegram.TelegramGatewayResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale

enum class TelegramErrorKind {
    NONE,
    NO_INTERNET,
    INVALID_CODE,
    INVALID_PASSWORD,
    INVALID_API_ID,
    INVALID_API_HASH,
    INVALID_CREDENTIALS,
    GENERIC
}

data class TelegramUiState(
    val apiIdInput: String = "",
    val apiHashInput: String = "",
    val phoneNumberInput: String = "",
    val authCodeInput: String = "",
    val passwordInput: String = "",
    val authState: TelegramAuthState = TelegramAuthState.Disconnected,
    val isSubmittingCode: Boolean = false,
    val isDisconnecting: Boolean = false,
    val errorKind: TelegramErrorKind = TelegramErrorKind.NONE,
    val errorDetail: String? = null,
    val groups: List<TelegramGroupInfo> = emptyList(),
    val isLoadingGroups: Boolean = false,
    val isGroupPickerOpen: Boolean = false,
    val groupSearchQuery: String = "",
    val groupSearchResults: List<TelegramGroupInfo>? = null,
    val isSearchingGroups: Boolean = false,
    val selectedChatId: Long? = null,
    val selectedChatTitle: String? = null,
    val seriesGroups: List<TelegramSeriesGroup> = emptyList(),
    val isLoadingHistory: Boolean = false,
    val isRefreshingHistory: Boolean = false,
    val hasMoreHistory: Boolean = true,
    val totalLoadedMessages: Int = 0
)

/**
 * Manages Telegram connection, encrypted credential persistence, private group selection,
 * and paginated 50-message history listing (Phase 1 — listing only, no downloads).
 *
 * Lazily instantiates [TdLibClientGateway] only on first Telegram interaction so TDLib
 * native libraries are NEVER loaded on app startup.
 */
class TelegramViewModel @JvmOverloads constructor(
    application: Application,
    private val store: EncryptedTelegramStore = EncryptedTelegramStore(application),
    private val gatewayFactory: () -> TelegramClientGateway = { TdLibClientGateway(application) }
) : AndroidViewModel(application) {

    private var gatewayInstance: TelegramClientGateway? = null
    private var gatewayObserverJob: Job? = null
    private var historyLoadJob: Job? = null
    private var groupSearchJob: Job? = null

    private val rawMessagesById = LinkedHashMap<Long, TelegramRawMessage>()
    private var oldestFetchedMessageId: Long = 0L
    private var hasInitializedHistoryForChatId: Long? = null
    private var pendingFilesScreenLoad: Boolean = false

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<TelegramUiState> = _uiState.asStateFlow()

    private fun buildInitialState(): TelegramUiState {
        val saved = store.readCredentials()
        val initialAuth = if (saved.isSessionAuthorized && !saved.connectedUserName.isNullOrBlank()) {
            TelegramAuthState.Connected(saved.connectedUserName)
        } else {
            TelegramAuthState.Disconnected
        }
        return TelegramUiState(
            apiIdInput = saved.apiId,
            apiHashInput = saved.apiHash,
            phoneNumberInput = saved.phoneNumber,
            authState = initialAuth,
            selectedChatId = saved.selectedChatId,
            selectedChatTitle = saved.selectedChatTitle
        )
    }

    private fun getOrCreateGateway(): TelegramClientGateway {
        gatewayInstance?.let { return it }
        val created = gatewayFactory()
        gatewayInstance = created
        gatewayObserverJob?.cancel()
        gatewayObserverJob = viewModelScope.launch {
            launch {
                created.authState.collect { auth ->
                    _uiState.update { cur ->
                        val effectiveAuth = if (
                            auth is TelegramAuthState.Connecting &&
                            cur.authState is TelegramAuthState.Connected
                        ) {
                            cur.authState
                        } else {
                            auth
                        }
                        cur.copy(
                            authState = effectiveAuth,
                            isSubmittingCode = false,
                            authCodeInput = if (auth is TelegramAuthState.Connected) "" else cur.authCodeInput,
                            passwordInput = if (auth is TelegramAuthState.Connected) "" else cur.passwordInput
                        )
                    }
                    if (auth is TelegramAuthState.Connected) {
                        store.saveSessionAuthorized(auth.userName)
                        loadPrivateGroupsInternal(autoSelectIfUnset = true)
                        val activeQuery = _uiState.value.groupSearchQuery.trim()
                        if (_uiState.value.isGroupPickerOpen && activeQuery.isNotEmpty()) {
                            runLiveGroupSearch(activeQuery, debounceMs = 0L)
                        }
                    }
                }
            }
            launch {
                created.lastAuthError.collect { err ->
                    if (err != null) {
                        _uiState.update {
                            it.copy(
                                errorKind = TelegramErrorKind.GENERIC,
                                errorDetail = err.message.takeIf { msg -> msg.isNotBlank() },
                                isSubmittingCode = false
                            )
                        }
                    }
                }
            }
        }
        return created
    }

    fun onApiIdChange(value: String) {
        _uiState.update { it.copy(apiIdInput = value, errorKind = TelegramErrorKind.NONE, errorDetail = null) }
    }

    fun onApiHashChange(value: String) {
        _uiState.update { it.copy(apiHashInput = value.trim(), errorKind = TelegramErrorKind.NONE, errorDetail = null) }
    }

    fun onPhoneNumberChange(value: String) {
        _uiState.update { it.copy(phoneNumberInput = value, errorKind = TelegramErrorKind.NONE, errorDetail = null) }
    }

    fun onAuthCodeChange(value: String) {
        _uiState.update { it.copy(authCodeInput = value.trim(), errorKind = TelegramErrorKind.NONE, errorDetail = null) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(passwordInput = value, errorKind = TelegramErrorKind.NONE, errorDetail = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorKind = TelegramErrorKind.NONE, errorDetail = null) }
    }

    fun connect() {
        val state = _uiState.value
        val rawApiId = state.apiIdInput
        if (rawApiId.isEmpty() || !rawApiId.all { it.isDigit() }) {
            _uiState.update {
                it.copy(
                    errorKind = TelegramErrorKind.INVALID_API_ID,
                    errorDetail = null
                )
            }
            return
        }
        val apiIdInt = rawApiId.toIntOrNull()
        if (apiIdInt == null || apiIdInt <= 0) {
            _uiState.update {
                it.copy(
                    errorKind = TelegramErrorKind.INVALID_API_ID,
                    errorDetail = null
                )
            }
            return
        }

        val apiHash = state.apiHashInput.trim()
        if (apiHash != state.apiHashInput) {
            _uiState.update { it.copy(apiHashInput = apiHash) }
        }
        if (apiHash.length != 32 || apiHash.any { it.isWhitespace() }) {
            _uiState.update {
                it.copy(
                    errorKind = TelegramErrorKind.INVALID_API_HASH,
                    errorDetail = null
                )
            }
            return
        }

        val phone = state.phoneNumberInput.trim()
        if (phone.isEmpty()) {
            _uiState.update {
                it.copy(
                    errorKind = TelegramErrorKind.INVALID_CREDENTIALS,
                    errorDetail = null
                )
            }
            return
        }

        // Persist trimmed & encrypted credentials immediately so invalid codes never wipe them
        store.saveCredentials(rawApiId.trim(), apiHash, phone)

        val gw = getOrCreateGateway()
        if (!gw.isNetworkAvailable()) {
            _uiState.update {
                it.copy(
                    errorKind = TelegramErrorKind.NO_INTERNET,
                    errorDetail = null
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(errorKind = TelegramErrorKind.NONE, errorDetail = null) }
            val dbKey = store.getOrCreateDatabaseEncryptionKey()
            when (val res = gw.connect(apiIdInt, apiHash, phone, dbKey)) {
                is TelegramGatewayResult.Success -> Unit
                TelegramGatewayResult.NoInternet -> _uiState.update {
                    it.copy(
                        authState = TelegramAuthState.Disconnected,
                        errorKind = TelegramErrorKind.NO_INTERNET,
                        errorDetail = null
                    )
                }
                TelegramGatewayResult.InvalidCode -> _uiState.update {
                    it.copy(errorKind = TelegramErrorKind.INVALID_CODE, errorDetail = null)
                }
                TelegramGatewayResult.InvalidPassword -> _uiState.update {
                    it.copy(errorKind = TelegramErrorKind.INVALID_PASSWORD, errorDetail = null)
                }
                is TelegramGatewayResult.Failure -> _uiState.update {
                    it.copy(
                        authState = TelegramAuthState.Disconnected,
                        errorKind = TelegramErrorKind.GENERIC,
                        errorDetail = res.message.takeIf { m -> m.isNotBlank() }
                    )
                }
            }
        }
    }

    fun submitAuthCode() {
        val code = _uiState.value.authCodeInput.trim()
        if (code.isEmpty()) {
            _uiState.update { it.copy(errorKind = TelegramErrorKind.INVALID_CODE, errorDetail = null) }
            return
        }
        val gw = getOrCreateGateway()
        if (!gw.isNetworkAvailable()) {
            _uiState.update { it.copy(errorKind = TelegramErrorKind.NO_INTERNET, errorDetail = null) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingCode = true, errorKind = TelegramErrorKind.NONE, errorDetail = null) }
            when (val res = gw.submitAuthCode(code)) {
                is TelegramGatewayResult.Success -> {
                    _uiState.update { it.copy(isSubmittingCode = false) }
                }
                TelegramGatewayResult.NoInternet -> {
                    _uiState.update {
                        it.copy(
                            isSubmittingCode = false,
                            errorKind = TelegramErrorKind.NO_INTERNET,
                            errorDetail = null
                        )
                    }
                }
                TelegramGatewayResult.InvalidCode -> {
                    // Preserve api_id, api_hash, and phone number untouched
                    _uiState.update {
                        it.copy(
                            isSubmittingCode = false,
                            authCodeInput = "",
                            errorKind = TelegramErrorKind.INVALID_CODE,
                            errorDetail = null
                        )
                    }
                }
                TelegramGatewayResult.InvalidPassword -> {
                    _uiState.update {
                        it.copy(
                            isSubmittingCode = false,
                            errorKind = TelegramErrorKind.INVALID_PASSWORD,
                            errorDetail = null
                        )
                    }
                }
                is TelegramGatewayResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isSubmittingCode = false,
                            errorKind = TelegramErrorKind.GENERIC,
                            errorDetail = res.message.takeIf { m -> m.isNotBlank() }
                        )
                    }
                }
            }
        }
    }

    fun submitPassword() {
        val password = _uiState.value.passwordInput
        if (password.isEmpty()) {
            _uiState.update { it.copy(errorKind = TelegramErrorKind.INVALID_PASSWORD, errorDetail = null) }
            return
        }
        val gw = getOrCreateGateway()
        if (!gw.isNetworkAvailable()) {
            _uiState.update { it.copy(errorKind = TelegramErrorKind.NO_INTERNET, errorDetail = null) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingCode = true, errorKind = TelegramErrorKind.NONE, errorDetail = null) }
            when (val res = gw.submitPassword(password)) {
                is TelegramGatewayResult.Success -> _uiState.update { it.copy(isSubmittingCode = false) }
                TelegramGatewayResult.NoInternet -> _uiState.update {
                    it.copy(isSubmittingCode = false, errorKind = TelegramErrorKind.NO_INTERNET, errorDetail = null)
                }
                TelegramGatewayResult.InvalidPassword -> _uiState.update {
                    it.copy(
                        isSubmittingCode = false,
                        passwordInput = "",
                        errorKind = TelegramErrorKind.INVALID_PASSWORD,
                        errorDetail = null
                    )
                }
                TelegramGatewayResult.InvalidCode -> _uiState.update {
                    it.copy(isSubmittingCode = false, errorKind = TelegramErrorKind.INVALID_CODE, errorDetail = null)
                }
                is TelegramGatewayResult.Failure -> _uiState.update {
                    it.copy(
                        isSubmittingCode = false,
                        errorKind = TelegramErrorKind.GENERIC,
                        errorDetail = res.message.takeIf { m -> m.isNotBlank() }
                    )
                }
            }
        }
    }

    fun disconnect() {
        historyLoadJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(isDisconnecting = true, errorKind = TelegramErrorKind.NONE, errorDetail = null) }
            gatewayInstance?.disconnect()
            store.clearSessionData()
            rawMessagesById.clear()
            oldestFetchedMessageId = 0L
            hasInitializedHistoryForChatId = null
            _uiState.update {
                it.copy(
                    authState = TelegramAuthState.Disconnected,
                    authCodeInput = "",
                    passwordInput = "",
                    isDisconnecting = false,
                    isSubmittingCode = false,
                    groups = emptyList(),
                    isLoadingGroups = false,
                    isGroupPickerOpen = false,
                    groupSearchQuery = "",
                    groupSearchResults = null,
                    isSearchingGroups = false,
                    selectedChatId = null,
                    selectedChatTitle = null,
                    seriesGroups = emptyList(),
                    isLoadingHistory = false,
                    isRefreshingHistory = false,
                    hasMoreHistory = true,
                    totalLoadedMessages = 0
                )
            }
        }
    }

    /**
     * Lazily resumes an already-authorized TDLib session when the user opens the Telegram
     * settings section (to refresh groups) or enters the Telegram files screen.
     */
    fun ensureSessionReadyForTelegramScreen() {
        val saved = store.readCredentials()
        val apiIdInt = saved.apiId.toIntOrNull()
        val apiHash = saved.apiHash
        if (!saved.isSessionAuthorized || apiIdInt == null || apiHash.isBlank()) {
            return
        }

        val gw = getOrCreateGateway()
        if (!gw.isNetworkAvailable()) {
            _uiState.update { it.copy(errorKind = TelegramErrorKind.NO_INTERNET, errorDetail = null) }
            return
        }

        viewModelScope.launch {
            if (gw.authState.value !is TelegramAuthState.Connected) {
                val dbKey = store.getOrCreateDatabaseEncryptionKey()
                gw.resumeExistingSession(apiIdInt, apiHash, dbKey)
            } else {
                if (_uiState.value.groups.isEmpty()) {
                    loadPrivateGroupsInternal(autoSelectIfUnset = true)
                }
                val chatId = _uiState.value.selectedChatId
                if (chatId != null && hasInitializedHistoryForChatId != chatId) {
                    loadInitialHistory(chatId)
                }
            }
        }
    }

    fun openGroupPicker() {
        groupSearchJob?.cancel()
        _uiState.update {
            it.copy(
                isGroupPickerOpen = true,
                groupSearchQuery = "",
                groupSearchResults = null,
                isSearchingGroups = false,
                errorKind = TelegramErrorKind.NONE,
                errorDetail = null
            )
        }
        val gw = getOrCreateGateway()
        if (!gw.isNetworkAvailable()) {
            _uiState.update { it.copy(errorKind = TelegramErrorKind.NO_INTERNET, errorDetail = null) }
            return
        }
        viewModelScope.launch {
            if (gw.authState.value !is TelegramAuthState.Connected) {
                val saved = store.readCredentials()
                val apiIdInt = saved.apiId.toIntOrNull()
                if (saved.isSessionAuthorized && apiIdInt != null && saved.apiHash.isNotBlank()) {
                    _uiState.update { it.copy(isLoadingGroups = true) }
                    gw.resumeExistingSession(apiIdInt, saved.apiHash, store.getOrCreateDatabaseEncryptionKey())
                }
                return@launch
            }
            loadPrivateGroupsInternal(autoSelectIfUnset = false)
        }
    }

    fun closeGroupPicker() {
        groupSearchJob?.cancel()
        _uiState.update {
            it.copy(
                isGroupPickerOpen = false,
                groupSearchQuery = "",
                groupSearchResults = null,
                isSearchingGroups = false
            )
        }
    }

    fun onGroupSearchQueryChange(query: String) {
        _uiState.update {
            it.copy(
                groupSearchQuery = query,
                errorKind = TelegramErrorKind.NONE,
                errorDetail = null
            )
        }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            groupSearchJob?.cancel()
            _uiState.update {
                it.copy(
                    groupSearchResults = null,
                    isSearchingGroups = false
                )
            }
            return
        }
        runLiveGroupSearch(trimmed, debounceMs = GROUP_SEARCH_DEBOUNCE_MS)
    }

    fun selectGroupFromPicker(group: TelegramGroupInfo) {
        selectGroup(group)
        closeGroupPicker()
    }

    private fun runLiveGroupSearch(trimmedQuery: String, debounceMs: Long) {
        val gw = getOrCreateGateway()
        if (!gw.isNetworkAvailable()) {
            _uiState.update {
                it.copy(
                    isSearchingGroups = false,
                    errorKind = TelegramErrorKind.NO_INTERNET,
                    errorDetail = null
                )
            }
            return
        }
        groupSearchJob?.cancel()
        groupSearchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearchingGroups = true) }
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            if (gw.authState.value !is TelegramAuthState.Connected) {
                val saved = store.readCredentials()
                val apiIdInt = saved.apiId.toIntOrNull()
                if (saved.isSessionAuthorized && apiIdInt != null && saved.apiHash.isNotBlank()) {
                    gw.resumeExistingSession(apiIdInt, saved.apiHash, store.getOrCreateDatabaseEncryptionKey())
                }
                return@launch
            }

            val normalizedQuery = normalizeGroupSearchKey(trimmedQuery)
            val localMatches = _uiState.value.groups.filter {
                normalizeGroupSearchKey(it.title).contains(normalizedQuery)
            }

            when (val res = gw.searchGroups(trimmedQuery)) {
                is TelegramGatewayResult.Success -> {
                    val mergedById = LinkedHashMap<Long, TelegramGroupInfo>()
                    for (g in localMatches) {
                        mergedById[g.chatId] = g
                    }
                    for (g in res.data) {
                        mergedById[g.chatId] = g
                    }
                    val sorted = mergedById.values.sortedWith(
                        compareBy<TelegramGroupInfo> { normalizeGroupSearchKey(it.title) }
                            .thenBy { it.title.lowercase(Locale.ROOT) }
                            .thenBy { it.chatId }
                    )
                    // Also cache any newly discovered chats into the loaded groups list
                    val allById = LinkedHashMap<Long, TelegramGroupInfo>()
                    for (g in _uiState.value.groups) allById[g.chatId] = g
                    for (g in res.data) allById[g.chatId] = g
                    val updatedAll = allById.values.sortedWith(
                        compareBy<TelegramGroupInfo> { normalizeGroupSearchKey(it.title) }
                            .thenBy { it.title.lowercase(Locale.ROOT) }
                            .thenBy { it.chatId }
                    )
                    _uiState.update {
                        it.copy(
                            groups = updatedAll,
                            groupSearchResults = sorted,
                            isSearchingGroups = false
                        )
                    }
                }
                TelegramGatewayResult.NoInternet -> {
                    _uiState.update {
                        it.copy(
                            groupSearchResults = localMatches,
                            isSearchingGroups = false,
                            errorKind = TelegramErrorKind.NO_INTERNET,
                            errorDetail = null
                        )
                    }
                }
                is TelegramGatewayResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            groupSearchResults = localMatches,
                            isSearchingGroups = false,
                            errorKind = TelegramErrorKind.GENERIC,
                            errorDetail = res.message.takeIf { m -> m.isNotBlank() }
                        )
                    }
                }
                else -> {
                    _uiState.update {
                        it.copy(
                            groupSearchResults = localMatches,
                            isSearchingGroups = false
                        )
                    }
                }
            }
        }
    }

    fun refreshPrivateGroups() {
        val gw = getOrCreateGateway()
        if (!gw.isNetworkAvailable()) {
            _uiState.update { it.copy(errorKind = TelegramErrorKind.NO_INTERNET, errorDetail = null) }
            return
        }
        viewModelScope.launch {
            if (gw.authState.value !is TelegramAuthState.Connected) {
                val saved = store.readCredentials()
                val apiIdInt = saved.apiId.toIntOrNull()
                if (saved.isSessionAuthorized && apiIdInt != null && saved.apiHash.isNotBlank()) {
                    gw.resumeExistingSession(apiIdInt, saved.apiHash, store.getOrCreateDatabaseEncryptionKey())
                }
                return@launch
            }
            loadPrivateGroupsInternal(autoSelectIfUnset = true)
        }
    }

    fun selectGroup(group: TelegramGroupInfo) {
        store.saveSelectedChat(group.chatId, group.title)
        val chatChanged = _uiState.value.selectedChatId != group.chatId
        _uiState.update {
            it.copy(
                selectedChatId = group.chatId,
                selectedChatTitle = group.title,
                errorKind = TelegramErrorKind.NONE,
                errorDetail = null
            )
        }
        if (chatChanged) {
            rawMessagesById.clear()
            oldestFetchedMessageId = 0L
            hasInitializedHistoryForChatId = null
            _uiState.update {
                it.copy(
                    seriesGroups = emptyList(),
                    hasMoreHistory = true,
                    totalLoadedMessages = 0
                )
            }
        }
    }

    fun onEnterTelegramFilesScreen() {
        val state = _uiState.value
        val saved = store.readCredentials()
        val gw = getOrCreateGateway()
        if (!gw.isNetworkAvailable()) {
            _uiState.update { it.copy(errorKind = TelegramErrorKind.NO_INTERNET, errorDetail = null) }
            return
        }

        pendingFilesScreenLoad = true
        viewModelScope.launch {
            val currentGatewayAuth = gw.authState.value
            if (currentGatewayAuth !is TelegramAuthState.Connected && saved.isSessionAuthorized) {
                val apiIdInt = saved.apiId.toIntOrNull()
                if (apiIdInt != null && saved.apiHash.isNotBlank()) {
                    _uiState.update { it.copy(isLoadingHistory = true, errorKind = TelegramErrorKind.NONE, errorDetail = null) }
                    gw.resumeExistingSession(apiIdInt, saved.apiHash, store.getOrCreateDatabaseEncryptionKey())
                }
                return@launch
            }

            if (_uiState.value.groups.isEmpty() && currentGatewayAuth is TelegramAuthState.Connected) {
                loadPrivateGroupsInternal(autoSelectIfUnset = true)
            }

            val chatId = _uiState.value.selectedChatId ?: state.selectedChatId
            if (chatId != null && hasInitializedHistoryForChatId != chatId && !_uiState.value.isLoadingHistory) {
                pendingFilesScreenLoad = false
                loadInitialHistory(chatId)
            } else {
                pendingFilesScreenLoad = false
            }
        }
    }

    fun refreshHistory() {
        val chatId = _uiState.value.selectedChatId ?: return
        val gw = getOrCreateGateway()
        if (!gw.isNetworkAvailable()) {
            _uiState.update {
                it.copy(
                    isRefreshingHistory = false,
                    isLoadingHistory = false,
                    errorKind = TelegramErrorKind.NO_INTERNET,
                    errorDetail = null
                )
            }
            return
        }
        historyLoadJob?.cancel()
        historyLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRefreshingHistory = true,
                    isLoadingHistory = false,
                    errorKind = TelegramErrorKind.NONE,
                    errorDetail = null
                )
            }
            rawMessagesById.clear()
            oldestFetchedMessageId = 0L
            hasInitializedHistoryForChatId = chatId
            fetchBatchInternal(gw, chatId, isRefresh = true)
        }
    }

    fun loadMoreHistory() {
        val state = _uiState.value
        val chatId = state.selectedChatId ?: return
        if (state.isLoadingHistory || state.isRefreshingHistory || !state.hasMoreHistory) return
        val gw = getOrCreateGateway()
        if (!gw.isNetworkAvailable()) {
            _uiState.update { it.copy(errorKind = TelegramErrorKind.NO_INTERNET, errorDetail = null) }
            return
        }
        historyLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingHistory = true, errorKind = TelegramErrorKind.NONE, errorDetail = null) }
            fetchBatchInternal(gw, chatId, isRefresh = false)
        }
    }

    private fun loadInitialHistory(chatId: Long) {
        val gw = getOrCreateGateway()
        if (!gw.isNetworkAvailable()) {
            _uiState.update { it.copy(errorKind = TelegramErrorKind.NO_INTERNET, errorDetail = null) }
            return
        }
        historyLoadJob?.cancel()
        historyLoadJob = viewModelScope.launch {
            rawMessagesById.clear()
            oldestFetchedMessageId = 0L
            hasInitializedHistoryForChatId = chatId
            _uiState.update {
                it.copy(
                    isLoadingHistory = true,
                    isRefreshingHistory = false,
                    hasMoreHistory = true,
                    errorKind = TelegramErrorKind.NONE,
                    errorDetail = null
                )
            }
            fetchBatchInternal(gw, chatId, isRefresh = false)
        }
    }

    private suspend fun loadPrivateGroupsInternal(autoSelectIfUnset: Boolean) {
        val gw = gatewayInstance ?: return
        _uiState.update { it.copy(isLoadingGroups = true) }
        when (val res = gw.loadPrivateGroups()) {
            is TelegramGatewayResult.Success -> {
                val groups = res.data.sortedWith(
                    compareBy<TelegramGroupInfo> { normalizeGroupSearchKey(it.title) }
                        .thenBy { it.title.lowercase(Locale.ROOT) }
                        .thenBy { it.chatId }
                )
                val currentSelectedId = _uiState.value.selectedChatId
                val matchingCurrent = groups.firstOrNull { it.chatId == currentSelectedId }
                val defaultPick = when {
                    matchingCurrent != null -> matchingCurrent
                    autoSelectIfUnset -> groups.firstOrNull {
                        normalizeGroupSearchKey(it.title) == normalizeGroupSearchKey(TdLibClientGateway.DEFAULT_GROUP_NAME)
                    }
                    else -> null
                }
                if (defaultPick != null) {
                    store.saveSelectedChat(defaultPick.chatId, defaultPick.title)
                }
                _uiState.update {
                    it.copy(
                        groups = groups,
                        isLoadingGroups = false,
                        selectedChatId = defaultPick?.chatId ?: it.selectedChatId,
                        selectedChatTitle = defaultPick?.title ?: it.selectedChatTitle
                    )
                }
                val targetChatId = defaultPick?.chatId ?: _uiState.value.selectedChatId
                if (pendingFilesScreenLoad && targetChatId != null && hasInitializedHistoryForChatId != targetChatId) {
                    pendingFilesScreenLoad = false
                    loadInitialHistory(targetChatId)
                } else if (pendingFilesScreenLoad && targetChatId == null) {
                    pendingFilesScreenLoad = false
                    _uiState.update { it.copy(isLoadingHistory = false) }
                }
            }
            TelegramGatewayResult.NoInternet -> {
                _uiState.update {
                    it.copy(
                        isLoadingGroups = false,
                        errorKind = TelegramErrorKind.NO_INTERNET,
                        errorDetail = null
                    )
                }
            }
            is TelegramGatewayResult.Failure -> {
                _uiState.update {
                    it.copy(
                        isLoadingGroups = false,
                        errorKind = TelegramErrorKind.GENERIC,
                        errorDetail = res.message.takeIf { m -> m.isNotBlank() }
                    )
                }
            }
            else -> _uiState.update { it.copy(isLoadingGroups = false) }
        }
    }

    private suspend fun fetchBatchInternal(
        gw: TelegramClientGateway,
        chatId: Long,
        isRefresh: Boolean
    ) {
        var reachedEnd = false
        var fetchedCount = 0
        var attempts = 0
        var errorResult: TelegramGatewayResult<*>? = null

        // TDLib GetChatHistory can return a tiny cached priming batch (e.g. 1 message) before
        // fetching from server; up to 3 calls fill a 50-message batch cleanly without over-fetching.
        while (fetchedCount < HISTORY_BATCH_SIZE && !reachedEnd && attempts < 3) {
            attempts++
            val remaining = (HISTORY_BATCH_SIZE - fetchedCount).coerceAtLeast(1)
            when (val res = gw.loadChatHistoryBatch(chatId, oldestFetchedMessageId, remaining)) {
                is TelegramGatewayResult.Success -> {
                    val batch = res.data
                    for (msg in batch.messages) {
                        rawMessagesById[msg.messageId] = msg
                    }
                    if (batch.oldestMessageId > 0L &&
                        (oldestFetchedMessageId == 0L || batch.oldestMessageId < oldestFetchedMessageId)
                    ) {
                        oldestFetchedMessageId = batch.oldestMessageId
                    }
                    if (batch.reachedEnd || batch.messages.isEmpty()) {
                        reachedEnd = true
                    } else {
                        fetchedCount += batch.messages.size
                    }
                }
                else -> {
                    errorResult = res
                    break
                }
            }
        }

        val grouped = TelegramMessageGrouper.groupMessages(rawMessagesById.values)
        _uiState.update { cur ->
            val errKind = when (errorResult) {
                TelegramGatewayResult.NoInternet -> TelegramErrorKind.NO_INTERNET
                is TelegramGatewayResult.Failure -> TelegramErrorKind.GENERIC
                else -> cur.errorKind
            }
            val errDetail = (errorResult as? TelegramGatewayResult.Failure)?.message?.takeIf { it.isNotBlank() }
            cur.copy(
                seriesGroups = grouped,
                isLoadingHistory = false,
                isRefreshingHistory = false,
                hasMoreHistory = !reachedEnd && errorResult == null,
                totalLoadedMessages = rawMessagesById.size,
                errorKind = if (errorResult != null) errKind else TelegramErrorKind.NONE,
                errorDetail = if (errorResult != null) errDetail else null
            )
        }
    }

    companion object {
        const val HISTORY_BATCH_SIZE = 50
        private const val GROUP_SEARCH_DEBOUNCE_MS = 200L
        private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

        internal fun normalizeGroupSearchKey(value: String): String {
            val decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
            return DIACRITICS_REGEX.replace(decomposed, "").lowercase(Locale.ROOT).trim()
        }
    }
}
