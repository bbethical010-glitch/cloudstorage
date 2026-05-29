import { create } from 'zustand';
import { devtools, persist } from 'zustand/middleware';

type ViewMode = 'list' | 'grid';

interface UIState {
  viewMode: ViewMode;
  setViewMode: (mode: ViewMode) => void;

  activeTab: string;
  setActiveTab: (tab: string) => void;

  isMobileMenuOpen: boolean;
  toggleMobileMenu: () => void;
  
  isCreateFolderModalOpen: boolean;
  openCreateFolderModal: () => void;
  closeCreateFolderModal: () => void;

  isRenameModalOpen: boolean;
  openRenameModal: () => void;
  closeRenameModal: () => void;
}

export const useUIStore = create<UIState>()(
  devtools(
    persist(
      (set) => ({
        // View Mode State
        viewMode: 'list',
        setViewMode: (mode) => set({ viewMode: mode }),

        // Active Tab State
        activeTab: 'Drive',
        setActiveTab: (tab) => set({ activeTab: tab }),

        // Mobile Menu State
        isMobileMenuOpen: false,
        toggleMobileMenu: () => set((state) => ({ isMobileMenuOpen: !state.isMobileMenuOpen })),

        // Modal States
        isCreateFolderModalOpen: false,
        openCreateFolderModal: () => set({ isCreateFolderModalOpen: true }),
        closeCreateFolderModal: () => set({ isCreateFolderModalOpen: false }),

        isRenameModalOpen: false,
        openRenameModal: () => set({ isRenameModalOpen: true }),
        closeRenameModal: () => set({ isRenameModalOpen: false }),
      }),
      {
        name: 'ui-storage', // name of the item in the storage (must be unique)
        partialize: (state) => ({ viewMode: state.viewMode, activeTab: state.activeTab }), // Only persist these fields
      }
    )
  )
);
