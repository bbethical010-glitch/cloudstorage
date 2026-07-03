# Web Console Clean Routes & View Integration Strategy
**Milestone 2 Audit Remediation — Explorer 3 Report**
**Target Working Directory**: `/Users/prathampandey/Desktop/AndroidCloudStorageApp/.agents/teamwork_preview_explorer_screen_consolidation_6`

---

## 1. Executive Summary & Problem Context

During the forensic audit of Milestone 2 (Screen & Workflow Consolidation), Evidence Item #4 highlighted a critical routing facade in `ui/src/app/routes.tsx`:

> **Auditor Evidence Item 4**: `ui/src/app/routes.tsx` uses catch-all redirects (`{ path: "owner/*", element: <Navigate to="/console" replace /> }`) collapsing role-based route views into single catch-all redirects.

### Key Deficiencies Identified:
1. **Destruction of Role-Based Deep Linking**: When users navigate to `/owner/NODE_ID`, `/editor/NODE_ID`, or `/viewer/NODE_ID`, `routes.tsx` forcefully strips the role prefix and redirects to `/console`, losing both role context and share code.
2. **Loss of Sub-View Parameters**: Deep links such as `/owner/NODE_ID/transfers` or `/viewer/NODE_ID/diagnostics` are collapsed into `/console`, breaking genuine sub-view routing for `TransferCenter`, `DiagnosticsCenter`, `FileTable`, and `ShareModal`.
3. **Decoupled State Management**: `WebConsole.tsx` manages view tabs via internal Zustand state (`activeTab`) rather than synchronizing bidirectionally with URL route segments.

This document formulates a clean, robust, and dynamic routing & view integration strategy that eliminates facade redirects, enforces role permissions dynamically, and integrates genuine view rendering.

---

## 2. Forensic Analysis of Affected Files

### A. `ui/src/app/routes.tsx` (Lines 20–33)
```typescript
{ path: "console", Component: WebConsole },
{ path: "console/:shareCode", Component: WebConsole },
{ path: "settings", Component: AndroidSettings },
{ path: "browser", element: <Navigate to="/console" replace /> },
{ path: "vault", element: <Navigate to="/console" replace /> },
{ path: "onboarding", element: <Navigate to="/" replace /> },
{ path: "share", element: <Navigate to="/console" replace /> },
{ path: "owner/*", element: <Navigate to="/console" replace /> },
{ path: "editor/*", element: <Navigate to="/console" replace /> },
{ path: "manager/*", element: <Navigate to="/console" replace /> },
{ path: "viewer/*", element: <Navigate to="/console" replace /> },
{ path: "node/*", element: <Navigate to="/console" replace /> },
```
**Impact**: All role-specific (`owner/*`, `editor/*`, `manager/*`, `viewer/*`) and entity-specific (`node/*`, `vault/*`, `share/*`) routes hit catch-all `<Navigate to="/console" replace />` components, completely bypassing React Router's match params.

### B. `ui/src/app/components/web/WebConsole.tsx` (Lines 182–206 & Lines 207–226)
- `getShareCode()` extracts node IDs using fallback regex matches on `location.pathname` or `window.location.hash`.
- Tab synchronization (Lines 188–205) only checks URL search parameters (`?tab=...` or `?subview=...`) and ignores hierarchical route paths like `/console/:shareCode/:subview` or `/:role/:shareCode/:subview`.
- View rendering (Lines 1900–1956) switches views exclusively based on `activeTab === "Transfers"` or `activeTab === "Diagnostics"` without reflecting state back to the address bar.

### C. `ui/src/app/App.tsx` (Lines 144–150 & Lines 485–498)
- `checkRemoteAuth()` parses `nodeId` from hash regex `/\/(?:console|node|admin|viewer|manager|contractor|owner|editor)\/([^/?#]+)/i`.
- Because routes redirect to `/console`, initial hash matches are wiped during routing render cycles.

---

## 3. Architecture of Clean Dynamic Route System

### 3.1 Structured Route Definitions (`routes.tsx`)
Instead of catch-all redirects, `routes.tsx` will define explicit, dynamic route patterns that delegate path parameters directly to `WebConsole`:

```typescript
export const router = createHashRouter([
  {
    path: "/",
    Component: Root,
    errorElement: <ErrorBoundary />,
    children: [
      { index: true, Component: AndroidDashboard },
      { path: "console", Component: WebConsole },
      { path: "console/:shareCode", Component: WebConsole },
      { path: "console/:shareCode/:subview", Component: WebConsole },

      // Dynamic Role-Based Routes
      { path: ":role/:shareCode", Component: WebConsole },
      { path: ":role/:shareCode/:subview", Component: WebConsole },

      // Entity Aliases (Directly mapped to WebConsole)
      { path: "node/:shareCode", Component: WebConsole },
      { path: "node/:shareCode/:subview", Component: WebConsole },
      { path: "vault/:shareCode", Component: WebConsole },
      { path: "vault/:shareCode/:subview", Component: WebConsole },

      // Mobile & Settings Routes
      { path: "settings", Component: AndroidSettings },
      
      // Global Catch-all for invalid paths only
      { path: "*", element: <Navigate to="/" replace /> },
    ],
  },
]);
```

### 3.2 Dynamic Parameter Extraction in `WebConsole.tsx`
`WebConsole` will extract `:role`, `:shareCode`, and `:subview` directly using `useParams()`:

```typescript
const { role: urlRole, shareCode: paramShareCode, subview: urlSubview } = useParams<{
  role?: string;
  shareCode?: string;
  subview?: string;
}>();
```

---

## 4. Sub-View & Role Synchronization Engine

### 4.1 Role Synchronization
When `urlRole` is present in the URL path (`owner`, `editor`, `manager`, `viewer`):
1. Normalize via `normalizeVaultRole(urlRole)`.
2. Update `useAuthStore.getState().setUserRole(normalizedRole)`.
3. Save to `sessionStorage.setItem('node_vault_role', normalizedRole)`.
4. `useVaultPermissions()` immediately updates UI capabilities across the console.

### 4.2 Two-Way Sub-View Synchronization
`WebConsole` will maintain two-way synchronization between URL route/query params and `activeTab`:

```
URL Path / Hash (:subview)  <===>  Zustand `activeTab`  <===>  Rendered View
  - drive / files / explorer  <--->  "Drive"             <--->  FileTable / FileGrid
  - transfers / transfer      <--->  "Transfers"         <--->  TransferCenter
  - diagnostics / health      <--->  "Diagnostics"       <--->  DiagnosticsCenter
  - shared / sharing          <--->  "Shared"            <--->  FileTable (Filtered)
  - share                     <--->  "Drive" + Modal     <--->  ShareModal Overlay
```

When a user selects a tab in `SideNav`:
```typescript
const handleTabSelect = (tabLabel: string) => {
  setActiveTab(tabLabel);
  const currentRoleSlug = (currentRole || 'viewer').toLowerCase();
  const currentCode = shareCode || '';
  const subviewSlug = tabLabel.toLowerCase();
  if (currentCode) {
    navigate(`/${currentRoleSlug}/${currentCode}/${subviewSlug}`);
  }
};
```

---

## 5. View Rendering & Role Capability Matrix

| View Component | Route Path / Tab | VIEWER Role | EDITOR Role | MANAGER / OWNER Role |
| :--- | :--- | :--- | :--- | :--- |
| **`FileTable` / `FileGrid`** | `/drive`, `/shared`, `/` | Read-only list & preview. Upload, Rename, Move, Delete buttons **hidden/disabled**. Drag-drop blocked. | Full browse, download, upload, create folder, rename, move. Delete restricted. | Unrestricted access (upload, download, rename, move, bulk delete, permissions). |
| **`TransferCenter`** | `/transfers` | View active downloads. Upload queue disabled. | View active uploads/downloads, pause, resume, cancel transfers. | Full control over upload & download transfer queues. |
| **`DiagnosticsCenter`** | `/diagnostics` | Read-only storage metrics, health status, and signaling stats. | Read-only metrics & network telemetry. | Live telemetry, connection reset, terminal logs, relay controls. |
| **`ShareModal`** | `/share` or modal trigger | Hidden / View-only share code display. | Generate invite links, set expiry, toggle read-only flags. | Full share link generation, invite revocation, role management. |

---

## 6. Proposed Code Modifications

### 6.1 `ui/src/app/routes.tsx` (Complete Replacement)
```typescript
import { createHashRouter, Navigate, useRouteError } from "react-router";
import { Root } from "./components/Root";
import { AndroidDashboard } from "./components/android/AndroidDashboard";
import { AndroidSettings } from "./components/android/AndroidSettings";
import { WebConsole } from "./components/web/WebConsole";

function ErrorBoundary() {
  const error = useRouteError();
  console.error("Router Error:", error);
  return <Navigate to="/" replace />;
}

export const router = createHashRouter([
  {
    path: "/",
    Component: Root,
    errorElement: <ErrorBoundary />,
    children: [
      { index: true, Component: AndroidDashboard },
      { path: "console", Component: WebConsole },
      { path: "console/:shareCode", Component: WebConsole },
      { path: "console/:shareCode/:subview", Component: WebConsole },

      // Dynamic Role Routes
      { path: ":role/:shareCode", Component: WebConsole },
      { path: ":role/:shareCode/:subview", Component: WebConsole },

      // Entity Aliases
      { path: "node/:shareCode", Component: WebConsole },
      { path: "node/:shareCode/:subview", Component: WebConsole },
      { path: "vault/:shareCode", Component: WebConsole },
      { path: "vault/:shareCode/:subview", Component: WebConsole },

      { path: "settings", Component: AndroidSettings },
      { path: "*", element: <Navigate to="/" replace /> },
    ],
  },
]);
```

### 6.2 `ui/src/app/components/web/WebConsole.tsx` (Key Updates)
```typescript
// 1. Extract params
const { role: urlRole, shareCode: paramShareCode, subview: urlSubview } = useParams<{
  role?: string;
  shareCode?: string;
  subview?: string;
}>();

// 2. Synchronize Role from URL
useEffect(() => {
  if (urlRole) {
    const validRoles = ['owner', 'editor', 'manager', 'viewer', 'admin', 'contributor'];
    if (validRoles.includes(urlRole.toLowerCase())) {
      storeRole(urlRole);
    }
  }
}, [urlRole, storeRole]);

// 3. Synchronize Sub-view from Route Path or Query Params
useEffect(() => {
  const target = (urlSubview || '').toLowerCase();
  const searchStr = location.search || (window.location.hash.includes('?') ? window.location.hash.substring(window.location.hash.indexOf('?')) : '');
  const searchParams = new URLSearchParams(searchStr);
  const queryTab = (searchParams.get('tab') || searchParams.get('view') || searchParams.get('subview') || '').toLowerCase();

  const active = target || queryTab;
  if (active === 'transfers' || active === 'transfer') {
    setActiveTab('Transfers');
  } else if (active === 'diagnostics' || active === 'health' || active === 'settings') {
    setActiveTab('Diagnostics');
  } else if (active === 'shared' || active === 'sharing') {
    setActiveTab('Shared');
  } else if (active === 'drive' || active === 'files' || active === 'vault') {
    setActiveTab('Drive');
  } else if (active === 'share') {
    setShowShareModal(true);
  }
}, [urlSubview, location.search, location.hash, setActiveTab]);
```

---

## 7. Verification & Audit Compliance Plan

1. **Build Verification**:
   ```bash
   cd ui && npm run build
   ```
2. **Deep Link Verification Checklist**:
   - `/owner/1A2B-3C4D`: Verifies `WebConsole` renders with `OWNER` role badge and shareCode `1A2B-3C4D`.
   - `/viewer/1A2B-3C4D/transfers`: Verifies `WebConsole` renders `<TransferCenter />` with read-only viewer permissions.
   - `/editor/1A2B-3C4D/diagnostics`: Verifies `WebConsole` renders `<DiagnosticsCenter />`.
   - `/console/1A2B-3C4D/share`: Verifies `ShareModal` opens automatically.
3. **Regression Check**: Ensure native Android WebView bridge (`app.local.cloud`) continues to load `/console` without error.

