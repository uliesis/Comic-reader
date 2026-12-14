package com.example.data.sync

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.annotation.StringRes
import com.example.R
import com.example.data.local.ComicBookEntity
import com.example.ui.i18n.AppLocaleManager
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

enum class NearbySyncRole {
    SEND_FULL_BACKUP,
    SEND_SINGLE_COMIC,
    RECEIVE
}

data class DiscoveredNearbyDevice(
    val endpointId: String,
    val displayName: String
)

sealed interface NearbySyncPhase {
    data object Idle : NearbySyncPhase
    data object RequestingPermissions : NearbySyncPhase
    data class PermissionDenied(val message: String) : NearbySyncPhase
    data class Advertising(
        val deviceName: String,
        val role: NearbySyncRole,
        val comicTitle: String? = null
    ) : NearbySyncPhase

    data class Discovering(
        val devices: List<DiscoveredNearbyDevice>
    ) : NearbySyncPhase

    data class Connecting(val targetDeviceName: String) : NearbySyncPhase

    data class ConfirmingCode(
        val endpointId: String,
        val remoteDeviceName: String,
        val authCode: String,
        val localConfirmed: Boolean = false
    ) : NearbySyncPhase

    data class PreparingTransfer(val statusText: String) : NearbySyncPhase

    data class ChoosingDestinationFolder(
        val comicTitle: String,
        val fileName: String,
        val fileSizeBytes: Long
    ) : NearbySyncPhase

    data class Transferring(
        val title: String,
        val subtitle: String,
        val bytesTransferred: Long,
        val totalBytes: Long,
        val canCancel: Boolean = true
    ) : NearbySyncPhase {
        val fraction: Float
            get() = if (totalBytes > 0L) (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }

    data class Importing(val statusText: String) : NearbySyncPhase

    data class Completed(
        val title: String,
        val summary: String,
        val relinkHint: String? = null,
        val receivedComicDocumentUri: String? = null
    ) : NearbySyncPhase

    data class Error(
        val message: String,
        val canRetry: Boolean = true
    ) : NearbySyncPhase
}

data class NearbySyncState(
    val isVisible: Boolean = false,
    val role: NearbySyncRole? = null,
    val targetBook: ComicBookEntity? = null,
    val phase: NearbySyncPhase = NearbySyncPhase.Idle,
    val bluetoothEnabled: Boolean = true,
    val wifiEnabled: Boolean = true
)

class NearbySyncManager(
    context: Context,
    private val backupRepo: BackupSyncRepository = BackupSyncRepository(context),
    private val connectionsClient: ConnectionsClient = Nearby.getConnectionsClient(context.applicationContext)
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun str(@StringRes resId: Int, vararg args: Any): String =
        AppLocaleManager.getString(appContext, resId, *args)

    private val _state = MutableStateFlow(NearbySyncState())
    val state: StateFlow<NearbySyncState> = _state.asStateFlow()

    private val discoveredMap = LinkedHashMap<String, DiscoveredNearbyDevice>()
    private val receivedPayloads = ConcurrentHashMap<Long, Payload>()
    private val payloadBytesProgress = ConcurrentHashMap<Long, Long>()
    private val activeOutboundPayloadIds = mutableListOf<Long>()
    private val tempFilesToDelete = mutableListOf<File>()
    private val openFdsToClose = mutableListOf<ParcelFileDescriptor>()

    private var activeEndpointId: String? = null
    private var activeRemoteName: String = ""
    private var transferFinishedSuccessfully = false
    private var userExplicitlyCanceled = false

    // Receiver incoming metadata state
    private var expectedBackupPayloadId: Long? = null
    private var expectedBackupSize: Long = 0L
    private var expectedBackupSha256: String? = null

    private var incomingComicOfferFileName: String? = null
    private var incomingComicOfferSize: Long = 0L
    private var incomingComicOfferTitle: String? = null
    private var pendingDestinationFolderUri: Uri? = null

    private var expectedComicJsonPayloadId: Long? = null
    private var expectedComicJsonSize: Long = 0L
    private var expectedComicJsonSha256: String? = null
    private var expectedComicFilePayloadId: Long? = null
    private var expectedComicFileSize: Long = 0L
    private var expectedComicFileSha256: String? = null
    private var expectComicBinaryFile: Boolean = false
    private var receivedComicJsonComplete = false
    private var receivedComicFileComplete = false
    private var totalExpectedTransferBytes: Long = 0L

    private val syncCacheDir: File
        get() = File(appContext.cacheDir, "nearby_sync").apply { mkdirs() }

    private fun refreshRadioFlags() {
        _state.update {
            it.copy(
                bluetoothEnabled = NearbyPermissionUtils.isBluetoothEnabled(appContext),
                wifiEnabled = NearbyPermissionUtils.isWifiEnabled(appContext)
            )
        }
    }

    fun startFlow(role: NearbySyncRole, book: ComicBookEntity? = null) {
        teardownConnectionAndTempFiles()
        resetProtocolTracking()
        refreshRadioFlags()
        _state.value = NearbySyncState(
            isVisible = true,
            role = role,
            targetBook = book,
            phase = if (NearbyPermissionUtils.hasAllPermissions(appContext)) {
                NearbySyncPhase.Idle
            } else {
                NearbySyncPhase.RequestingPermissions
            },
            bluetoothEnabled = NearbyPermissionUtils.isBluetoothEnabled(appContext),
            wifiEnabled = NearbyPermissionUtils.isWifiEnabled(appContext)
        )
        if (NearbyPermissionUtils.hasAllPermissions(appContext)) {
            beginDiscoveryOrAdvertising(role, book)
        }
    }

    fun onPermissionsResult(allGranted: Boolean) {
        refreshRadioFlags()
        if (!allGranted) {
            _state.update {
                it.copy(
                    phase = NearbySyncPhase.PermissionDenied(str(R.string.nearby_permissions_denied))
                )
            }
            return
        }
        val current = _state.value
        val role = current.role ?: return
        beginDiscoveryOrAdvertising(role, current.targetBook)
    }

    private fun beginDiscoveryOrAdvertising(role: NearbySyncRole, book: ComicBookEntity?) {
        refreshRadioFlags()
        when (role) {
            NearbySyncRole.SEND_FULL_BACKUP,
            NearbySyncRole.SEND_SINGLE_COMIC -> startAdvertising(role, book)
            NearbySyncRole.RECEIVE -> startDiscovery()
        }
    }

    private fun startAdvertising(role: NearbySyncRole, book: ComicBookEntity?) {
        val advertisingName = NearbyPermissionUtils.buildAdvertisingDeviceName()
        val options = AdvertisingOptions.Builder()
            .setStrategy(STRATEGY)
            .build()

        _state.update {
            it.copy(
                phase = NearbySyncPhase.Advertising(
                    deviceName = advertisingName,
                    role = role,
                    comicTitle = book?.title
                )
            )
        }

        connectionsClient.startAdvertising(
            advertisingName,
            SERVICE_ID,
            connectionLifecycleCallback,
            options
        ).addOnFailureListener { err ->
            val msg = if (!NearbyPermissionUtils.isBluetoothEnabled(appContext) || !NearbyPermissionUtils.isWifiEnabled(appContext)) {
                str(R.string.nearby_permissions_denied)
            } else {
                str(
                    R.string.nearby_msg_advertise_error,
                    err.localizedMessage ?: str(R.string.nearby_msg_connection_error_generic)
                )
            }
            _state.update { it.copy(phase = NearbySyncPhase.Error(msg, canRetry = true)) }
        }
    }

    private fun startDiscovery() {
        discoveredMap.clear()
        val options = DiscoveryOptions.Builder()
            .setStrategy(STRATEGY)
            .build()

        _state.update {
            it.copy(phase = NearbySyncPhase.Discovering(emptyList()))
        }

        connectionsClient.startDiscovery(
            SERVICE_ID,
            endpointDiscoveryCallback,
            options
        ).addOnFailureListener { err ->
            val msg = if (!NearbyPermissionUtils.isBluetoothEnabled(appContext) || !NearbyPermissionUtils.isWifiEnabled(appContext)) {
                str(R.string.nearby_permissions_denied)
            } else {
                str(
                    R.string.nearby_msg_discover_error,
                    err.localizedMessage ?: str(R.string.nearby_msg_connection_error_generic)
                )
            }
            _state.update { it.copy(phase = NearbySyncPhase.Error(msg, canRetry = true)) }
        }
    }

    fun selectDiscoveredDevice(endpointId: String) {
        val device = discoveredMap[endpointId] ?: return
        connectionsClient.stopDiscovery()
        activeRemoteName = device.displayName
        _state.update {
            it.copy(phase = NearbySyncPhase.Connecting(device.displayName))
        }
        val localName = NearbyPermissionUtils.buildAdvertisingDeviceName()
        connectionsClient.requestConnection(
            localName,
            endpointId,
            connectionLifecycleCallback
        ).addOnFailureListener { err ->
            _state.update {
                it.copy(
                    phase = NearbySyncPhase.Error(
                        str(
                            R.string.nearby_msg_request_conn_error,
                            device.displayName,
                            err.localizedMessage ?: str(R.string.nearby_msg_retry_short)
                        ),
                        canRetry = true
                    )
                )
            }
        }
    }

    fun confirmAuthenticationCode() {
        val currentPhase = _state.value.phase as? NearbySyncPhase.ConfirmingCode ?: return
        if (currentPhase.localConfirmed) return
        _state.update {
            it.copy(phase = currentPhase.copy(localConfirmed = true))
        }
        connectionsClient.acceptConnection(currentPhase.endpointId, payloadCallback)
            .addOnFailureListener { err ->
                _state.update {
                    it.copy(
                        phase = NearbySyncPhase.Error(
                            str(
                                R.string.nearby_msg_confirm_conn_error,
                                err.localizedMessage ?: str(R.string.nearby_msg_connection_error_generic)
                            ),
                            canRetry = true
                        )
                    )
                }
            }
    }

    fun rejectAuthenticationCode() {
        val currentPhase = _state.value.phase as? NearbySyncPhase.ConfirmingCode
        userExplicitlyCanceled = true
        if (currentPhase != null) {
            runCatching { connectionsClient.rejectConnection(currentPhase.endpointId) }
        }
        dismiss()
    }

    fun onDestinationFolderSelected(folderTreeUri: Uri) {
        val ep = activeEndpointId ?: return
        pendingDestinationFolderUri = folderTreeUri
        _state.update {
            it.copy(phase = NearbySyncPhase.PreparingTransfer(str(R.string.nearby_msg_preparing_receive_comic)))
        }
        val reply = JSONObject().apply {
            put("type", MSG_COMIC_OFFER_REPLY)
            put("accepted", true)
            put("alreadyHasFile", false)
            put("alreadyHasMetadata", false)
        }
        sendControlJson(ep, reply)
    }

    fun cancelDestinationFolderSelection() {
        val ep = activeEndpointId
        userExplicitlyCanceled = true
        if (ep != null) {
            val reply = JSONObject().apply {
                put("type", MSG_COMIC_OFFER_REPLY)
                put("accepted", false)
                put("reason", "CANCELED")
            }
            sendControlJson(ep, reply)
        }
        dismiss()
    }

    fun cancelActiveTransfer() {
        userExplicitlyCanceled = true
        val ep = activeEndpointId
        for (payloadId in activeOutboundPayloadIds.toList()) {
            runCatching { connectionsClient.cancelPayload(payloadId) }
        }
        if (ep != null) {
            val msg = JSONObject().apply { put("type", MSG_TRANSFER_CANCELED) }
            sendControlJson(ep, msg)
        }
        teardownConnectionAndTempFiles()
        _state.update {
            it.copy(
                phase = NearbySyncPhase.Error(
                    message = str(R.string.nearby_msg_transfer_canceled),
                    canRetry = true
                )
            )
        }
    }

    fun retry() {
        val current = _state.value
        val role = current.role ?: return
        startFlow(role, current.targetBook)
    }

    fun dismiss() {
        teardownConnectionAndTempFiles()
        resetProtocolTracking()
        _state.value = NearbySyncState(isVisible = false)
    }

    fun release() {
        teardownConnectionAndTempFiles()
        scope.cancel()
    }

    // -------------------------------------------------------------------------
    // Nearby Connections Callbacks
    // -------------------------------------------------------------------------

    private val endpointDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (!info.endpointName.contains("PanelFlow", ignoreCase = true)) return
            discoveredMap[endpointId] = DiscoveredNearbyDevice(
                endpointId = endpointId,
                displayName = info.endpointName
            )
            if (_state.value.phase is NearbySyncPhase.Discovering) {
                _state.update {
                    it.copy(phase = NearbySyncPhase.Discovering(discoveredMap.values.toList()))
                }
            }
        }

        override fun onEndpointLost(endpointId: String) {
            discoveredMap.remove(endpointId)
            if (_state.value.phase is NearbySyncPhase.Discovering) {
                _state.update {
                    it.copy(phase = NearbySyncPhase.Discovering(discoveredMap.values.toList()))
                }
            }
        }
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            connectionsClient.stopAdvertising()
            connectionsClient.stopDiscovery()
            activeEndpointId = endpointId
            activeRemoteName = info.endpointName
            val digits = info.authenticationDigits.takeIf { it.isNotBlank() } ?: "0000"
            _state.update {
                it.copy(
                    phase = NearbySyncPhase.ConfirmingCode(
                        endpointId = endpointId,
                        remoteDeviceName = info.endpointName,
                        authCode = digits,
                        localConfirmed = false
                    )
                )
            }
        }

        override fun onConnectionResult(endpointId: String, resolution: ConnectionResolution) {
            when (resolution.status.statusCode) {
                ConnectionsStatusCodes.STATUS_OK -> {
                    activeEndpointId = endpointId
                    onEndpointConnected(endpointId)
                }
                ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED -> {
                    teardownConnectionAndTempFiles()
                    if (!userExplicitlyCanceled) {
                        _state.update {
                            it.copy(
                                phase = NearbySyncPhase.Error(
                                    str(R.string.nearby_msg_conn_rejected),
                                    canRetry = true
                                )
                            )
                        }
                    }
                }
                else -> {
                    teardownConnectionAndTempFiles()
                    _state.update {
                        it.copy(
                            phase = NearbySyncPhase.Error(
                                str(R.string.nearby_msg_conn_failed),
                                canRetry = true
                            )
                        )
                    }
                }
            }
        }

        override fun onDisconnected(endpointId: String) {
            if (transferFinishedSuccessfully || userExplicitlyCanceled) {
                cleanupTempFilesAndFds()
                return
            }
            cleanupTempFilesAndFds()
            activeEndpointId = null
            _state.update {
                it.copy(
                    phase = NearbySyncPhase.Error(
                        str(R.string.nearby_msg_conn_lost),
                        canRetry = true
                    )
                )
            }
        }
    }

    private fun onEndpointConnected(endpointId: String) {
        val current = _state.value
        when (current.role) {
            NearbySyncRole.SEND_FULL_BACKUP -> {
                scope.launch { startSendingFullBackup(endpointId) }
            }
            NearbySyncRole.SEND_SINGLE_COMIC -> {
                val book = current.targetBook
                if (book == null) {
                    _state.update {
                        it.copy(phase = NearbySyncPhase.Error(str(R.string.nearby_msg_comic_not_found), canRetry = false))
                    }
                    teardownConnectionAndTempFiles()
                } else {
                    sendSingleComicOffer(endpointId, book)
                }
            }
            NearbySyncRole.RECEIVE -> {
                _state.update {
                    it.copy(phase = NearbySyncPhase.PreparingTransfer(str(R.string.nearby_msg_connected_waiting, activeRemoteName)))
                }
            }
            null -> Unit
        }
    }

    // -------------------------------------------------------------------------
    // SENDER LOGIC
    // -------------------------------------------------------------------------

    private suspend fun startSendingFullBackup(endpointId: String) {
        _state.update {
            it.copy(phase = NearbySyncPhase.PreparingTransfer(str(R.string.nearby_msg_preparing_full_backup)))
        }
        try {
            val exported = backupRepo.exportFullBackupToTempFile()
            tempFilesToDelete.add(exported.file)

            val filePayload = Payload.fromFile(exported.file)
            activeOutboundPayloadIds.add(filePayload.id)
            totalExpectedTransferBytes = exported.sizeBytes
            payloadBytesProgress[filePayload.id] = 0L

            val offer = JSONObject().apply {
                put("type", MSG_BACKUP_OFFER)
                put("payloadId", filePayload.id)
                put("sizeBytes", exported.sizeBytes)
                put("sha256", exported.sha256)
                put("timestampMs", exported.timestampMs)
            }
            sendControlJson(endpointId, offer)

            _state.update {
                it.copy(
                    phase = NearbySyncPhase.Transferring(
                        title = str(R.string.nearby_msg_sending_backup),
                        subtitle = str(R.string.nearby_msg_to_device, activeRemoteName),
                        bytesTransferred = 0L,
                        totalBytes = exported.sizeBytes
                    )
                )
            }
            connectionsClient.sendPayload(endpointId, filePayload)
        } catch (t: Throwable) {
            cleanupTempFilesAndFds()
            _state.update {
                it.copy(
                    phase = NearbySyncPhase.Error(
                        str(
                            R.string.nearby_msg_backup_prep_error,
                            t.localizedMessage ?: str(R.string.nearby_msg_connection_error_generic)
                        ),
                        canRetry = true
                    )
                )
            }
        }
    }

    private fun sendSingleComicOffer(endpointId: String, book: ComicBookEntity) {
        _state.update {
            it.copy(phase = NearbySyncPhase.PreparingTransfer(str(R.string.nearby_msg_checking_comic, activeRemoteName)))
        }
        val offer = JSONObject().apply {
            put("type", MSG_COMIC_OFFER)
            put("fileName", book.fileName)
            put("fileSizeBytes", book.fileSizeBytes)
            put("title", book.title)
            put("format", book.format)
        }
        sendControlJson(endpointId, offer)
    }

    private suspend fun handleComicOfferReplyOnSender(endpointId: String, msg: JSONObject) {
        val book = _state.value.targetBook ?: return
        val accepted = msg.optBoolean("accepted", false)
        if (!accepted) {
            val reason = msg.optString("reason", "")
            val text = when (reason) {
                "NO_SPACE" -> str(R.string.nearby_msg_remote_no_space)
                "CANCELED" -> str(R.string.nearby_msg_remote_canceled)
                else -> str(R.string.nearby_msg_remote_rejected)
            }
            teardownConnectionAndTempFiles()
            _state.update { it.copy(phase = NearbySyncPhase.Error(text, canRetry = reason != "NO_SPACE")) }
            return
        }

        val alreadyHasFile = msg.optBoolean("alreadyHasFile", false)
        val alreadyHasMetadata = msg.optBoolean("alreadyHasMetadata", false)

        _state.update {
            it.copy(
                phase = NearbySyncPhase.PreparingTransfer(
                    when {
                        alreadyHasFile && alreadyHasMetadata -> str(R.string.nearby_msg_remote_has_comic_and_meta)
                        alreadyHasFile -> str(R.string.nearby_msg_remote_has_file)
                        else -> str(R.string.nearby_msg_preparing_comic_send)
                    }
                )
            )
        }

        try {
            val jsonExport = backupRepo.exportSingleComicJsonToTempFile(
                book = book,
                deltaOnly = alreadyHasFile && alreadyHasMetadata
            )
            tempFilesToDelete.add(jsonExport.file)
            val jsonPayload = Payload.fromFile(jsonExport.file)
            activeOutboundPayloadIds.add(jsonPayload.id)
            payloadBytesProgress[jsonPayload.id] = 0L

            if (alreadyHasFile) {
                totalExpectedTransferBytes = jsonExport.sizeBytes
                val manifest = JSONObject().apply {
                    put("type", MSG_COMIC_MANIFEST)
                    put("expectComicFile", false)
                    put("isDeltaOnly", alreadyHasMetadata)
                    put("jsonPayloadId", jsonPayload.id)
                    put("jsonSize", jsonExport.sizeBytes)
                    put("jsonSha256", jsonExport.sha256)
                }
                sendControlJson(endpointId, manifest)
                _state.update {
                    it.copy(
                        phase = NearbySyncPhase.Transferring(
                            title = if (alreadyHasMetadata) {
                                str(R.string.nearby_msg_sending_changes)
                            } else {
                                str(R.string.nearby_msg_sending_comic_info)
                            },
                            subtitle = str(R.string.nearby_msg_already_on_dest, book.title),
                            bytesTransferred = 0L,
                            totalBytes = jsonExport.sizeBytes
                        )
                    )
                }
                connectionsClient.sendPayload(endpointId, jsonPayload)
            } else {
                val (comicSha256, actualComicSize) = computeComicUriSha256AndSize(Uri.parse(book.documentUri))
                val comicPayload = buildComicFilePayload(Uri.parse(book.documentUri), book.fileName)
                activeOutboundPayloadIds.add(comicPayload.id)
                payloadBytesProgress[comicPayload.id] = 0L

                totalExpectedTransferBytes = jsonExport.sizeBytes + actualComicSize
                val manifest = JSONObject().apply {
                    put("type", MSG_COMIC_MANIFEST)
                    put("expectComicFile", true)
                    put("isDeltaOnly", false)
                    put("jsonPayloadId", jsonPayload.id)
                    put("jsonSize", jsonExport.sizeBytes)
                    put("jsonSha256", jsonExport.sha256)
                    put("comicPayloadId", comicPayload.id)
                    put("comicSize", actualComicSize)
                    put("comicSha256", comicSha256)
                    put("fileName", book.fileName)
                }
                sendControlJson(endpointId, manifest)

                _state.update {
                    it.copy(
                        phase = NearbySyncPhase.Transferring(
                            title = str(R.string.nearby_msg_sending_comic_title, book.title),
                            subtitle = str(R.string.nearby_msg_file_and_info_to, activeRemoteName),
                            bytesTransferred = 0L,
                            totalBytes = totalExpectedTransferBytes
                        )
                    )
                }
                connectionsClient.sendPayload(endpointId, jsonPayload)
                connectionsClient.sendPayload(endpointId, comicPayload)
            }
        } catch (t: Throwable) {
            cleanupTempFilesAndFds()
            _state.update {
                it.copy(
                    phase = NearbySyncPhase.Error(
                        str(
                            R.string.nearby_msg_send_comic_error,
                            t.localizedMessage ?: str(R.string.nearby_msg_connection_error_generic)
                        ),
                        canRetry = true
                    )
                )
            }
        }
    }

    private suspend fun computeComicUriSha256AndSize(uri: Uri): Pair<String, Long> = withContext(Dispatchers.IO) {
        val input = appContext.contentResolver.openInputStream(uri)
            ?: throw IOException(str(R.string.nearby_msg_cannot_read_comic))
        input.use { NearbyPermissionUtils.sha256OfStream(it) }
    }

    private suspend fun buildComicFilePayload(uri: Uri, fileName: String): Payload = withContext(Dispatchers.IO) {
        // Prefer streaming directly via ParcelFileDescriptor so we don't duplicate a large archive on disk
        val pfd = runCatching { appContext.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd != null) {
            openFdsToClose.add(pfd)
            return@withContext Payload.fromFile(pfd)
        }
        // Fallback: copy to cache temp file
        val tmp = File(syncCacheDir, "send_comic_${System.currentTimeMillis()}_${fileName.hashCode()}.bin")
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(tmp).use { output ->
                input.copyTo(output, bufferSize = 65_536)
            }
        } ?: throw IOException(str(R.string.nearby_msg_cannot_open_comic))
        tempFilesToDelete.add(tmp)
        Payload.fromFile(tmp)
    }

    // -------------------------------------------------------------------------
    // PAYLOAD CALLBACK (Both Sender Progress & Receiver Ingestion)
    // -------------------------------------------------------------------------

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> {
                    val raw = payload.asBytes()?.toString(Charsets.UTF_8) ?: return
                    handleControlMessage(endpointId, raw)
                }
                Payload.Type.FILE -> {
                    receivedPayloads[payload.id] = payload
                    payloadBytesProgress[payload.id] = 0L
                }
                else -> Unit
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            val pid = update.payloadId
            if (payloadBytesProgress.containsKey(pid)) {
                payloadBytesProgress[pid] = update.bytesTransferred
                val totalSentOrRecv = payloadBytesProgress.values.sum()
                val currentPhase = _state.value.phase
                if (currentPhase is NearbySyncPhase.Transferring) {
                    val total = maxOf(currentPhase.totalBytes, totalExpectedTransferBytes, update.totalBytes)
                    _state.update {
                        it.copy(
                            phase = currentPhase.copy(
                                bytesTransferred = totalSentOrRecv.coerceAtMost(total),
                                totalBytes = total
                            )
                        )
                    }
                }
            }

            when (update.status) {
                PayloadTransferUpdate.Status.SUCCESS -> {
                    onPayloadTransferSuccess(endpointId, pid)
                }
                PayloadTransferUpdate.Status.FAILURE,
                PayloadTransferUpdate.Status.CANCELED -> {
                    if (!transferFinishedSuccessfully && !userExplicitlyCanceled &&
                        (payloadBytesProgress.containsKey(pid) || receivedPayloads.containsKey(pid))
                    ) {
                        teardownConnectionAndTempFiles()
                        _state.update {
                            it.copy(
                                phase = NearbySyncPhase.Error(
                                    str(R.string.nearby_msg_transfer_interrupted),
                                    canRetry = true
                                )
                            )
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    private fun handleControlMessage(endpointId: String, rawJson: String) {
        val msg = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        when (msg.optString("type")) {
            MSG_BACKUP_OFFER -> {
                val payloadId = msg.optLong("payloadId", -1L)
                val size = msg.optLong("sizeBytes", 0L)
                val sha = msg.optString("sha256", "").takeIf { it.isNotBlank() }
                expectedBackupPayloadId = payloadId
                expectedBackupSize = size
                expectedBackupSha256 = sha
                totalExpectedTransferBytes = size
                payloadBytesProgress[payloadId] = 0L
                _state.update {
                    it.copy(
                        phase = NearbySyncPhase.Transferring(
                            title = str(R.string.nearby_msg_receiving_backup),
                            subtitle = str(R.string.nearby_msg_from_device, activeRemoteName),
                            bytesTransferred = 0L,
                            totalBytes = size
                        )
                    )
                }
            }

            MSG_COMIC_OFFER -> {
                val fileName = msg.optString("fileName", "")
                val fileSize = msg.optLong("fileSizeBytes", 0L)
                val title = msg.optString("title", fileName)
                incomingComicOfferFileName = fileName
                incomingComicOfferSize = fileSize
                incomingComicOfferTitle = title
                scope.launch { handleIncomingComicOfferOnReceiver(endpointId, fileName, fileSize, title) }
            }

            MSG_COMIC_OFFER_REPLY -> {
                scope.launch { handleComicOfferReplyOnSender(endpointId, msg) }
            }

            MSG_COMIC_MANIFEST -> {
                val expectFile = msg.optBoolean("expectComicFile", false)
                val isDelta = msg.optBoolean("isDeltaOnly", false)
                val jsonPid = msg.optLong("jsonPayloadId", -1L)
                val jsonSize = msg.optLong("jsonSize", 0L)
                val jsonSha = msg.optString("jsonSha256", "").takeIf { it.isNotBlank() }
                val comicPid = if (expectFile) msg.optLong("comicPayloadId", -1L) else null
                val comicSize = if (expectFile) msg.optLong("comicSize", 0L) else 0L
                val comicSha = if (expectFile) msg.optString("comicSha256", "").takeIf { it.isNotBlank() } else null

                expectComicBinaryFile = expectFile
                expectedComicJsonPayloadId = jsonPid
                expectedComicJsonSize = jsonSize
                expectedComicJsonSha256 = jsonSha
                expectedComicFilePayloadId = comicPid
                expectedComicFileSize = comicSize
                expectedComicFileSha256 = comicSha
                receivedComicJsonComplete = false
                receivedComicFileComplete = !expectFile

                payloadBytesProgress[jsonPid] = 0L
                if (comicPid != null) payloadBytesProgress[comicPid] = 0L
                totalExpectedTransferBytes = jsonSize + comicSize

                _state.update {
                    it.copy(
                        phase = NearbySyncPhase.Transferring(
                            title = when {
                                !expectFile && isDelta -> str(R.string.nearby_msg_receiving_changes)
                                !expectFile -> str(R.string.nearby_msg_receiving_comic_info)
                                else -> str(
                                    R.string.nearby_msg_receiving_comic_title,
                                    incomingComicOfferTitle ?: str(R.string.nearby_msg_comic_fallback)
                                )
                            },
                            subtitle = str(R.string.nearby_msg_from_device, activeRemoteName),
                            bytesTransferred = 0L,
                            totalBytes = totalExpectedTransferBytes
                        )
                    )
                }
            }

            MSG_TRANSFER_ACK -> {
                val ok = msg.optBoolean("ok", false)
                val summary = msg.optString("summary", "")
                transferFinishedSuccessfully = true
                teardownConnectionAndTempFiles()
                if (ok) {
                    val role = _state.value.role
                    val title = if (role == NearbySyncRole.SEND_SINGLE_COMIC) {
                        str(R.string.nearby_msg_comic_sent_title)
                    } else {
                        str(R.string.nearby_msg_backup_sent_title)
                    }
                    _state.update {
                        it.copy(
                            phase = NearbySyncPhase.Completed(
                                title = title,
                                summary = summary.ifBlank { str(R.string.nearby_msg_transfer_verified, activeRemoteName) }
                            )
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            phase = NearbySyncPhase.Error(
                                summary.ifBlank { str(R.string.nearby_msg_receiver_verify_error) },
                                canRetry = true
                            )
                        )
                    }
                }
            }

            MSG_TRANSFER_CANCELED -> {
                teardownConnectionAndTempFiles()
                _state.update {
                    it.copy(
                        phase = NearbySyncPhase.Error(
                            str(R.string.nearby_msg_other_canceled),
                            canRetry = true
                        )
                    )
                }
            }
        }
    }

    private suspend fun handleIncomingComicOfferOnReceiver(
        endpointId: String,
        fileName: String,
        fileSizeBytes: Long,
        title: String
    ) {
        val check = backupRepo.checkLocalComicForIncomingOffer(fileName, fileSizeBytes)
        if (check.alreadyHasFile) {
            _state.update {
                it.copy(
                    phase = NearbySyncPhase.PreparingTransfer(
                        if (check.alreadyHasMetadata) {
                            str(R.string.nearby_msg_local_has_comic_and_meta)
                        } else {
                            str(R.string.nearby_msg_local_has_file)
                        }
                    )
                )
            }
            val reply = JSONObject().apply {
                put("type", MSG_COMIC_OFFER_REPLY)
                put("accepted", true)
                put("alreadyHasFile", true)
                put("alreadyHasMetadata", check.alreadyHasMetadata)
            }
            sendControlJson(endpointId, reply)
            return
        }

        // Check available space BEFORE starting binary transfer
        if (!NearbyPermissionUtils.hasEnoughStorageSpace(appContext, fileSizeBytes)) {
            val reply = JSONObject().apply {
                put("type", MSG_COMIC_OFFER_REPLY)
                put("accepted", false)
                put("reason", "NO_SPACE")
            }
            sendControlJson(endpointId, reply)
            teardownConnectionAndTempFiles()
            _state.update {
                it.copy(
                    phase = NearbySyncPhase.Error(
                        str(
                            R.string.nearby_msg_local_no_space,
                            title,
                            NearbyPermissionUtils.formatBytes(fileSizeBytes)
                        ),
                        canRetry = false
                    )
                )
            }
            return
        }

        // Ask receiver user which folder to save the comic into
        _state.update {
            it.copy(
                phase = NearbySyncPhase.ChoosingDestinationFolder(
                    comicTitle = title,
                    fileName = fileName,
                    fileSizeBytes = fileSizeBytes
                )
            )
        }
    }

    private fun onPayloadTransferSuccess(endpointId: String, payloadId: Long) {
        // Receiver: Full backup finished
        if (expectedBackupPayloadId != null && payloadId == expectedBackupPayloadId) {
            val payload = receivedPayloads[payloadId] ?: return
            scope.launch { finalizeReceivedFullBackup(endpointId, payload) }
            return
        }

        // Receiver: Single comic JSON or file finished
        if (expectedComicJsonPayloadId != null && payloadId == expectedComicJsonPayloadId) {
            receivedComicJsonComplete = true
            maybeFinalizeReceivedSingleComic(endpointId)
            return
        }
        if (expectedComicFilePayloadId != null && payloadId == expectedComicFilePayloadId) {
            receivedComicFileComplete = true
            maybeFinalizeReceivedSingleComic(endpointId)
        }
    }

    private suspend fun finalizeReceivedFullBackup(endpointId: String, payload: Payload) {
        _state.update {
            it.copy(phase = NearbySyncPhase.Importing(str(R.string.nearby_msg_importing_backup)))
        }
        try {
            val tempFile = materializeReceivedPayloadToTempFile(payload, "recv_backup_${System.currentTimeMillis()}.json")
            tempFilesToDelete.add(tempFile)

            val summary = backupRepo.importFullBackupFromFile(
                file = tempFile,
                expectedSha256 = expectedBackupSha256,
                expectedSizeBytes = expectedBackupSize
            )

            val relinkHint = if (summary.pendingBooksForRelinkCount > 0) {
                str(R.string.nearby_msg_pending_relink_hint, summary.pendingBooksForRelinkCount)
            } else null

            val summaryText = buildString {
                append(str(R.string.nearby_msg_backup_imported_base))
                if (summary.mergedLocalBooksCount > 0) append(str(R.string.nearby_msg_backup_merged_books, summary.mergedLocalBooksCount))
                if (summary.importedGuidesCount > 0) append(str(R.string.nearby_msg_backup_imported_guides, summary.importedGuidesCount))
                if (summary.importedStatsDaysCount > 0) append(str(R.string.nearby_msg_backup_imported_stats))
            }

            transferFinishedSuccessfully = true
            sendControlJson(
                endpointId,
                JSONObject().apply {
                    put("type", MSG_TRANSFER_ACK)
                    put("ok", true)
                    put("summary", summaryText)
                }
            )
            teardownConnectionAndTempFiles()
            _state.update {
                it.copy(
                    phase = NearbySyncPhase.Completed(
                        title = str(R.string.nearby_msg_backup_received_title),
                        summary = summaryText,
                        relinkHint = relinkHint
                    )
                )
            }
        } catch (t: Throwable) {
            sendControlJson(
                endpointId,
                JSONObject().apply {
                    put("type", MSG_TRANSFER_ACK)
                    put("ok", false)
                    put("summary", t.localizedMessage ?: str(R.string.nearby_msg_backup_verify_error))
                }
            )
            teardownConnectionAndTempFiles()
            _state.update {
                it.copy(
                    phase = NearbySyncPhase.Error(
                        t.localizedMessage ?: str(R.string.nearby_msg_backup_import_failed),
                        canRetry = true
                    )
                )
            }
        }
    }

    private fun maybeFinalizeReceivedSingleComic(endpointId: String) {
        if (!receivedComicJsonComplete || !receivedComicFileComplete) return
        val jsonPayload = expectedComicJsonPayloadId?.let { receivedPayloads[it] } ?: return
        val comicPayload = if (expectComicBinaryFile) {
            expectedComicFilePayloadId?.let { receivedPayloads[it] } ?: return
        } else null

        scope.launch {
            _state.update {
                it.copy(phase = NearbySyncPhase.Importing(str(R.string.nearby_msg_importing_comic)))
            }
            try {
                val jsonTemp = materializeReceivedPayloadToTempFile(
                    jsonPayload,
                    "recv_comic_meta_${System.currentTimeMillis()}.json"
                )
                tempFilesToDelete.add(jsonTemp)

                val comicTemp = comicPayload?.let {
                    materializeReceivedPayloadToTempFile(
                        it,
                        "recv_comic_bin_${System.currentTimeMillis()}.tmp"
                    ).also { f -> tempFilesToDelete.add(f) }
                }

                val result = backupRepo.importSingleComicPackage(
                    jsonFile = jsonTemp,
                    expectedJsonSha256 = expectedComicJsonSha256,
                    receivedComicTempFile = comicTemp,
                    expectedComicSha256 = expectedComicFileSha256,
                    destinationFolderTreeUri = pendingDestinationFolderUri
                )

                val summaryText = when {
                    result.fileWasTransferred && result.linkedToGuide ->
                        str(R.string.nearby_msg_comic_saved_and_linked, result.title)
                    result.fileWasTransferred ->
                        str(R.string.nearby_msg_comic_saved, result.title)
                    result.isDeltaOnly ->
                        str(R.string.nearby_msg_comic_delta_updated, result.title)
                    else ->
                        str(R.string.nearby_msg_comic_info_updated, result.title)
                }

                transferFinishedSuccessfully = true
                sendControlJson(
                    endpointId,
                    JSONObject().apply {
                        put("type", MSG_TRANSFER_ACK)
                        put("ok", true)
                        put("summary", summaryText)
                    }
                )
                teardownConnectionAndTempFiles()
                _state.update {
                    it.copy(
                        phase = NearbySyncPhase.Completed(
                            title = if (result.fileWasTransferred) {
                                str(R.string.nearby_msg_comic_received_title)
                            } else {
                                str(R.string.nearby_msg_comic_synced_title)
                            },
                            summary = summaryText,
                            receivedComicDocumentUri = result.documentUri
                        )
                    )
                }
            } catch (t: Throwable) {
                sendControlJson(
                    endpointId,
                    JSONObject().apply {
                        put("type", MSG_TRANSFER_ACK)
                        put("ok", false)
                        put("summary", t.localizedMessage ?: str(R.string.nearby_msg_comic_save_error))
                    }
                )
                teardownConnectionAndTempFiles()
                _state.update {
                    it.copy(
                        phase = NearbySyncPhase.Error(
                            t.localizedMessage ?: str(R.string.nearby_msg_comic_import_failed),
                            canRetry = true
                        )
                    )
                }
            }
        }
    }

    private suspend fun materializeReceivedPayloadToTempFile(payload: Payload, tempName: String): File =
        withContext(Dispatchers.IO) {
            val dest = File(syncCacheDir, tempName)
            val payloadFile = payload.asFile()
                ?: throw IOException(str(R.string.nearby_msg_invalid_received_file))

            val uri = payloadFile.asUri()
            if (uri != null) {
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output, bufferSize = 65_536)
                    }
                } ?: throw IOException(str(R.string.nearby_msg_cannot_read_nearby_file))
                // Delete the Nearby staging copy once copied to our managed temp file
                runCatching { appContext.contentResolver.delete(uri, null, null) }
                return@withContext dest
            }

            @Suppress("DEPRECATION")
            val javaFile = payloadFile.asJavaFile()
            if (javaFile != null && javaFile.exists()) {
                javaFile.inputStream().use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output, bufferSize = 65_536)
                    }
                }
                runCatching { javaFile.delete() }
                return@withContext dest
            }

            throw IOException(str(R.string.nearby_msg_cannot_access_file))
        }

    private fun sendControlJson(endpointId: String, json: JSONObject) {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        runCatching {
            connectionsClient.sendPayload(endpointId, Payload.fromBytes(bytes))
        }
    }

    private fun teardownConnectionAndTempFiles() {
        runCatching { connectionsClient.stopAdvertising() }
        runCatching { connectionsClient.stopDiscovery() }
        runCatching { connectionsClient.stopAllEndpoints() }
        activeEndpointId = null
        cleanupTempFilesAndFds()
    }

    private fun cleanupTempFilesAndFds() {
        for (fd in openFdsToClose.toList()) {
            runCatching { fd.close() }
        }
        openFdsToClose.clear()

        for (f in tempFilesToDelete.toList()) {
            runCatching { if (f.exists()) f.delete() }
        }
        tempFilesToDelete.clear()

        // Sweep any orphaned temp files in cacheDir/nearby_sync
        runCatching {
            syncCacheDir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    private fun resetProtocolTracking() {
        discoveredMap.clear()
        receivedPayloads.clear()
        payloadBytesProgress.clear()
        activeOutboundPayloadIds.clear()
        transferFinishedSuccessfully = false
        userExplicitlyCanceled = false
        expectedBackupPayloadId = null
        expectedBackupSize = 0L
        expectedBackupSha256 = null
        incomingComicOfferFileName = null
        incomingComicOfferSize = 0L
        incomingComicOfferTitle = null
        pendingDestinationFolderUri = null
        expectedComicJsonPayloadId = null
        expectedComicJsonSize = 0L
        expectedComicJsonSha256 = null
        expectedComicFilePayloadId = null
        expectedComicFileSize = 0L
        expectedComicFileSha256 = null
        expectComicBinaryFile = false
        receivedComicJsonComplete = false
        receivedComicFileComplete = false
        totalExpectedTransferBytes = 0L
    }

    companion object {
        const val SERVICE_ID = "com.aistudio.panelflow.nearby.sync.v1"
        private val STRATEGY = Strategy.P2P_POINT_TO_POINT

        private const val MSG_BACKUP_OFFER = "BACKUP_OFFER"
        private const val MSG_COMIC_OFFER = "COMIC_OFFER"
        private const val MSG_COMIC_OFFER_REPLY = "COMIC_OFFER_REPLY"
        private const val MSG_COMIC_MANIFEST = "COMIC_MANIFEST"
        private const val MSG_TRANSFER_ACK = "TRANSFER_ACK"
        private const val MSG_TRANSFER_CANCELED = "TRANSFER_CANCELED"
    }
}
