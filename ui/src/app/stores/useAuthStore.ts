import { create } from 'zustand';
import { devtools } from 'zustand/middleware';
import { lockVault } from '../lib/crypto';

type AuthMode = 'login' | 'signup' | 'none';
type UserRole = 'VIEWER' | 'EDITOR' | 'MANAGER' | 'OWNER';

interface AuthState {
  isAuthenticated: boolean;
  userRole: UserRole;
  authMode: AuthMode;
  username: string;
  
  setIsAuthenticated: (isAuthenticated: boolean) => void;
  setUserRole: (role: UserRole) => void;
  setAuthMode: (mode: AuthMode) => void;
  setUsername: (username: string) => void;
  
  logout: () => void;
}

const initialState = {
  isAuthenticated: false,
  userRole: 'VIEWER' as UserRole,
  authMode: 'none' as AuthMode,
  username: '',
};

export const useAuthStore = create<AuthState>()(
  devtools(
    (set) => ({
      ...initialState,
      setIsAuthenticated: (isAuthenticated) => set({ isAuthenticated }, false, 'Auth/setIsAuthenticated'),
      setUserRole: (role) => set({ userRole: role }, false, 'Auth/setUserRole'),
      setAuthMode: (mode) => set({ authMode: mode }, false, 'Auth/setAuthMode'),
      setUsername: (username) => set({ username }, false, 'Auth/setUsername'),
      logout: () => {
        lockVault();
        // Clear tokens from storage
        sessionStorage.removeItem("cloud_storage_token");
        sessionStorage.removeItem("cloud_storage_android_token");
        sessionStorage.removeItem('node_session_token');
        sessionStorage.removeItem('node_vault_role');
        sessionStorage.removeItem('node_username');
        sessionStorage.removeItem('node_password_temp');
        
        // Reset state to initial values
        set(initialState, false, 'Auth/logout');
      },
    }),
    { name: 'AuthStore' }
  )
);
