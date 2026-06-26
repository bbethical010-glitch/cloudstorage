package com.pratham.cloudstorage.ui.sharing

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.shareIn
import androidx.lifecycle.viewModelScope
import java.util.Date
import java.util.UUID

/**
 * ViewModel for managing share links.
 */
class ShareLinkViewModel : ViewModel() {

    private val _shareList = MutableLiveData<List<ShareLink>>()
    val shareList: LiveData<List<ShareLink>> = _shareList

    private val _sharedFlow = MutableSharedFlow<ShareLink>(replay = 0)
    val sharedFlow = _sharedFlow.shareIn(
        scope = viewModelScope,
        started = kotlinx.coroutines.flow.SharingStarted.Eagerly,
        replay = 0
    )

    init {
        // Load initial share list (in a real app, this would come from a repository)
        loadShares()
    }

    private fun loadShares() {
        // For now, we'll create some dummy data
        val dummyShares = listOf(
            ShareLink(
                id = UUID.randomUUID().toString(),
                name = "Vacation Photos",
                filePath = "/storage/emulated/0/DCIM/Camera",
                createdDate = Date(System.currentTimeMillis() - 2 * 24 * 60 * 60 * 1000),
                expirationDate = Date(System.currentTimeMillis() + 7 * 24 * 60 * 60 * 1000),
                passwordProtected = true,
                permission = ShareLink.Permission.VIEWER,
                clickCount = 15,
                lastAccessed = Date(System.currentTimeMillis() - 24 * 60 * 60 * 1000),
                isActive = true
            ),
            ShareLink(
                id = UUID.randomUUID().toString(),
                name = "Work Documents",
                filePath = "/storage/emulated/0/Documents/Work",
                createdDate = Date(System.currentTimeMillis() - 5 * 24 * 60 * 60 * 1000),
                expirationDate = null, // No expiration
                passwordProtected = false,
                permission = ShareLink.Permission.OWNER,
                clickCount = 0,
                lastAccessed = null,
                isActive = true
            )
        )
        _shareList.value = dummyShares
        dummyShares.forEach { _sharedFlow.tryEmit(it) }
    }

    fun createShare(
        name: String,
        filePath: String,
        expirationDate: Date?,
        passwordProtected: Boolean,
        permission: ShareLink.Permission
    ): ShareLink {
        val newShare = ShareLink(
            id = UUID.randomUUID().toString(),
            name = name,
            filePath = filePath,
            createdDate = Date(),
            expirationDate = expirationDate,
            passwordProtected = passwordProtected,
            permission = permission,
            clickCount = 0,
            lastAccessed = null,
            isActive = true
        )
        val currentList = _shareList.value ?: emptyList()
        _shareList.value = (currentList + newShare).sortedByDescending { it.createdDate }
        _sharedFlow.tryEmit(newShare)
        return newShare
    }

    fun deleteShare(shareId: String) {
        val currentList = _shareList.value ?: emptyList()
        val updatedList = currentList.filter { it.id != shareId }
        _shareList.value = updatedList
        // In a real app, we would also delete from the repository
    }

    fun updateShare(
        shareId: String,
        name: String,
        filePath: String,
        expirationDate: Date?,
        passwordProtected: Boolean,
        permission: ShareLink.Permission
    ) {
        val currentList = _shareList.value ?: emptyList()
        val updatedList = currentList.map { share ->
            if (share.id == shareId) {
                share.copy(
                    name = name,
                    filePath = filePath,
                    expirationDate = expirationDate,
                    passwordProtected = passwordProtected,
                    permission = permission
                )
            } else {
                share
            }
        }
        _shareList.value = updatedList
        updatedList.firstOrNull { it.id == shareId }?.let { _sharedFlow.tryEmit(it) }
    }

    fun updateExpiration(shareId: String, newExpirationDate: Date?) {
        val currentList = _shareList.value ?: emptyList()
        val updatedList = currentList.map { share ->
            if (share.id == shareId) share.copy(expirationDate = newExpirationDate) else share
        }
        _shareList.value = updatedList
        updatedList.firstOrNull { it.id == shareId }?.let { _sharedFlow.tryEmit(it) }
    }

    fun togglePasswordProtection(shareId: String, enabled: Boolean) {
        val currentList = _shareList.value ?: emptyList()
        val updatedList = currentList.map { share ->
            if (share.id == shareId) share.copy(passwordProtected = enabled) else share
        }
        _shareList.value = updatedList
        updatedList.firstOrNull { it.id == shareId }?.let { _sharedFlow.tryEmit(it) }
    }

    fun incrementDownloadCount(shareId: String) {
        val currentList = _shareList.value ?: emptyList()
        val updatedList = currentList.map { share ->
            if (share.id == shareId) share.copy(clickCount = share.clickCount + 1, lastAccessed = Date()) else share
        }
        _shareList.value = updatedList
        updatedList.firstOrNull { it.id == shareId }?.let { _sharedFlow.tryEmit(it) }
    }

    /**
     * Update the last accessed time for a share.
     */
    fun updateLastAccessed(shareId: String) {
        val currentList = _shareList.value ?: emptyList()
        val updatedList = currentList.map { share ->
            if (share.id == shareId) share.copy(lastAccessed = Date()) else share
        }
        _shareList.value = updatedList
        updatedList.firstOrNull { it.id == shareId }?.let { _sharedFlow.tryEmit(it) }
    }

    /**
     * Toggle the active status of a share.
     */
    fun toggleActive(shareId: String) {
        val currentList = _shareList.value ?: emptyList()
        val updatedList = currentList.map { share ->
            if (share.id == shareId) share.copy(isActive = !share.isActive) else share
        }
        _shareList.value = updatedList
        updatedList.firstOrNull { it.id == shareId }?.let { _sharedFlow.tryEmit(it) }
    }

    /**
     * Extend the expiration date of a share by the specified number of days.
     * If the share has no expiration date, sets it to now + days.
     */
    fun extendExpiry(shareId: String, days: Long = 7) {
        val currentList = _shareList.value ?: emptyList()
        val updatedList = currentList.map { share ->
            if (share.id == shareId) {
                val newExpirationDate = share.expirationDate?.let { Date(it.time + days * 24 * 60 * 60 * 1000) }
                    ?: Date(System.currentTimeMillis() + days * 24 * 60 * 60 * 1000)
                share.copy(expirationDate = newExpirationDate)
            } else {
                share
            }
        }
        _shareList.value = updatedList
        updatedList.firstOrNull { it.id == shareId }?.let { _sharedFlow.tryEmit(it) }
    }

    /**
     * Regenerate a share link: creates a new share with the same settings but a new ID,
     * resetting click count and last accessed time.
     * Returns the new share.
     */
    fun regenerateLink(shareId: String): ShareLink {
        val currentList = _shareList.value ?: emptyList()
        val originalShare = currentList.firstOrNull { it.id == shareId }
        if (originalShare == null) {
            throw IllegalArgumentException("Share not found: $shareId")
        }
        val newShare = ShareLink(
            id = UUID.randomUUID().toString(),
            name = originalShare.name,
            filePath = originalShare.filePath,
            createdDate = Date(),
            expirationDate = originalShare.expirationDate,
            passwordProtected = originalShare.passwordProtected,
            permission = originalShare.permission,
            clickCount = 0,
            lastAccessed = null,
            isActive = originalShare.isActive
        )
        val updatedList = (currentList.filter { it.id != shareId }) + newShare
        _shareList.value = updatedList.sortedByDescending { it.createdDate }
        // Emit the new share
        _sharedFlow.tryEmit(newShare)
        return newShare
    }
}