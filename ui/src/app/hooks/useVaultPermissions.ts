export type VaultRole = 'VIEWER' | 'EDITOR' | 'MANAGER' | 'OWNER';

export function normalizeVaultRole(role?: string | null): VaultRole {
  switch ((role || '').toUpperCase()) {
    case 'EDITOR':
    case 'CONTRIBUTOR':
      return 'EDITOR';
    case 'MANAGER':
      return 'MANAGER';
    case 'OWNER':
    case 'ADMIN':
      return 'OWNER';
    case 'VIEWER':
    default:
      return 'VIEWER';
  }
}

export function useVaultPermissions() {
  const role = normalizeVaultRole(sessionStorage.getItem('node_vault_role') || 'VIEWER');
  return {
    canBrowse: true,
    canDownload: ['VIEWER', 'EDITOR', 'MANAGER', 'OWNER'].includes(role),
    canUpload: ['EDITOR', 'MANAGER', 'OWNER'].includes(role),
    canCreateFolder: ['EDITOR', 'MANAGER', 'OWNER'].includes(role),
    canRename: ['EDITOR', 'MANAGER', 'OWNER'].includes(role),
    canDelete: ['MANAGER', 'OWNER'].includes(role),
    role,
  };
}
