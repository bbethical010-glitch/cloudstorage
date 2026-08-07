export type VaultRole = 'VIEWER' | 'EDITOR' | 'MANAGER' | 'OWNER'

export interface Permissions {
    role: VaultRole
    canUpload: boolean
    canDownload: boolean
    canDelete: boolean
    canRename: boolean
    canCreateFolder: boolean
    canCreateShareLink: boolean
    canRevokeShareLink: boolean
    canManageSync: boolean
    canControlNode: boolean
    canTogglePublic: boolean
    canWakeNode: boolean
    canViewNodeStatus: boolean
    canViewActivityFeed: boolean
    canViewConnectedUsers: boolean
    canCreateProfile: boolean
    canViewSharedLinks: boolean
}

export function usePermissions(): Permissions {
    const role = (sessionStorage.getItem('node_role') || 'VIEWER').toUpperCase() as VaultRole
    
    return {
        role,
        canUpload:           ['EDITOR', 'MANAGER', 'OWNER'].includes(role),
        canDownload:         ['VIEWER', 'EDITOR', 'MANAGER', 'OWNER'].includes(role),
        canDelete:           ['MANAGER', 'OWNER'].includes(role),
        canRename:           ['EDITOR', 'MANAGER', 'OWNER'].includes(role),
        canCreateFolder:     ['EDITOR', 'MANAGER', 'OWNER'].includes(role),
        canCreateShareLink:  ['MANAGER', 'OWNER'].includes(role),
        canRevokeShareLink:  ['MANAGER', 'OWNER'].includes(role),
        canManageSync:       ['OWNER'].includes(role),
        canControlNode:      ['OWNER'].includes(role),
        canTogglePublic:     ['OWNER'].includes(role),
        canWakeNode:         ['OWNER'].includes(role),
        canViewNodeStatus:   ['MANAGER', 'OWNER'].includes(role),
        canViewActivityFeed: ['EDITOR', 'MANAGER', 'OWNER'].includes(role),
        canViewConnectedUsers: ['MANAGER', 'OWNER'].includes(role),
        canCreateProfile:    ['OWNER'].includes(role),
        canViewSharedLinks:  ['MANAGER', 'OWNER'].includes(role),
    }
}
