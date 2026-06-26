package com.pratham.cloudstorage.ui.sharing

import java.util.Date

/**
 * Data class representing a share link.
 */
data class ShareLink(
    val id: String,
    val name: String,
    val filePath: String,
    val createdDate: Date,
    val expirationDate: Date?,
    val passwordProtected: Boolean,
    val permission: Permission,
    val clickCount: Int,
    val lastAccessed: Date?,
    val isActive: Boolean
) {
    enum class Permission { VIEWER, CONTRIBUTOR, MANAGER, OWNER }

    fun isExpired(): Boolean {
        return (expirationDate?.time ?: Long.MAX_VALUE) < System.currentTimeMillis()
    }

    fun isExpiringSoon(): Boolean {
        val sevenDaysInMillis = 7 * 24 * 60 * 60 * 1000
        val now = System.currentTimeMillis()
        val expirationTime = expirationDate?.time ?: Long.MAX_VALUE
        return (expirationTime - now) < sevenDaysInMillis && !isExpired()
    }
}