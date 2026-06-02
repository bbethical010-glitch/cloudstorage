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
            VaultPermission.CREATE_FOLDER,
            VaultPermission.RENAME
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
