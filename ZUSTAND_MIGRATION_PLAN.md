# Zustand State Management Migration Plan

## 1. Introduction & Goals

This document outlines the step-by-step plan to migrate the state management of the AndroidCloudStorageApp from its current implementation (a mix of `useState`, `useRef`, prop-drilling, and custom hooks) to **Zustand**.

The primary goals are to:
-   **Address Architectural Gaps**: Solve the issues outlined in `UI_ISSUES.md`, primarily the monolithic `WebConsole.tsx` and inadequate state management.
-   **Improve Developer Experience (DX)**: Simplify state logic, reduce boilerplate, and make the codebase easier to reason about.
-   **Enhance Performance**: Eliminate unnecessary re-renders by allowing components to subscribe to only the state slices they need.
-   **Unify State Logic**: Remove code duplication between `WebConsole.tsx` (web) and `AndroidBrowser.tsx` (Android) by having both consume the same state stores.

## 2. Guiding Principles

The migration will adhere to the following principles:

1.  **Incremental Migration**: The refactoring will be done in phases, one domain of state at a time. This minimizes risk and allows for testing at each stage.
2.  **Atomic Stores**: We will create separate, focused stores for different state domains. This keeps concerns separated.
3.  **Middleware by Default**:
    -   `devtools`: All stores will be wrapped in `devtools` for easy debugging with the Redux DevTools extension.
    -   `persist`: UI preferences (like theme or view mode) will be wrapped in `persist` to save them to `localStorage`.
4.  **Selectors for Performance**: Components will always use selectors (`store(state => state.pieceOfState)`) to subscribe to the smallest possible piece of state, preventing unnecessary re-renders.

## 3. Store Architecture

We will create the following stores in `ui/src/app/stores/`:

1.  **`useUIStore.ts`**: Manages global UI state that isn't tied to data.
    -   `state`: `viewMode` ("list" | "grid"), `activeTab`, `isMobileMenuOpen`, modal states (e.g., `isCreateFolderModalOpen`).
    -   `actions`: `setViewMode`, `setActiveTab`, `toggleMobileMenu`, `openModal`, `closeModal`.

2.  **`useFileStore.ts`**: The central store for file browsing data and actions.
    -   `state`: `files` (the current directory listing), `currentPath`, `searchQuery`, `selectedFiles`, `sortState`.
    -   `actions`: `setFiles`, `setCurrentPath`, `setSearchQuery`, `addSelectedFile`, `clearSelectedFiles`, `createFolder`, `renameFile`, `deleteFiles`. This will eventually absorb the logic from `useFileBrowser.ts` and `useFileActions.ts`.

3.  **`useWebRTCStore.ts`**: Encapsulates the complex state of the WebRTC connection.
    -   `state`: `connectionState`, `isReady`, `isDataChannelReady`, `transport`, `relayTransport`, `iceServers`.
    -   `actions`: `setConnectionState`, `setTransport`, `setIceServers`. The `useWebRTC.ts` hook will be refactored to use this store instead of its internal `useState`.

4.  **`useUploadStore.ts`**: Manages the state of file uploads.
    -   `state`: `uploads` (a map of file IDs to their status, progress, etc.), `isUploading`.
    -   `actions`: `addUpload`, `updateUploadProgress`, `setUploadSuccess`, `setUploadError`, `clearCompleted`.

---

## 4. Phased Execution Plan

This migration will proceed in 5 distinct phases.

---

### **Phase 1: UI State (`useUIStore`)**

**Goal**: Migrate the simplest, most global UI state to a new `useUIStore`. This is a low-risk starting point.

**Steps**:
1.  **Create Store**: Create `ui/src/app/stores/useUIStore.ts`. Define the state and actions for `viewMode`, `activeTab`, and `isMobileMenuOpen`. Wrap the store in `devtools` and `persist` middleware.
2.  **Refactor `WebConsole.tsx`**:
    -   Find the `useState` declarations for `viewMode`, `activeTab`, and `isMobileMenuOpen`.
    -   Remove them.
    -   Replace them with calls to the new store.
        -   `const viewMode = useUIStore(state => state.viewMode);`
        -   `const setViewMode = useUIStore(state => state.setViewMode);`
3.  **Verification**:
    -   Run the application.
    -   Confirm that switching between "List" and "Grid" view still works.
    -   Confirm that the view mode persists after a page refresh (thanks to the `persist` middleware).
    -   Confirm the mobile menu still opens and closes correctly.

---

### **Phase 2: File Browser State (`useFileStore`)**

**Goal**: Centralize the core file browsing logic, absorbing the `useFileBrowser` hook.

**Steps**:
1.  **Create Store**: Create `ui/src/app/stores/useFileStore.ts`. Define the state for `files`, `currentPath`, and `searchQuery`. Add basic actions like `setFiles`, `setCurrentPath`, `setSearchQuery`.
2.  **Refactor `useFileBrowser.ts`**:
    -   Modify this hook. Instead of using `useState` internally, it should now get its state from `useFileStore` and call actions on `useFileStore` to update it.
    -   The primary role of `useFileBrowser` will now be to contain the `fetch` logic, and upon success, call `useFileStore.getState().setFiles(...)`.
3.  **Refactor `WebConsole.tsx`**:
    -   Ensure `WebConsole.tsx` continues to use `useFileBrowser`. Because the hook is now backed by the store, the component should update correctly with no major changes yet.
4.  **Verification**:
    -   Run the application.
    -   Navigate through folders.
    -   Use the search bar.
    -   Confirm that the file list updates correctly. Check the Redux DevTools to see the `useFileStore` state changing.

---

### **Phase 3: WebRTC Connection State (`useWebRTCStore`)**

**Goal**: Untangle the complex state management from the `useWebRTC.ts` hook.

**Steps**:
1.  **Create Store**: Create `ui/src/app/stores/useWebRTCStore.ts`. Define state for `connectionState`, `isReady`, `isDataChannelReady`, etc.
2.  **Refactor `useWebRTC.ts`**:
    -   This is the most critical step. Go into the `useWebRTC.ts` hook.
    -   Remove all `useState` calls related to connection state (e.g., `useState<P2PConnectionState>('connecting')`).
    -   Replace them with calls to the store's `set` actions (e.g., `useWebRTCStore.getState().setConnectionState('connecting')`).
    -   The hook should still contain all the WebRTC API logic, event listeners, and timeouts, but it should **delegate state storage** to the Zustand store.
3.  **Refactor `WebConsole.tsx`**:
    -   Find where the component reads connection state from the `useWebRTC()` hook's return value.
    -   Change it to read directly from the `useWebRTCStore`.
        -   `const connectionState = useWebRTCStore(state => state.connectionState);`
4.  **Verification**:
    -   Connect to an Android node.
    -   Verify that the connection status indicator in the UI updates correctly (`connecting` -> `connected`).
    -   Verify that file operations (which depend on the transport) still work.
    -   Verify that the app correctly detects a disconnection and transitions to the "fallback" or "disconnected" state.

---

### **Phase 4: File Actions & Uploads**

**Goal**: Move mutation logic (create, delete, rename) and upload management into the stores.

**Steps**:
1.  **Refactor `useFileActions.ts`**:
    -   Move the functions (`handleCreateFolder`, `handleDeleteFile`, etc.) from the hook into `useFileStore` as actions.
    -   These actions will perform the API call and then update the store's state (`setFiles`) upon success.
2.  **Create `useUploadStore.ts`**:
    -   Create the upload store as defined in the architecture section.
3.  **Refactor `WebConsole.tsx` Upload Logic**:
    -   Remove the local `useState` for `isUploading`, `uploadProgress`, etc.
    -   Rewrite the `handleFileUpload` logic to use the `useUploadStore` actions. The component will now just read from this store to display progress.
4.  **Verification**:
    -   Test creating a new folder.
    -   Test renaming and deleting a file.
    -   Test uploading a single file and a folder, and verify the progress UI updates correctly.

---

### **Phase 5: Unify `AndroidBrowser.tsx`**

**Goal**: Eliminate code duplication by refactoring `AndroidBrowser.tsx` to use the new Zustand stores.

**Steps**:
1.  **Refactor `AndroidBrowser.tsx`**:
    -   Go into the component and remove all local `useState` and `useEffect` logic for managing files, path, and search.
    -   Remove the `useFilesQuery` hook.
    -   Have the component subscribe to `useFileStore` to get the `files`, `currentPath`, etc.
    -   Have its action handlers (e.g., `handleNavigateFolder`, `submitCreateFolder`) call the actions in `useFileStore`.
    -   The `androidBridge` calls should now be made from within the store actions, conditionally, if the environment is Android.
2.  **Verification**:
    -   Run the app in the Android WebView.
    -   Confirm that all file browsing functionality (navigation, search, create folder, upload) works identically to the web UI.
    -   Confirm that both UIs are now powered by the same state logic.
