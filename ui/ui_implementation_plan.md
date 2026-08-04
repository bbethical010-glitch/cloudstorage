# Easy Storage Cloud UX Redesign Plan

## Phase 1: Feature Inventory (Product Audit)

Based on the existing codebase, here is the complete inventory of features across the application:

### Storage & Files
* **File Browsing**: List/Grid/Gallery views, navigation breadcrumbs, sorting, filtering.
* **File Operations**: Upload (Files/Folders), Download, Create Folder, Rename, Delete, Move (implicit).
* **Media Preview**: Integrated viewer for Images, Videos, Audio, PDFs, Code, Markdown.
* **Vault**: Encrypted secure storage area.
* **Search**: Global search capabilities (files, folders, settings).
* **Quick Access**: Recent Files, Pinned Files, Favorites.

### Transfers & Networking
* **Transfer Manager**: Upload/Download queue, progress monitoring, ETA, pause/resume, retry, cancellation.
* **Connection Modes**: P2P (WebRTC data channels) and Relay fallback (encrypted binary streams).
* **Diagnostics**: Network diagnostics, connection quality, active peers, ping/latency.
* **Storage Analytics**: Space usage, quota, disk health.

### Access & Sharing
* **Authentication**: Node password, session tokens, guest access toggles.
* **Sharing System**: Share links, QR codes, expiration dates, passwords, permissions.
* **User Management**: Roles, permission editing, peer management.
* **Views**: Shared With Me, My Shares, Access History.

### System & Settings
* **Node Control**: Start/Stop server, background service management (Android), Port/Root directory config.
* **Relay & TURN**: Custom relay URL config, STUN/TURN credential injection.
* **Logs & Health**: Activity feed, error reports, system status, device battery/performance metrics.

---

## Phase 2: Information Architecture & UX

### Design System: Liquid Glass (ui-ux-pro-max)
* **Style**: Fluid effects, translucent glass panes, morphing elements, dynamic backdrop-filters.
* **Vibe**: Premium SaaS, comparable to Linear, Arc Browser, and MotherDuck.
* **Color Palette (Light)**:
  * Primary: `#1C1917` (Deep Slate)
  * Secondary: `#44403C` (Stone)
  * Background: `#FAFAF9` (Off-white)
  * CTA / Accent: `#CA8A04` (Premium Gold)
  * Text: `#0C0A09`
* **Typography**: Satoshi / General Sans / DM Sans.

### Global UX Rules
* No emojis for icons; strictly SVG (Lucide/Heroicons).
* `cursor-pointer` on all interactive elements.
* Smooth 150-300ms transitions on all hover/focus states.
* Floating UI components (e.g., floating navbars with 1rem inset padding).
* Consistent empty, loading, error, and offline states for every view.

### Navigation Hierarchy: Web Console
1. **Left Sidebar (Collapsible, Floating Glass)**
   * **Main**: Dashboard, Files, Vault, Transfers.
   * **Quick Filters**: Recent, Shared, Pinned.
   * **System**: Analytics, Diagnostics, Settings.
2. **Top Bar (Translucent)**
   * Global Search / Command Palette (`Cmd+K`).
   * Node Connection Status (Live Ping/Status).
   * Profile / Active Role.
3. **Main Content Area**
   * Contextual Floating Toolbar for bulk actions.
   * Breadcrumbs pinned to top.

### Navigation Hierarchy: Android App
1. **Bottom Navigation (Glass Pill)**
   * Dashboard, Files, Transfers, Settings.
2. **Floating Action Button (FAB)**
   * Context-aware (Upload/Create Folder in Files; Start/Stop in Dashboard).
3. **Screen Layout**
   * Top app bar merging seamlessly into the background.
   * Large, clear metric cards.

---

## Phase 3: Screen Redesign & Implementation Steps

We will rebuild the UI leveraging reusable components (e.g., `ESCCard`, `ESCButton`, `ESCModal`) that strictly follow the design tokens.

### Step 1: Core Design System
* Overhaul `index.css` and Tailwind config with the Liquid Glass color tokens and typography.
* Build the base `ESC*` component library (Buttons, Inputs, Cards, Dialogs, Toasts, Skeletons).

### Step 2: Web Console Reconstruction
* **Dashboard**: Redesign to immediately answer storage usage, network health, active connections, and recent activity via animated metric cards.
* **Layout**: Implement the new Sidebar, TopBar, and Command Palette.
* **File Browser**: Implement Split view, Grid/List toggle, integrated Context Menus, and Drag & Drop zones.
* **Transfer Manager**: Overhaul the queue drawer to show robust progress bars, speeds, and ETAs.
* **Modals**: Redesign sharing, permission, and preview modals using glass overlays.

### Step 3: Android App Reconstruction
* **Welcome/Onboarding**: Premium swipeable onboarding explaining local storage and remote access.
* **Dashboard**: Clear server toggle, Node ID display, QR code access, and hardware metrics.
* **Diagnostics**: Real-time log scrolling and connection graphs.
* **Settings**: Categorized, easy-to-read toggles and text inputs for advanced configurations.

## User Review Required

> [!IMPORTANT]  
> This is a complete teardown and rebuild of the UI layer. It will involve heavy modifications to all `.tsx` files in the `ui/src/app/components` directory. 
> 
> **Are you ready to approve this architectural plan and begin the Phase 3 implementation?** Do you have any specific layout preferences for the Web Console Dashboard vs the Android Dashboard?
