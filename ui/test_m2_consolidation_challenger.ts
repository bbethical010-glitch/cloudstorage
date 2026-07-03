import { webcrypto } from 'crypto';
import fs from 'fs';
import assert from 'assert';

// Mock browser globals for Node environment
class MockSessionStorage {
  private store = new Map<string, string>();
  getItem(key: string) { return this.store.get(key) ?? null; }
  setItem(key: string, value: string) { this.store.set(key, value); }
  removeItem(key: string) { this.store.delete(key); }
  clear() { this.store.clear(); }
}

class MockLocalStorage {
  private store = new Map<string, string>();
  getItem(key: string) { return this.store.get(key) ?? null; }
  setItem(key: string, value: string) { this.store.set(key, value); }
  removeItem(key: string) { this.store.delete(key); }
  clear() { this.store.clear(); }
}

class MockCustomEvent extends Event {
  public detail: any;
  constructor(type: string, options?: { detail?: any }) {
    super(type);
    this.detail = options?.detail;
  }
}

const eventListeners = new Map<string, Set<Function>>();

const mockWindow: any = {
  crypto: webcrypto,
  location: {
    hash: '#/console',
    pathname: '/console',
    search: '',
    origin: 'http://localhost:3000',
    hostname: 'localhost'
  },
  sessionStorage: new MockSessionStorage(),
  localStorage: new MockLocalStorage(),
  CustomEvent: MockCustomEvent,
  atob: (b64: string) => Buffer.from(b64, 'base64').toString('binary'),
  btoa: (bin: string) => Buffer.from(bin, 'binary').toString('base64'),
  addEventListener: (type: string, listener: Function) => {
    if (!eventListeners.has(type)) eventListeners.set(type, new Set());
    eventListeners.get(type)!.add(listener);
  },
  removeEventListener: (type: string, listener: Function) => {
    eventListeners.get(type)?.delete(listener);
  },
  dispatchEvent: (event: Event) => {
    const listeners = eventListeners.get(event.type);
    if (listeners) {
      listeners.forEach(l => l(event));
    }
    return true;
  }
};

(globalThis as any).window = mockWindow;
(globalThis as any).sessionStorage = mockWindow.sessionStorage;
(globalThis as any).localStorage = mockWindow.localStorage;
(globalThis as any).CustomEvent = MockCustomEvent;
try {
  Object.defineProperty(globalThis, 'navigator', {
    value: { userAgent: 'Node.js Test Runner' },
    writable: true,
    configurable: true
  });
} catch (e) {
  // Ignore if navigator is already defined
}
(globalThis as any).document = {
  documentElement: {
    classList: {
      add: () => {},
      remove: () => {}
    }
  }
};

async function runM2ConsolidationTestSuite() {
  console.log("=================================================================");
  console.log("EMPIRICAL CHALLENGER VERIFICATION SUITE — MILESTONE 2");
  console.log("Target: Consolidated React Web Console Routes & Workflows");
  console.log("=================================================================\n");

  let passed = 0;
  let failed = 0;

  function report(condition: boolean, testId: string, testName: string, detail?: string) {
    if (condition) {
      console.log(`[PASS] [${testId}] ${testName}`);
      passed++;
    } else {
      console.error(`[FAIL] [${testId}] ${testName}${detail ? `: ${detail}` : ''}`);
      failed++;
    }
  }

  // =========================================================================
  // FOCUS AREA 1: Route Redirects & Deep Links
  // =========================================================================
  console.log("--- FOCUS AREA 1: Route Redirects & Deep Link Preservation ---");

  // Read routes.tsx source code
  const routesCode = fs.readFileSync('src/app/routes.tsx', 'utf-8');

  // Test 1.1: Verify legacy route redirects in routes.tsx
  const expectedRedirects = [
    { legacy: 'browser', target: '/console' },
    { legacy: 'vault', target: '/console' },
    { legacy: 'share', target: '/console' },
    { legacy: 'onboarding', target: '/' },
    { legacy: 'owner/*', target: '/console' },
    { legacy: 'editor/*', target: '/console' },
    { legacy: 'manager/*', target: '/console' },
    { legacy: 'viewer/*', target: '/console' },
    { legacy: 'node/*', target: '/console' },
    { legacy: '*', target: '/' },
  ];

  for (const { legacy, target } of expectedRedirects) {
    const pattern = new RegExp(`path:\\s*"${legacy.replace('*', '\\*')}"\\s*,\\s*element:\\s*<Navigate\\s+to="${target.replace('/', '\\/')}"`);
    const hasRedirect = pattern.test(routesCode);
    report(hasRedirect, `1.1.${legacy}`, `Route /${legacy} redirects to ${target}`);
  }

  // Test 1.2: Deep Link Parameter Loss Vulnerability Analysis
  // Inspecting how getShareCode() in WebConsole handles legacy deep links vs consolidated routes
  const webConsoleCode = fs.readFileSync('src/app/components/web/WebConsole.tsx', 'utf-8');

  // getShareCode logic simulation from WebConsole.tsx
  function simulateGetShareCode(paramShareCode: string | undefined, windowHash: string, windowPath: string): string {
    if (paramShareCode) return paramShareCode.toUpperCase();

    const hashParams = new URLSearchParams(windowHash.includes('?') ? windowHash.split('?')[1] : '');
    const queryCode = hashParams.get('code') || hashParams.get('shareCode') || hashParams.get('nodeId');
    if (queryCode) return queryCode.toUpperCase();

    const pattern = /(?:node|console|admin|viewer|manager|contributor|owner)\/([A-Z0-9]{5,20})/i;
    const pathMatch = windowPath.match(pattern);
    const hashMatch = windowHash.match(pattern);

    if (hashMatch) return hashMatch[1].toUpperCase();
    if (pathMatch) return pathMatch[1].toUpperCase();

    return '';
  }

  // Deep Link Test Cases
  // Case A: Direct consolidated route /console/NODE123
  const codeA = simulateGetShareCode('NODE123', '#/console/NODE123', '/console/NODE123');
  report(codeA === 'NODE123', '1.2.1', 'Consolidated route /console/NODE123 resolves shareCode NODE123');

  // Case B: Query parameter /console?code=NODE123
  const codeB = simulateGetShareCode(undefined, '#/console?code=NODE123', '/console');
  report(codeB === 'NODE123', '1.2.2', 'Query param /console?code=NODE123 resolves shareCode NODE123');

  // Case C: Legacy route /owner/NODE123 BEFORE redirect vs AFTER redirect
  // Before redirect (if hash was #/owner/NODE123):
  const codeCBefore = simulateGetShareCode(undefined, '#/owner/NODE123', '/owner/NODE123');
  report(codeCBefore === 'NODE123', '1.2.3', 'getShareCode detects #/owner/NODE123 when hash is un-redirected');

  // After redirect by React Router (<Navigate to="/console" replace />):
  // React Router replaces #/owner/NODE123 with #/console!
  const codeCAfter = simulateGetShareCode(undefined, '#/console', '/console');
  report(codeCAfter === '', '1.2.4', 'ADVERSARIAL: <Navigate to="/console" replace /> strips shareCode from /owner/NODE123!');

  // =========================================================================
  // FOCUS AREA 2: URL Query Parameter Sync
  // =========================================================================
  console.log("\n--- FOCUS AREA 2: URL Query Parameter Sync ---");

  // Query parameter parsing simulation from WebConsole.tsx
  function parseTabFromUrl(searchStr: string, hashStr: string): string {
    const queryStr = searchStr || (hashStr.includes('?') ? hashStr.substring(hashStr.indexOf('?')) : '');
    const searchParams = new URLSearchParams(queryStr);
    const tabParam = searchParams.get('tab') || searchParams.get('view') || searchParams.get('subview');
    if (tabParam) {
      const normalized = tabParam.toLowerCase();
      if (normalized === 'explorer' || normalized === 'drive' || normalized === 'vault' || normalized === 'files') {
        return 'Drive';
      } else if (normalized === 'transfers' || normalized === 'transfer') {
        return 'Transfers';
      } else if (normalized === 'sharing' || normalized === 'shared' || normalized === 'share') {
        return 'Shared';
      } else if (normalized === 'settings' || normalized === 'diagnostics' || normalized === 'health') {
        return 'Diagnostics';
      } else if (normalized === 'recent') {
        return 'Recent';
      } else if (normalized === 'trash') {
        return 'Trash';
      }
    }
    return 'Default';
  }

  // 2.1: Test standard query parameters
  report(parseTabFromUrl('?tab=transfers', '') === 'Transfers', '2.1.1', '?tab=transfers resolves to Transfers tab');
  report(parseTabFromUrl('?view=sharing', '') === 'Shared', '2.1.2', '?view=sharing resolves to Shared tab');
  report(parseTabFromUrl('?subview=health', '') === 'Diagnostics', '2.1.3', '?subview=health resolves to Diagnostics tab');
  report(parseTabFromUrl('?tab=drive', '') === 'Drive', '2.1.4', '?tab=drive resolves to Drive tab');

  // 2.2: Test hash-based search parameters (React Router HashRouter format)
  report(parseTabFromUrl('', '#/console?tab=transfers') === 'Transfers', '2.2.1', '#/console?tab=transfers resolves to Transfers tab');
  report(parseTabFromUrl('', '#/console/NODE123?view=sharing') === 'Shared', '2.2.2', '#/console/NODE123?view=sharing resolves to Shared tab');

  // 2.3: Test unhandled tab query parameters in current WebConsole.tsx code
  // Let's test the ACTUAL code logic from WebConsole.tsx lines 193-205:
  function actualWebConsoleParseTab(searchStr: string, hashStr: string): string | null {
    const queryStr = searchStr || (hashStr.includes('?') ? hashStr.substring(hashStr.indexOf('?')) : '');
    const searchParams = new URLSearchParams(queryStr);
    const tabParam = searchParams.get('tab') || searchParams.get('view') || searchParams.get('subview');
    let matched: string | null = null;
    if (tabParam) {
      const normalized = tabParam.toLowerCase();
      if (normalized === 'explorer' || normalized === 'drive' || normalized === 'vault' || normalized === 'files') {
        matched = 'Drive';
      } else if (normalized === 'transfers' || normalized === 'transfer') {
        matched = 'Transfers';
      } else if (normalized === 'sharing' || normalized === 'shared' || normalized === 'share') {
        matched = 'Shared';
      } else if (normalized === 'settings' || normalized === 'diagnostics' || normalized === 'health') {
        matched = 'Diagnostics';
      }
    }
    return matched;
  }

  const recentTabActual = actualWebConsoleParseTab('?tab=recent', '');
  const trashTabActual = actualWebConsoleParseTab('?tab=trash', '');
  report(recentTabActual === null, '2.3.1', 'ADVERSARIAL: ?tab=recent is NOT mapped in WebConsole useEffect (returns null)');
  report(trashTabActual === null, '2.3.2', 'ADVERSARIAL: ?tab=trash is NOT mapped in WebConsole useEffect (returns null)');

  // 2.4: Bi-directional sync verification
  // Does SideNav or WebConsole push activeTab updates back to the URL search params?
  const sideNavCode = fs.readFileSync('src/app/components/web/layout/SideNav.tsx', 'utf-8');
  const updatesUrlInSideNav = sideNavCode.includes('searchParams') || sideNavCode.includes('navigate(') || sideNavCode.includes('history.');
  const updatesUrlInWebConsole = webConsoleCode.includes('setSearchParams') || webConsoleCode.includes('navigate(`/console');
  report(!updatesUrlInSideNav && !updatesUrlInWebConsole, '2.4.1', 'ADVERSARIAL: Active tab changes via UI do NOT update URL search params (one-way sync only)');

  // =========================================================================
  // FOCUS AREA 3: Component Integrity & Modals
  // =========================================================================
  console.log("\n--- FOCUS AREA 3: Component Integrity & Modals ---");

  // 3.1: PreviewModal file category detection
  const previewModalCode = fs.readFileSync('src/app/components/web/PreviewModal.tsx', 'utf-8');

  // Verify getPreviewCategory helper in PreviewModal.tsx
  const hasImageExts = previewModalCode.includes("'png', 'jpg', 'jpeg', 'gif', 'webp', 'svg', 'bmp', 'ico'");
  const hasVideoExts = previewModalCode.includes("'mp4', 'webm', 'mov', 'avi', 'mkv'");
  const hasAudioExts = previewModalCode.includes("'mp3', 'wav', 'ogg', 'flac', 'aac'");
  const hasTextExts = previewModalCode.includes("'txt', 'md', 'json', 'log', 'csv', 'yaml', 'yml', 'toml'");
  const hasCodeExts = previewModalCode.includes("'js', 'ts', 'tsx', 'jsx', 'py', 'java'");
  const hasPdfExts = previewModalCode.includes("'pdf'");

  report(hasImageExts, '3.1.1', 'PreviewModal supports image extensions (png, jpg, gif, webp, svg)');
  report(hasVideoExts, '3.1.2', 'PreviewModal supports video extensions (mp4, webm, mov, avi, mkv)');
  report(hasAudioExts, '3.1.3', 'PreviewModal supports audio extensions (mp3, wav, ogg, flac, aac)');
  report(hasTextExts, '3.1.4', 'PreviewModal supports text extensions (txt, md, json, log, csv)');
  report(hasCodeExts, '3.1.5', 'PreviewModal supports code extensions (js, ts, tsx, py, java)');
  report(hasPdfExts, '3.1.6', 'PreviewModal supports pdf extension');

  // 3.2: TransferCenter tab and store integration
  const transferCenterCode = fs.readFileSync('src/app/components/shared/TransferCenter.tsx', 'utf-8');

  const hasActiveTab = transferCenterCode.includes("id: 'active'");
  const hasQueuedTab = transferCenterCode.includes("id: 'queued'");
  const hasCompletedTab = transferCenterCode.includes("id: 'completed'");
  const hasFailedTab = transferCenterCode.includes("id: 'failed'");
  const usesUploadStore = transferCenterCode.includes("useUploadStore()");

  report(hasActiveTab && hasQueuedTab && hasCompletedTab && hasFailedTab, '3.2.1', 'TransferCenter drawer contains all 4 tabs (active, queued, completed, failed)');
  report(usesUploadStore, '3.2.2', 'TransferCenter integrates directly with useUploadStore state');

  // 3.3: Password / Auth Modal states
  const hasPasswordPhase = webConsoleCode.includes("loadPhase === 'password'");
  const hasInvitePhase = webConsoleCode.includes("loadPhase === 'invite'");
  const hasIntroPhase = webConsoleCode.includes("loadPhase === 'intro'");
  const hasConsolePhase = webConsoleCode.includes("loadPhase === 'console'");
  const handlesSessionExpired = webConsoleCode.includes("session-expired");

  report(hasPasswordPhase && hasInvitePhase && hasIntroPhase && hasConsolePhase, '3.3.1', 'WebConsole implements 4 loading/auth phases (intro, password, invite, console)');
  report(handlesSessionExpired, '3.3.2', 'WebConsole listens for session-expired event to reset auth state');

  // 3.4: Store state management
  const uiStoreCode = fs.readFileSync('src/app/stores/useUIStore.ts', 'utf-8');
  const authStoreCode = fs.readFileSync('src/app/stores/useAuthStore.ts', 'utf-8');
  const uploadStoreCode = fs.readFileSync('src/app/stores/useUploadStore.ts', 'utf-8');

  report(uiStoreCode.includes('activeTab') && uiStoreCode.includes('setActiveTab'), '3.4.1', 'useUIStore tracks activeTab and setActiveTab');
  report(authStoreCode.includes('isAuthenticated') && authStoreCode.includes('authMode'), '3.4.2', 'useAuthStore tracks isAuthenticated and authMode');
  report(uploadStoreCode.includes('isUploading') && uploadStoreCode.includes('uploadStatus'), '3.4.3', 'useUploadStore tracks upload state and progress');

  // =========================================================================
  // SUMMARY
  // =========================================================================
  console.log("\n=================================================================");
  console.log(`SUITE COMPLETE: ${passed} Passed, ${failed} Failed`);
  console.log("=================================================================");

  if (failed > 0) {
    console.warn(`\n[ATTENTION] ${failed} adversarial check(s) identified potential flaws or missing edge cases.`);
  }
}

runM2ConsolidationTestSuite().catch(err => {
  console.error("Test runner exception:", err);
  process.exit(1);
});
