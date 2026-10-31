import { useEffect, useState } from 'react'

export type VaultRole = 'VIEWER' | 'EDITOR' | 'MANAGER' | 'OWNER'

export const roleLabel = (role: VaultRole): string => role === 'EDITOR' ? 'Contributor' :
    role === 'MANAGER' ? 'Manager' : role === 'OWNER' ? 'Owner' : 'Viewer'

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

const readRole = (): VaultRole => {
    const raw = (sessionStorage.getItem('node_role') || 'VIEWER').toUpperCase()
    return (['VIEWER', 'EDITOR', 'MANAGER', 'OWNER'].includes(raw) ? raw : 'VIEWER') as VaultRole
}

export function notifyRoleChanged(role?: string) {
    if (role) sessionStorage.setItem('node_role', role.toUpperCase())
    window.dispatchEvent(new Event('esc-role-change'))
}

export function usePermissions(): Permissions {
    const [role, setRole] = useState<VaultRole>(readRole)

    useEffect(() => {
        const update = () => setRole(readRole())
        window.addEventListener('storage', update)
        window.addEventListener('esc-role-change', update)
        return () => {
            window.removeEventListener('storage', update)
            window.removeEventListener('esc-role-change', update)
        }
    }, [])
    
    return {
        role,
        canUpload:           ['EDITOR', 'MANAGER', 'OWNER'].includes(role),
        canDownload:         ['VIEWER', 'EDITOR', 'MANAGER', 'OWNER'].includes(role),
        canDelete:           ['MANAGER', 'OWNER'].includes(role),
        canRename:           ['MANAGER', 'OWNER'].includes(role),
        canCreateFolder:     ['EDITOR', 'MANAGER', 'OWNER'].includes(role),
        canCreateShareLink:  ['MANAGER', 'OWNER'].includes(role),
        canRevokeShareLink:  ['MANAGER', 'OWNER'].includes(role),
        canManageSync:       ['OWNER'].includes(role),
        canControlNode:      ['OWNER'].includes(role),
        canTogglePublic:     ['OWNER'].includes(role),
        canWakeNode:         ['OWNER'].includes(role),
        canViewNodeStatus:   ['MANAGER', 'OWNER'].includes(role),
        canViewActivityFeed: ['MANAGER', 'OWNER'].includes(role),
        canViewConnectedUsers: ['MANAGER', 'OWNER'].includes(role),
        canCreateProfile:    ['OWNER'].includes(role),
        canViewSharedLinks:  ['MANAGER', 'OWNER'].includes(role),
    }
}
