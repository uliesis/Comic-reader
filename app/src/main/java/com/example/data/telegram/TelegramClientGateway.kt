package com.example.data.telegram

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.example.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

sealed interface TelegramGatewayResult<out T> {
    data class Success<T>(val data: T) : TelegramGatewayResult<T>
    data object NoInternet : TelegramGatewayResult<Nothing>
    data object InvalidCode : TelegramGatewayResult<Nothing>
    data object InvalidPassword : TelegramGatewayResult<Nothing>
    data class Failure(val code: Int = 0, val message: String) : TelegramGatewayResult<Nothing>
}

data class TelegramHistoryBatch(
    val messages: List<TelegramRawMessage>,
    val oldestMessageId: Long,
    val reachedEnd: Boolean
)

/**
 * Abstraction over TDLib so the native `libtdjni.so` library is loaded strictly on demand
 * and business logic / ViewModel remain 100% unit-testable on the JVM.
 */
interface TelegramClientGateway {
    val authState: StateFlow<TelegramAuthState>
    val lastAuthError: StateFlow<TelegramGatewayResult.Failure?>

    fun isNetworkAvailable(): Boolean

    suspend fun connect(
        apiId: Int,
        apiHash: String,
        phoneNumber: String,
        dbEncryptionKey: ByteArray
    ): TelegramGatewayResult<Unit>

    suspend fun resumeExistingSession(
        apiId: Int,
        apiHash: String,
        dbEncryptionKey: ByteArray
    ): TelegramGatewayResult<Unit>

    suspend fun submitAuthCode(code: String): TelegramGatewayResult<Unit>

    suspend fun submitPassword(password: String): TelegramGatewayResult<Unit>

    suspend fun disconnect(): TelegramGatewayResult<Unit>

    suspend fun loadPrivateGroups(): TelegramGatewayResult<List<TelegramGroupInfo>>

    suspend fun searchGroups(query: String): TelegramGatewayResult<List<TelegramGroupInfo>>

    suspend fun loadChatHistoryBatch(
        chatId: Long,
        fromMessageId: Long,
        limit: Int = 50
    ): TelegramGatewayResult<TelegramHistoryBatch>
}

/**
 * Real TDLib implementation backed by `org.drinkless.tdlib.Client` (`io.github.tdlib-android:core`).
 * Strictly lazy: `Client` (and therefore `libtdjni.so`) is NEVER loaded until the user enters
 * Telegram settings/screen and starts a Telegram operation.
 */
class TdLibClientGateway(
    context: Context
) : TelegramClientGateway {

    private val appContext = context.applicationContext
    private val mutex = Mutex()

    private val _authState = MutableStateFlow<TelegramAuthState>(TelegramAuthState.Disconnected)
    override val authState: StateFlow<TelegramAuthState> = _authState.asStateFlow()

    private val _lastAuthError = MutableStateFlow<TelegramGatewayResult.Failure?>(null)
    override val lastAuthError: StateFlow<TelegramGatewayResult.Failure?> = _lastAuthError.asStateFlow()

    private class ManagedClient(
        val client: Client
    ) {
        val tdlibParametersSent = AtomicBoolean(false)
        val phoneNumberSent = AtomicBoolean(false)
        val closedSignal = CompletableDeferred<Unit>()
    }

    @Volatile
    private var managedClient: ManagedClient? = null

    private val client: Client?
        get() = managedClient?.client

    @Volatile
    private var activeApiId: Int = 0

    @Volatile
    private var activeApiHash: String = ""

    @Volatile
    private var activePhoneNumber: String = ""

    @Volatile
    private var activeDbKey: ByteArray = ByteArray(0)

    @Volatile
    private var shouldSendPhoneOnWait: Boolean = false

    override fun isNetworkAvailable(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override suspend fun connect(
        apiId: Int,
        apiHash: String,
        phoneNumber: String,
        dbEncryptionKey: ByteArray
    ): TelegramGatewayResult<Unit> {
        if (!isNetworkAvailable()) {
            return TelegramGatewayResult.NoInternet
        }
        val cleanHash = apiHash.trim()
        val cleanPhone = phoneNumber.trim()
        if (apiId <= 0) {
            return TelegramGatewayResult.Failure(message = "api_id inválido")
        }
        if (cleanHash.length != 32 || cleanHash.any { it.isWhitespace() }) {
            return TelegramGatewayResult.Failure(message = "api_hash inválido")
        }
        return mutex.withLock {
            // Always close any previous/stale client before creating a brand-new TDLib client
            closeCurrentClientLocked(logOutFirst = false)

            _lastAuthError.value = null
            activeApiId = apiId
            activeApiHash = cleanHash
            activePhoneNumber = cleanPhone
            activeDbKey = dbEncryptionKey.copyOf()
            shouldSendPhoneOnWait = true
            _authState.value = TelegramAuthState.Connecting

            val fresh = createFreshClientLocked() ?: return@withLock TelegramGatewayResult.Failure(
                message = "Unable to initialize TDLib"
            )
            // Trigger initial state dispatch if TDLib hasn't pushed UpdateAuthorizationState yet;
            // per-client AtomicBoolean guards guarantee SetTdlibParameters is sent at most ONCE.
            val stateObj = sendTdRequest(fresh.client, TdApi.GetAuthorizationState())
            if (managedClient === fresh && stateObj is TdApi.AuthorizationState) {
                handleAuthorizationState(fresh, stateObj)
            }
            TelegramGatewayResult.Success(Unit)
        }
    }

    override suspend fun resumeExistingSession(
        apiId: Int,
        apiHash: String,
        dbEncryptionKey: ByteArray
    ): TelegramGatewayResult<Unit> {
        if (!isNetworkAvailable()) {
            return TelegramGatewayResult.NoInternet
        }
        val cleanHash = apiHash.trim()
        if (apiId <= 0 || cleanHash.length != 32) {
            return TelegramGatewayResult.Failure(message = "api_id o api_hash inválido")
        }
        return mutex.withLock {
            _lastAuthError.value = null
            activeApiId = apiId
            activeApiHash = cleanHash
            activeDbKey = dbEncryptionKey.copyOf()
            shouldSendPhoneOnWait = false
            if (_authState.value !is TelegramAuthState.Connected) {
                _authState.value = TelegramAuthState.Connecting
            }
            val active = managedClient ?: createFreshClientLocked()
                ?: return@withLock TelegramGatewayResult.Failure(message = "Unable to initialize TDLib")
            val stateObj = sendTdRequest(active.client, TdApi.GetAuthorizationState())
            if (managedClient === active && stateObj is TdApi.AuthorizationState) {
                handleAuthorizationState(active, stateObj)
            }
            TelegramGatewayResult.Success(Unit)
        }
    }

    override suspend fun submitAuthCode(code: String): TelegramGatewayResult<Unit> {
        if (!isNetworkAvailable()) {
            return TelegramGatewayResult.NoInternet
        }
        val c = client ?: return TelegramGatewayResult.Failure(message = "TDLib client is not active")
        val response = sendTdRequest(c, TdApi.CheckAuthenticationCode(code.trim()))
        return when (response) {
            is TdApi.Ok -> TelegramGatewayResult.Success(Unit)
            is TdApi.Error -> {
                val msg = response.message.orEmpty()
                if (msg.contains("PHONE_CODE_INVALID", ignoreCase = true) ||
                    msg.contains("PHONE_CODE_EXPIRED", ignoreCase = true) ||
                    msg.contains("PHONE_CODE_EMPTY", ignoreCase = true) ||
                    response.code == 400
                ) {
                    TelegramGatewayResult.InvalidCode
                } else {
                    TelegramGatewayResult.Failure(response.code, msg)
                }
            }
            else -> TelegramGatewayResult.Failure(message = "Unexpected response verifying code")
        }
    }

    override suspend fun submitPassword(password: String): TelegramGatewayResult<Unit> {
        if (!isNetworkAvailable()) {
            return TelegramGatewayResult.NoInternet
        }
        val c = client ?: return TelegramGatewayResult.Failure(message = "TDLib client is not active")
        val response = sendTdRequest(c, TdApi.CheckAuthenticationPassword(password))
        return when (response) {
            is TdApi.Ok -> TelegramGatewayResult.Success(Unit)
            is TdApi.Error -> {
                val msg = response.message.orEmpty()
                if (msg.contains("PASSWORD_HASH_INVALID", ignoreCase = true) || response.code == 400) {
                    TelegramGatewayResult.InvalidPassword
                } else {
                    TelegramGatewayResult.Failure(response.code, msg)
                }
            }
            else -> TelegramGatewayResult.Failure(message = "Unexpected response verifying password")
        }
    }

    override suspend fun disconnect(): TelegramGatewayResult<Unit> {
        return mutex.withLock {
            shouldSendPhoneOnWait = false
            _lastAuthError.value = null
            closeCurrentClientLocked(logOutFirst = true)
            withContext(Dispatchers.IO) {
                deleteTdlibDirectory()
            }
            _authState.value = TelegramAuthState.Disconnected
            TelegramGatewayResult.Success(Unit)
        }
    }

    override suspend fun loadPrivateGroups(): TelegramGatewayResult<List<TelegramGroupInfo>> {
        if (!isNetworkAvailable()) {
            return TelegramGatewayResult.NoInternet
        }
        val c = client ?: return TelegramGatewayResult.Failure(message = "Not connected to Telegram")

        val allChatIds = LinkedHashSet<Long>()
        val mainError = loadAllChatIdsForList(c, TdApi.ChatListMain(), allChatIds)
        loadAllChatIdsForList(c, TdApi.ChatListArchive(), allChatIds)

        if (allChatIds.isEmpty() && mainError != null) {
            return mainError
        }

        val groupsById = collectGroupsFromChatIds(c, allChatIds)

        // Fallback: if "Comics" was not returned by GetChats, also query SearchChats / SearchChatsOnServer
        val hasComics = groupsById.values.any {
            normalizeSearchKey(it.title) == normalizeSearchKey(DEFAULT_GROUP_NAME)
        }
        if (!hasComics) {
            val fallbackIds = LinkedHashSet<Long>()
            collectSearchChatIds(c, DEFAULT_GROUP_NAME, fallbackIds)
            if (fallbackIds.isNotEmpty()) {
                groupsById.putAll(collectGroupsFromChatIds(c, fallbackIds))
            }
        }

        val sorted = sortGroupsAlphabetically(groupsById.values)
        return TelegramGatewayResult.Success(sorted)
    }

    override suspend fun searchGroups(query: String): TelegramGatewayResult<List<TelegramGroupInfo>> {
        if (!isNetworkAvailable()) {
            return TelegramGatewayResult.NoInternet
        }
        val c = client ?: return TelegramGatewayResult.Failure(message = "Not connected to Telegram")
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return loadPrivateGroups()
        }

        val foundIds = LinkedHashSet<Long>()
        collectSearchChatIds(c, trimmed, foundIds)
        val asciiVariant = stripAccents(trimmed)
        if (!asciiVariant.equals(trimmed, ignoreCase = true) && asciiVariant.isNotBlank()) {
            collectSearchChatIds(c, asciiVariant, foundIds)
        }

        val groupsById = collectGroupsFromChatIds(c, foundIds)
        val sorted = sortGroupsAlphabetically(groupsById.values)
        return TelegramGatewayResult.Success(sorted)
    }

    private suspend fun loadAllChatIdsForList(
        c: Client,
        chatList: TdApi.ChatList,
        outChatIds: MutableSet<Long>
    ): TelegramGatewayResult.Failure? {
        // Repeatedly call LoadChats with limit = 100 until TDLib returns 404 (all chats loaded)
        var loadRounds = 0
        while (loadRounds < MAX_CHAT_LOAD_ROUNDS) {
            loadRounds++
            val loadResp = sendTdRequest(c, TdApi.LoadChats(chatList, CHAT_PAGE_LIMIT))
            if (loadResp !is TdApi.Ok) {
                break
            }
        }

        // Paginate GetChats starting at limit = 100 and expanding in steps of 100 until no more chats arrive
        var currentLimit = CHAT_PAGE_LIMIT
        var previousCount = -1
        while (currentLimit <= MAX_CHATS_TO_FETCH) {
            val chatsObj = sendTdRequest(c, TdApi.GetChats(chatList, currentLimit))
            if (chatsObj is TdApi.Error) {
                return TelegramGatewayResult.Failure(chatsObj.code, chatsObj.message.orEmpty())
            }
            val ids = (chatsObj as? TdApi.Chats)?.chatIds ?: break
            for (id in ids) {
                outChatIds.add(id)
            }
            if (ids.size < currentLimit || ids.size == previousCount) {
                break
            }
            previousCount = ids.size
            currentLimit += CHAT_PAGE_LIMIT
        }
        return null
    }

    private suspend fun collectSearchChatIds(
        c: Client,
        query: String,
        outChatIds: MutableSet<Long>
    ) {
        val localSearch = sendTdRequest(c, TdApi.SearchChats(query, null, CHAT_PAGE_LIMIT))
        (localSearch as? TdApi.Chats)?.chatIds?.forEach { outChatIds.add(it) }

        val serverSearch = sendTdRequest(c, TdApi.SearchChatsOnServer(query, null, CHAT_PAGE_LIMIT))
        (serverSearch as? TdApi.Chats)?.chatIds?.forEach { outChatIds.add(it) }
    }

    private suspend fun collectGroupsFromChatIds(
        c: Client,
        chatIds: Collection<Long>
    ): LinkedHashMap<Long, TelegramGroupInfo> {
        val result = LinkedHashMap<Long, TelegramGroupInfo>()
        val supergroupIdsPresent = HashSet<Long>()
        val pendingBasicGroups = ArrayList<Pair<TelegramGroupInfo, Long>>()

        for (chatId in chatIds) {
            if (result.containsKey(chatId)) continue
            val chat = sendTdRequest(c, TdApi.GetChat(chatId)) as? TdApi.Chat ?: continue
            val title = chat.title?.trim().orEmpty()
            if (title.isEmpty()) continue

            when (val chatType = chat.type) {
                is TdApi.ChatTypeBasicGroup -> {
                    val basic = sendTdRequest(c, TdApi.GetBasicGroup(chatType.basicGroupId)) as? TdApi.BasicGroup
                    val info = TelegramGroupInfo(
                        chatId = chat.id,
                        title = title,
                        memberCount = (basic?.memberCount ?: 0).coerceAtLeast(0),
                        isChannel = false
                    )
                    val upgradedId = basic?.upgradedToSupergroupId ?: 0L
                    if (upgradedId != 0L) {
                        pendingBasicGroups.add(info to upgradedId)
                    } else {
                        result[chat.id] = info
                    }
                }
                is TdApi.ChatTypeSupergroup -> {
                    val supergroup = sendTdRequest(c, TdApi.GetSupergroup(chatType.supergroupId)) as? TdApi.Supergroup
                    supergroupIdsPresent.add(chatType.supergroupId)
                    result[chat.id] = TelegramGroupInfo(
                        chatId = chat.id,
                        title = title,
                        memberCount = (supergroup?.memberCount ?: 0).coerceAtLeast(0),
                        isChannel = supergroup?.isChannel ?: chatType.isChannel
                    )
                }
                else -> Unit // Skip 1-on-1 private user chats and secret chats
            }
        }

        // Only include upgraded basic groups if their supergroup counterpart wasn't already added
        for ((basicInfo, upgradedSupergroupId) in pendingBasicGroups) {
            if (!supergroupIdsPresent.contains(upgradedSupergroupId)) {
                result[basicInfo.chatId] = basicInfo
            }
        }
        return result
    }

    private fun sortGroupsAlphabetically(groups: Collection<TelegramGroupInfo>): List<TelegramGroupInfo> {
        return groups.sortedWith(
            compareBy<TelegramGroupInfo> { normalizeSearchKey(it.title) }
                .thenBy { it.title.lowercase(Locale.ROOT) }
                .thenBy { it.chatId }
        )
    }

    private fun stripAccents(value: String): String {
        val normalized = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(normalized, "")
    }

    private fun normalizeSearchKey(value: String): String {
        return stripAccents(value).lowercase(Locale.ROOT).trim()
    }

    override suspend fun loadChatHistoryBatch(
        chatId: Long,
        fromMessageId: Long,
        limit: Int
    ): TelegramGatewayResult<TelegramHistoryBatch> {
        if (!isNetworkAvailable()) {
            return TelegramGatewayResult.NoInternet
        }
        val c = client ?: return TelegramGatewayResult.Failure(message = "Not connected to Telegram")

        val response = sendTdRequest(
            c,
            TdApi.GetChatHistory(
                chatId,
                fromMessageId,
                0,
                limit.coerceIn(1, 50),
                false
            )
        )
        if (response is TdApi.Error) {
            return TelegramGatewayResult.Failure(response.code, response.message.orEmpty())
        }
        val tdMessages = (response as? TdApi.Messages)?.messages ?: emptyArray()
        if (tdMessages.isEmpty()) {
            return TelegramGatewayResult.Success(
                TelegramHistoryBatch(
                    messages = emptyList(),
                    oldestMessageId = fromMessageId,
                    reachedEnd = true
                )
            )
        }

        var oldestId = fromMessageId
        val mapped = ArrayList<TelegramRawMessage>(tdMessages.size)
        for (tdMsg in tdMessages) {
            if (tdMsg == null) continue
            if (oldestId == 0L || tdMsg.id < oldestId) {
                oldestId = tdMsg.id
            }
            when (val content = tdMsg.content) {
                is TdApi.MessageText -> {
                    val txt = content.text?.text
                    if (!txt.isNullOrBlank()) {
                        mapped.add(
                            TelegramRawMessage(
                                messageId = tdMsg.id,
                                dateSec = tdMsg.date,
                                text = txt
                            )
                        )
                    }
                }
                is TdApi.MessageDocument -> {
                    val doc = content.document
                    val file = doc?.document
                    val size = when {
                        file == null -> 0L
                        file.size > 0L -> file.size
                        file.expectedSize > 0L -> file.expectedSize
                        else -> 0L
                    }
                    mapped.add(
                        TelegramRawMessage(
                            messageId = tdMsg.id,
                            dateSec = tdMsg.date,
                            text = content.caption?.text,
                            documentFileName = doc?.fileName,
                            documentMimeType = doc?.mimeType,
                            documentSizeBytes = size,
                            documentFileId = file?.id
                        )
                    )
                }
                else -> {
                    // Photos, stickers, audio, videos, service messages are ignored
                }
            }
        }

        return TelegramGatewayResult.Success(
            TelegramHistoryBatch(
                messages = mapped,
                oldestMessageId = oldestId,
                reachedEnd = false
            )
        )
    }

    private suspend fun closeCurrentClientLocked(logOutFirst: Boolean) {
        val existing = managedClient ?: return
        managedClient = null
        if (logOutFirst && _authState.value is TelegramAuthState.Connected) {
            withTimeoutOrNull(2_000L) {
                sendTdRequest(existing.client, TdApi.LogOut())
            }
        }
        if (!existing.closedSignal.isCompleted) {
            withTimeoutOrNull(2_000L) {
                sendTdRequest(existing.client, TdApi.Close())
            }
            withTimeoutOrNull(3_000L) {
                existing.closedSignal.await()
            }
        }
    }

    private fun createFreshClientLocked(): ManagedClient? {
        return runCatching {
            // Silence TDLib native logs so credentials, phone numbers, and codes are never logged
            runCatching { Client.execute(TdApi.SetLogVerbosityLevel(0)) }
            val holderRef = AtomicReference<ManagedClient?>(null)
            val created = Client.create(
                { obj ->
                    if (obj is TdApi.UpdateAuthorizationState) {
                        val holder = holderRef.get()
                        if (holder != null) {
                            if (obj.authorizationState is TdApi.AuthorizationStateClosed) {
                                holder.closedSignal.complete(Unit)
                                if (managedClient === holder) {
                                    managedClient = null
                                    _authState.value = TelegramAuthState.Disconnected
                                }
                            } else if (managedClient === holder) {
                                handleAuthorizationState(holder, obj.authorizationState)
                            }
                        }
                    }
                },
                { _ -> /* Ignore non-fatal update errors */ },
                { _ -> /* Ignore default exception handler */ }
            )
            val managed = ManagedClient(created)
            holderRef.set(managed)
            managedClient = managed
            managed
        }.getOrNull()
    }

    private fun handleAuthorizationState(managed: ManagedClient, state: TdApi.AuthorizationState) {
        if (managedClient !== managed) return
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                // Guarantee SetTdlibParameters is called AT MOST ONCE per TDLib client
                if (!managed.tdlibParametersSent.compareAndSet(false, true)) {
                    return
                }
                val baseDir = File(appContext.filesDir, TDLIB_DIR_NAME)
                val dbDir = File(baseDir, "db").apply { mkdirs() }
                val filesDir = File(baseDir, "files").apply { mkdirs() }
                val cleanHash = activeApiHash.trim()
                val params = TdApi.SetTdlibParameters().apply {
                    useTestDc = false
                    databaseDirectory = dbDir.absolutePath
                    filesDirectory = filesDir.absolutePath
                    databaseEncryptionKey = activeDbKey.copyOf()
                    useFileDatabase = true
                    useChatInfoDatabase = true
                    useMessageDatabase = true
                    useSecretChats = false
                    apiId = activeApiId
                    apiHash = cleanHash
                    systemLanguageCode = "es"
                    deviceModel = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
                    systemVersion = Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "11"
                    applicationVersion = BuildConfig.VERSION_NAME.takeIf { it.isNotBlank() } ?: "1.0"
                }
                managed.client.send(params) { resp ->
                    if (managedClient !== managed) return@send
                    when (resp) {
                        is TdApi.Ok -> {
                            managed.client.send(
                                TdApi.SetOption("use_storage_optimizer", TdApi.OptionValueBoolean(true))
                            ) { }
                            managed.client.send(
                                TdApi.SetOption("ignore_background_updates", TdApi.OptionValueBoolean(false))
                            ) { }
                        }
                        is TdApi.Error -> {
                            shouldSendPhoneOnWait = false
                            val exactMsg = formatTdlibErrorMessage(resp.code, resp.message.orEmpty())
                            _lastAuthError.value = TelegramGatewayResult.Failure(resp.code, exactMsg)
                            _authState.value = TelegramAuthState.Disconnected
                            // Close failed client so the next Connect creates a fresh client cleanly
                            managedClient = null
                            managed.client.send(TdApi.Close()) { }
                        }
                    }
                }
            }

            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                if (shouldSendPhoneOnWait && activePhoneNumber.isNotBlank()) {
                    if (!managed.phoneNumberSent.compareAndSet(false, true)) {
                        return
                    }
                    managed.client.send(TdApi.SetAuthenticationPhoneNumber(activePhoneNumber, null)) { resp ->
                        if (managedClient !== managed) return@send
                        if (resp is TdApi.Error) {
                            shouldSendPhoneOnWait = false
                            val exactMsg = formatTdlibErrorMessage(resp.code, resp.message.orEmpty())
                            _lastAuthError.value = TelegramGatewayResult.Failure(resp.code, exactMsg)
                            _authState.value = TelegramAuthState.Disconnected
                            managedClient = null
                            managed.client.send(TdApi.Close()) { }
                        }
                    }
                } else if (!managed.phoneNumberSent.get()) {
                    _authState.value = TelegramAuthState.Disconnected
                }
            }

            is TdApi.AuthorizationStateWaitCode -> {
                _authState.value = TelegramAuthState.WaitingCode(activePhoneNumber)
            }

            is TdApi.AuthorizationStateWaitPassword -> {
                _authState.value = TelegramAuthState.WaitingPassword(state.passwordHint.orEmpty())
            }

            is TdApi.AuthorizationStateReady -> {
                managed.client.send(TdApi.GetMe()) { meObj ->
                    if (managedClient !== managed) return@send
                    val user = meObj as? TdApi.User
                    val fullName = listOfNotNull(
                        user?.firstName?.trim()?.takeIf { it.isNotEmpty() },
                        user?.lastName?.trim()?.takeIf { it.isNotEmpty() }
                    ).joinToString(" ").ifBlank {
                        user?.usernames?.editableUsername?.takeIf { it.isNotBlank() }?.let { "@$it" }
                            ?: "Telegram"
                    }
                    _authState.value = TelegramAuthState.Connected(fullName)
                }
            }

            is TdApi.AuthorizationStateLoggingOut,
            is TdApi.AuthorizationStateClosing -> {
                _authState.value = TelegramAuthState.Disconnected
            }

            is TdApi.AuthorizationStateClosed -> {
                managed.closedSignal.complete(Unit)
                if (managedClient === managed) {
                    managedClient = null
                    _authState.value = TelegramAuthState.Disconnected
                }
            }

            else -> Unit
        }
    }

    private fun formatTdlibErrorMessage(code: Int, rawMessage: String): String {
        val msg = rawMessage.trim()
        return when {
            msg.contains("API_ID_INVALID", ignoreCase = true) ||
                msg.contains("API_ID_PUBLISHED_FLOOD", ignoreCase = true) ->
                "api_id inválido ($msg)"
            msg.contains("API_HASH", ignoreCase = true) ->
                "api_hash inválido ($msg)"
            msg.contains("PHONE_NUMBER_INVALID", ignoreCase = true) ->
                "Número de teléfono inválido ($msg)"
            msg.isNotEmpty() -> msg
            code != 0 -> "Error TDLib ($code)"
            else -> "Error al inicializar TDLib"
        }
    }

    private suspend fun <R : TdApi.Object> sendTdRequest(
        activeClient: Client,
        function: TdApi.Function<R>
    ): TdApi.Object? = suspendCancellableCoroutine { cont ->
        activeClient.send(function) { result ->
            if (cont.isActive) {
                cont.resume(result)
            }
        }
    }

    private fun deleteTdlibDirectory() {
        val dir = File(appContext.filesDir, TDLIB_DIR_NAME)
        if (dir.exists()) {
            runCatching { dir.deleteRecursively() }
        }
    }

    companion object {
        const val TDLIB_DIR_NAME = "tdlib"
        const val DEFAULT_GROUP_NAME = "Comics"
        private const val CHAT_PAGE_LIMIT = 100
        private const val MAX_CHAT_LOAD_ROUNDS = 50
        private const val MAX_CHATS_TO_FETCH = 5000
        private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    }
}
