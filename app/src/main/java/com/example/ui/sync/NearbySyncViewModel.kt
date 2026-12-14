package com.example.ui.sync

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.ComicBookEntity
import com.example.data.local.LinkedFolderEntity
import com.example.data.sync.NearbySyncManager
import com.example.data.sync.NearbySyncRole
import com.example.data.sync.NearbySyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NearbySyncViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val database = AppDatabase.getInstance(appContext)
    private val manager = NearbySyncManager(appContext)

    val syncState: StateFlow<NearbySyncState> = manager.state

    val linkedFolders: StateFlow<List<LinkedFolderEntity>> = database.libraryDao()
        .observeFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun startSendFullBackup() {
        manager.startFlow(NearbySyncRole.SEND_FULL_BACKUP)
    }

    fun startReceive() {
        manager.startFlow(NearbySyncRole.RECEIVE)
    }

    fun startSendSingleComic(book: ComicBookEntity) {
        manager.startFlow(NearbySyncRole.SEND_SINGLE_COMIC, book)
    }

    fun startSendSingleComicByUri(documentUri: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val book = database.libraryDao().getBookOnce(documentUri) ?: return@launch
            launch(Dispatchers.Main.immediate) {
                manager.startFlow(NearbySyncRole.SEND_SINGLE_COMIC, book)
            }
        }
    }

    fun onPermissionsResult(granted: Boolean) {
        manager.onPermissionsResult(granted)
    }

    fun selectDiscoveredDevice(endpointId: String) {
        manager.selectDiscoveredDevice(endpointId)
    }

    fun confirmAuthCode() {
        manager.confirmAuthenticationCode()
    }

    fun rejectAuthCode() {
        manager.rejectAuthenticationCode()
    }

    fun selectDestinationFolder(treeUri: Uri) {
        // Persist read+write SAF permission if newly picked
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        manager.onDestinationFolderSelected(treeUri)
    }

    fun cancelDestinationFolderSelection() {
        manager.cancelDestinationFolderSelection()
    }

    fun cancelTransfer() {
        manager.cancelActiveTransfer()
    }

    fun retry() {
        manager.retry()
    }

    fun dismiss() {
        manager.dismiss()
    }

    override fun onCleared() {
        super.onCleared()
        manager.release()
    }
}
