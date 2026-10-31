package com.pratham.cloudstorage

enum class VaultPermission {
    BROWSE,
    DOWNLOAD,
    UPLOAD,
    CREATE_FOLDER,
    RENAME,
    DELETE
}

sealed class VaultRole(
    val roleName: String,
    val permissions: Set<VaultPermission>
) {
    object Viewer : VaultRole(
        "VIEWER",
        setOf(VaultPermission.BROWSE, VaultPermission.DOWNLOAD)
    )

    object Editor : VaultRole(
        "EDITOR",
        setOf(
            VaultPermission.BROWSE,
            VaultPermission.DOWNLOAD,
            VaultPermission.UPLOAD,
            VaultPermission.CREATE_FOLDER
        )
    )

    object Manager : VaultRole(
        "MANAGER",
        setOf(
            VaultPermission.BROWSE,
            VaultPermission.DOWNLOAD,
            VaultPermission.UPLOAD,
            VaultPermission.CREATE_FOLDER,
            VaultPermission.RENAME,
            VaultPermission.DELETE
        )
    )

    object Owner : VaultRole(
        "OWNER",
        VaultPermission.values().toSet()
    )

    fun has(permission: VaultPermission): Boolean = permissions.contains(permission)

    val displayName: String get() = when (this) {
        Viewer -> "Viewer"
        Editor -> "Contributor"
        Manager -> "Manager"
        Owner -> "Owner"
    }

    val description: String get() = when (this) {
        Viewer -> "Browse and download files."
        Editor -> "Browse, download, upload new files and create folders. No rename, move, delete or share management."
        Manager -> "Contributor access plus rename, move, delete and manage share links. No user or host administration."
        Owner -> "Full access, including users and host settings."
    }

    companion object {
        val all: List<VaultRole> = listOf(Viewer, Editor, Manager, Owner)

        fun fromName(value: String?): VaultRole {
            return when (value?.trim()?.uppercase()) {
                "VIEWER" -> Viewer
                "EDITOR", "CONTRIBUTOR" -> Editor
                "MANAGER" -> Manager
                "OWNER", "ADMIN" -> Owner
                else -> Viewer
            }
        }
    }
}
