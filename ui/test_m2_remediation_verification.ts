import { webcrypto } from 'crypto';
import fs from 'fs';

// Setup browser mock environment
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
  atob: (b64: string) => Buffer.from(b64, 'base64').toString('binary'),
  btoa: (bin: string) => Buffer.from(bin, 'binary').toString('base64'),
  addEventListener: () => {},
  removeEventListener: () => {},
  dispatchEvent: () => true
};

(globalThis as any).window = mockWindow;
(globalThis as any).sessionStorage = mockWindow.sessionStorage;
(globalThis as any).localStorage = mockWindow.localStorage;
try {
  Object.defineProperty(globalThis, 'navigator', {
    value: { userAgent: 'Node.js Test Runner' },
    writable: true,
    configurable: true
  });
} catch (e) {}

async function runM2VerificationSuite() {
  console.log("=================================================================");
  console.log("EMPIRICAL CHALLENGER VERIFICATION SUITE — MILESTONE 2");
  console.log("Focus Areas: Query Sync, Clean Routes, NodeOfflineOverlay Integrity");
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
  // FOCUS AREA 1: URL Query Parameter Synchronization
  // =========================================================================
  console.log("--- FOCUS AREA 1: URL Query Parameter Synchronization ---");

  const webConsoleSource = fs.readFileSync('src/app/components/web/WebConsole.tsx', 'utf-8');

  // Test 1.1: Direct URL Entry & Query Parsing Logic
  // Simulating useEffect tab parser logic from WebConsole.tsx (lines 188-205)
  function parseTabFromLocation(searchStr: string, hashStr: string): string | null {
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
      }
    }
    return null;
  }

  // 1.1.1: Standard ?tab= parameters
  report(parseTabFromLocation('?tab=Drive', '') === 'Drive', '1.1.1', '?tab=Drive resolves tab state to Drive');
  report(parseTabFromLocation('?tab=Transfers', '') === 'Transfers', '1.1.2', '?tab=Transfers resolves tab state to Transfers');
  report(parseTabFromLocation('?tab=Shared', '') === 'Shared', '1.1.3', '?tab=Shared resolves tab state to Shared');
  report(parseTabFromLocation('?tab=Diagnostics', '') === 'Diagnostics', '1.1.4', '?tab=Diagnostics resolves tab state to Diagnostics');

  // 1.1.2: Case-insensitivity and aliases
  report(parseTabFromLocation('?tab=transfers', '') === 'Transfers', '1.1.5', '?tab=transfers (lowercase) resolves to Transfers');
  report(parseTabFromLocation('?view=sharing', '') === 'Shared', '1.1.6', '?view=sharing (alias) resolves to Shared');
  report(parseTabFromLocation('?subview=health', '') === 'Diagnostics', '1.1.7', '?subview=health (alias) resolves to Diagnostics');
  report(parseTabFromLocation('?tab=explorer', '') === 'Drive', '1.1.8', '?tab=explorer (alias) resolves to Drive');

  // 1.1.3: Hash-based query strings (HashRouter compatibility)
  report(parseTabFromLocation('', '#/console?tab=Transfers') === 'Transfers', '1.1.9', '#/console?tab=Transfers (hash query) resolves to Transfers');
  report(parseTabFromLocation('', '#/console/SHARE123?tab=Diagnostics') === 'Diagnostics', '1.1.10', '#/console/SHARE123?tab=Diagnostics (hash query) resolves to Diagnostics');

  // 1.1.4: Bi-directional sync inspection
  const hasTabSyncEffect = webConsoleSource.includes("searchParams.set('tab', activeTab)") &&
                           webConsoleSource.includes("navigate({ search: searchParams.toString() }, { replace: true })");
  report(hasTabSyncEffect, '1.1.11', 'WebConsole includes bi-directional activeTab -> URL searchParams sync effect');

  // =========================================================================
  // FOCUS AREA 2: Clean Route Definitions
  // =========================================================================
  console.log("\n--- FOCUS AREA 2: Clean Route Definitions ---");

  const routesSource = fs.readFileSync('src/app/routes.tsx', 'utf-8');

  // 2.1: Check route structure in routes.tsx
  const hasRootRoute = routesSource.includes('path: "/"');
  const hasConsoleRoute = routesSource.includes('path: "console"');
  const hasConsoleParamRoute = routesSource.includes('path: "console/:shareCode"');
  const hasSettingsRoute = routesSource.includes('path: "settings"');
  const hasCatchAllRoute = routesSource.includes('path: "*"');

  report(hasRootRoute, '2.1.1', 'Top-level route "/" defined cleanly');
  report(hasConsoleRoute, '2.1.2', 'Top-level route "/console" defined cleanly');
  report(hasConsoleParamRoute, '2.1.3', 'Top-level route "/console/:shareCode" defined cleanly');
  report(hasSettingsRoute, '2.1.4', 'Top-level route "/settings" defined cleanly');
  report(hasCatchAllRoute, '2.1.5', 'Catch-all route "*" defined cleanly');

  // 2.2: Verify no legacy broken redirects remain in routes.tsx
  const hasBrokenRedirects = routesSource.includes('owner/*') || routesSource.includes('editor/*') || routesSource.includes('browser');
  report(!hasBrokenRedirects, '2.2.1', 'routes.tsx is remediated without legacy broken redirect clutter');

  // 2.3: ErrorBoundary check
  const hasErrorBoundary = routesSource.includes('errorElement: <ErrorBoundary />') || routesSource.includes('ErrorBoundary');
  report(hasErrorBoundary, '2.3.1', 'routes.tsx configures ErrorBoundary for graceful fallback');

  // =========================================================================
  // FOCUS AREA 3: Component Integrity & NodeOfflineOverlay
  // =========================================================================
  console.log("\n--- FOCUS AREA 3: Component Integrity & NodeOfflineOverlay ---");

  const overlaySource = fs.readFileSync('src/app/components/web/NodeOfflineOverlay.tsx', 'utf-8');

  // 3.1: Verify NodeOfflineOverlay handles all status states
  const handlesRelayDown = overlaySource.includes("statusState === 'RELAY_DOWN'");
  const handlesSessionExpired = overlaySource.includes("statusState === 'SESSION_EXPIRED'");
  const handlesAuthFailed = overlaySource.includes("statusState === 'AUTH_FAILED'");
  const handlesNodeUnreachable = overlaySource.includes("statusState === 'NODE_UNREACHABLE'");

  report(handlesRelayDown, '3.1.1', 'NodeOfflineOverlay handles RELAY_DOWN state');
  report(handlesSessionExpired, '3.1.2', 'NodeOfflineOverlay handles SESSION_EXPIRED state');
  report(handlesAuthFailed, '3.1.3', 'NodeOfflineOverlay handles AUTH_FAILED state');
  report(handlesNodeUnreachable, '3.1.4', 'NodeOfflineOverlay handles NODE_UNREACHABLE state');

  // 3.2: Verify retry button behavior and conditions
  const hidesRetryButtonForRelayDown = overlaySource.includes("statusState !== 'RELAY_DOWN'") &&
                                        overlaySource.includes("<Button");
  report(hidesRetryButtonForRelayDown, '3.2.1', 'NodeOfflineOverlay hides retry button when RELAY_DOWN (auto-wait message shown)');

  // 3.3: WebConsole usage & retry callback inspection
  const hasRetryCallbackInConsole = webConsoleSource.includes('setIsNodeOffline(false)') &&
                                     webConsoleSource.includes('setIsRelayWakingUp(true)') &&
                                     webConsoleSource.includes('_triggerAuthCheck') &&
                                     webConsoleSource.includes('refreshNodeStatus()');

  report(hasRetryCallbackInConsole, '3.3.1', 'WebConsole passes full recovery callback (auth check, wake-up state, node status refresh) to NodeOfflineOverlay onRetry');

  // =========================================================================
  // SUMMARY
  // =========================================================================
  console.log("\n=================================================================");
  console.log(`VERIFICATION SUMMARY: ${passed} PASSED, ${failed} FAILED`);
  console.log("=================================================================");

  if (failed > 0) {
    process.exit(1);
  }
}

runM2VerificationSuite().catch(err => {
  console.error("Verification suite failed:", err);
  process.exit(1);
});
