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

    @Volatile
    private var client: Client? = null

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

    @Volatile
    private var closeSignal: CompletableDeferred<Unit>? = null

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
        return mutex.withLock {
            _lastAuthError.value = null
            activeApiId = apiId
            activeApiHash = apiHash
            activePhoneNumber = phoneNumber
            activeDbKey = dbEncryptionKey.copyOf()
            shouldSendPhoneOnWait = true
            _authState.value = TelegramAuthState.Connecting

            val c = ensureClientLocked() ?: return@withLock TelegramGatewayResult.Failure(
                message = "Unable to initialize TDLib"
            )
            // Query current state in case the client was already alive in WaitPhoneNumber / Ready
            val stateObj = sendTdRequest(c, TdApi.GetAuthorizationState())
            if (stateObj is TdApi.AuthorizationState) {
                handleAuthorizationState(c, stateObj)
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
        return mutex.withLock {
            _lastAuthError.value = null
            activeApiId = apiId
            activeApiHash = apiHash
            activeDbKey = dbEncryptionKey.copyOf()
            shouldSendPhoneOnWait = false
            if (_authState.value !is TelegramAuthState.Connected) {
                _authState.value = TelegramAuthState.Connecting
            }
            val c = ensureClientLocked() ?: return@withLock TelegramGatewayResult.Failure(
                message = "Unable to initialize TDLib"
            )
            val stateObj = sendTdRequest(c, TdApi.GetAuthorizationState())
            if (stateObj is TdApi.AuthorizationState) {
                handleAuthorizationState(c, stateObj)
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
            val existing = client
            if (existing != null) {
                val closed = CompletableDeferred<Unit>()
                closeSignal = closed
                sendTdRequest(existing, TdApi.LogOut())
                withTimeoutOrNull(3_500L) { closed.await() }
                closeSignal = null
                client = null
            }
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

        // Ensure main chat list is populated from Telegram servers (404 means all chats loaded)
        sendTdRequest(c, TdApi.LoadChats(TdApi.ChatListMain(), 100))

        val chatsObj = sendTdRequest(c, TdApi.GetChats(TdApi.ChatListMain(), 100))
        if (chatsObj is TdApi.Error) {
            return TelegramGatewayResult.Failure(chatsObj.code, chatsObj.message.orEmpty())
        }
        val chatIds = (chatsObj as? TdApi.Chats)?.chatIds ?: return TelegramGatewayResult.Success(emptyList())

        val groups = ArrayList<TelegramGroupInfo>()
        val seenIds = HashSet<Long>()
        for (chatId in chatIds) {
            if (!seenIds.add(chatId)) continue
            val chat = sendTdRequest(c, TdApi.GetChat(chatId)) as? TdApi.Chat ?: continue
            val title = chat.title?.trim().orEmpty()
            if (title.isEmpty()) continue

            when (val chatType = chat.type) {
                is TdApi.ChatTypeBasicGroup -> {
                    val basic = sendTdRequest(c, TdApi.GetBasicGroup(chatType.basicGroupId)) as? TdApi.BasicGroup
                        ?: continue
                    if (!basic.isActive || basic.upgradedToSupergroupId != 0L) continue
                    groups.add(
                        TelegramGroupInfo(
                            chatId = chat.id,
                            title = title,
                            memberCount = basic.memberCount.coerceAtLeast(0),
                            isChannel = false
                        )
                    )
                }
                is TdApi.ChatTypeSupergroup -> {
                    val supergroup = sendTdRequest(c, TdApi.GetSupergroup(chatType.supergroupId)) as? TdApi.Supergroup
                        ?: continue
                    val activeUsernames = supergroup.usernames?.activeUsernames
                    val isPrivate = activeUsernames == null || activeUsernames.isEmpty()
                    if (!isPrivate) continue
                    groups.add(
                        TelegramGroupInfo(
                            chatId = chat.id,
                            title = title,
                            memberCount = supergroup.memberCount.coerceAtLeast(0),
                            isChannel = supergroup.isChannel
                        )
                    )
                }
                else -> Unit // Skip 1-on-1 private chats and secret chats
            }
        }

        val sorted = groups.sortedWith(
            compareByDescending<TelegramGroupInfo> { it.title.equals(DEFAULT_GROUP_NAME, ignoreCase = true) }
                .thenBy { it.title.lowercase(Locale.ROOT) }
        )
        return TelegramGatewayResult.Success(sorted)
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

    private fun ensureClientLocked(): Client? {
        client?.let { return it }
        return runCatching {
            // Silence TDLib native logs so credentials, phone numbers, and codes are never logged
            runCatching { Client.execute(TdApi.SetLogVerbosityLevel(0)) }
            val created = Client.create(
                { obj ->
                    if (obj is TdApi.UpdateAuthorizationState) {
                        val activeClient = client
                        if (activeClient != null) {
                            handleAuthorizationState(activeClient, obj.authorizationState)
                        }
                    }
                },
                { _ -> /* Ignore non-fatal update errors */ },
                { _ -> /* Ignore default exception handler */ }
            )
            client = created
            created
        }.getOrNull()
    }

    private fun handleAuthorizationState(activeClient: Client, state: TdApi.AuthorizationState) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                val baseDir = File(appContext.filesDir, TDLIB_DIR_NAME)
                val dbDir = File(baseDir, "db").apply { mkdirs() }
                val filesDir = File(baseDir, "files").apply { mkdirs() }
                val params = TdApi.SetTdlibParameters().apply {
                    useTestDc = false
                    databaseDirectory = dbDir.absolutePath
                    filesDirectory = filesDir.absolutePath
                    databaseEncryptionKey = activeDbKey.copyOf()
                    useFileDatabase = false
                    useChatInfoDatabase = true
                    useMessageDatabase = true
                    useSecretChats = false
                    apiId = activeApiId
                    apiHash = activeApiHash
                    systemLanguageCode = Locale.getDefault().language.ifBlank { "en" }
                    deviceModel = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
                    systemVersion = Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "11"
                    applicationVersion = BuildConfig.VERSION_NAME
                }
                activeClient.send(params) { resp ->
                    if (resp is TdApi.Error) {
                        _lastAuthError.value = TelegramGatewayResult.Failure(resp.code, resp.message.orEmpty())
                        _authState.value = TelegramAuthState.Disconnected
                    }
                }
            }

            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                if (shouldSendPhoneOnWait && activePhoneNumber.isNotBlank()) {
                    shouldSendPhoneOnWait = false
                    activeClient.send(TdApi.SetAuthenticationPhoneNumber(activePhoneNumber, null)) { resp ->
                        if (resp is TdApi.Error) {
                            _lastAuthError.value = TelegramGatewayResult.Failure(resp.code, resp.message.orEmpty())
                            _authState.value = TelegramAuthState.Disconnected
                        }
                    }
                } else {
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
                activeClient.send(TdApi.GetMe()) { meObj ->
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
                client = null
                _authState.value = TelegramAuthState.Disconnected
                closeSignal?.complete(Unit)
            }

            else -> Unit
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
    }
}
