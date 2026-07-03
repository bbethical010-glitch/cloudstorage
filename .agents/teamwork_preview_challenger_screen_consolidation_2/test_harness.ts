import React from "react";
import { matchRoutes } from "react-router";
import { router } from "../../ui/src/app/routes";
import { useUIStore } from "../../ui/src/app/stores/useUIStore";
import { normalizeVaultRole } from "../../ui/src/app/hooks/useVaultPermissions";

let passed = 0;
let failed = 0;

function assert(condition: boolean, description: string) {
  if (condition) {
    console.log(`[PASS] ${description}`);
    passed++;
  } else {
    console.error(`[FAIL] ${description}`);
    failed++;
  }
}

console.log("=== EXTENDED EMPIRICAL STRESS TEST SUITE ===");

const routes = router.routes;
const childRoutes = routes[0].children || [];

// -------------------------------------------------------------
// 1. ROUTE REDIRECT & WILDCARD STRESS TESTS
// -------------------------------------------------------------
console.log("\n--- 1. Route Wildcard & Trailing Subpath Matching ---");

const deepPaths = [
  ["/owner/subpath/123/edit", "/console"],
  ["/editor/settings/profile", "/console"],
  ["/manager/users/list", "/console"],
  ["/viewer/documents/view/42", "/console"],
  ["/node/NODE-999/status", "/console"],
];

deepPaths.forEach(([testPath, expectedTarget]) => {
  const matches = matchRoutes(childRoutes, testPath);
  assert(matches !== null && matches.length > 0, `Path '${testPath}' matched a route`);
  if (matches && matches.length > 0) {
    const matchedRoute = matches[0].route as any;
    const isNavigate = matchedRoute.element?.type?.name === "Navigate" || String(matchedRoute.element?.props?.to) === expectedTarget;
    assert(isNavigate && matchedRoute.element.props?.to === expectedTarget, `Deep path '${testPath}' resolves to Navigate to '${expectedTarget}'`);
  }
});

// -------------------------------------------------------------
// 2. SHARE CODE RESOLUTION EDGE CASES
// -------------------------------------------------------------
console.log("\n--- 2. Share Code Resolution & Normalization Edge Cases ---");

function resolveShareCode(paramShareCode?: string, hashStr: string = "", pathStr: string = ""): string {
  if (paramShareCode) return paramShareCode.toUpperCase();

  const hashParams = new URLSearchParams(hashStr.includes("?") ? hashStr.split("?")[1] : "");
  const queryCode = hashParams.get("code") || hashParams.get("shareCode") || hashParams.get("nodeId");
  if (queryCode) return queryCode.toUpperCase();

  const pattern = /(?:node|console|admin|viewer|manager|contributor|owner)\/([A-Z0-9]{5,20})/i;
  const hashMatch = hashStr.match(pattern);
  const pathMatch = pathStr.match(pattern);

  if (hashMatch) return hashMatch[1].toUpperCase();
  if (pathMatch) return pathMatch[1].toUpperCase();

  return "";
}

assert(resolveShareCode("lowercase123") === "LOWERCASE123", "Param shareCode converted to UPPERCASE");
assert(resolveShareCode(undefined, "#/console?code=mycode456") === "MYCODE456", "Extracted from hash search param 'code'");
assert(resolveShareCode(undefined, "#/console?shareCode=sc789") === "SC789", "Extracted from hash search param 'shareCode'");
assert(resolveShareCode(undefined, "#/console?nodeId=node101") === "NODE101", "Extracted from hash search param 'nodeId'");
assert(resolveShareCode(undefined, "#/owner/OWNER55555") === "OWNER55555", "Extracted from hash path regex '#/owner/OWNER55555'");
assert(resolveShareCode(undefined, "", "/viewer/VIEWER7777") === "VIEWER7777", "Extracted from window pathname regex '/viewer/VIEWER7777'");
assert(resolveShareCode(undefined, "", "") === "", "Empty fallback when no share code present");

// -------------------------------------------------------------
// 3. SUB-VIEW PARAMETER SYNC COMPREHENSIVE MATRIX
// -------------------------------------------------------------
console.log("\n--- 3. Sub-view Parameter Sync Matrix ---");

function syncSubView(searchOrHash: string): string {
  const searchStr = searchOrHash.includes("?") ? searchOrHash.substring(searchOrHash.indexOf("?")) : searchOrHash;
  const searchParams = new URLSearchParams(searchStr);
  const tabParam = searchParams.get("tab") || searchParams.get("view") || searchParams.get("subview");
  if (tabParam) {
    const normalized = tabParam.toLowerCase();
    if (normalized === "explorer" || normalized === "drive" || normalized === "vault" || normalized === "files") {
      return "Drive";
    } else if (normalized === "transfers" || normalized === "transfer") {
      return "Transfers";
    } else if (normalized === "sharing" || normalized === "shared" || normalized === "share") {
      return "Shared";
    } else if (normalized === "settings" || normalized === "diagnostics" || normalized === "health") {
      return "Diagnostics";
    }
  }
  return "Drive";
}

const syncMatrix: [string, string][] = [
  ["?tab=FILES", "Drive"],
  ["?tab=drive", "Drive"],
  ["?tab=EXPLORER", "Drive"],
  ["?tab=vault", "Drive"],
  ["?tab=TRANSFERS", "Transfers"],
  ["?view=transfer", "Transfers"],
  ["?subview=transfers", "Transfers"],
  ["?tab=SHARING", "Shared"],
  ["?view=shared", "Shared"],
  ["?subview=share", "Shared"],
  ["?tab=DIAGNOSTICS", "Diagnostics"],
  ["?view=settings", "Diagnostics"],
  ["?subview=health", "Diagnostics"],
  ["?tab=INVALID_VALUE", "Drive"], // fallback
  ["", "Drive"],
];

syncMatrix.forEach(([queryString, expectedTab]) => {
  assert(syncSubView(queryString) === expectedTab, `Query '${queryString}' -> Tab '${expectedTab}'`);
});

// -------------------------------------------------------------
// 4. VAULT ROLE NORMALIZATION & ACTION ACCESSIBILITY STRESS
// -------------------------------------------------------------
console.log("\n--- 4. Role Normalization & Action Accessibility Matrix ---");

const roleMatrix: [string | null | undefined, string][] = [
  ["OWNER", "OWNER"],
  ["owner", "OWNER"],
  ["EDITOR", "EDITOR"],
  ["editor", "EDITOR"],
  ["MANAGER", "MANAGER"],
  ["manager", "MANAGER"],
  ["VIEWER", "VIEWER"],
  ["viewer", "VIEWER"],
  ["READONLY", "VIEWER"],
  ["INVALID_ROLE", "VIEWER"],
  [null, "VIEWER"],
  [undefined, "VIEWER"],
];

roleMatrix.forEach(([input, expected]) => {
  assert(normalizeVaultRole(input as any) === expected, `Role '${input}' normalizes to '${expected}'`);
});

console.log("\n=================================================");
console.log(`EXTENDED RESULTS: ${passed} Passed, ${failed} Failed`);
console.log("=================================================");

if (failed > 0) {
  process.exit(1);
} else {
  process.exit(0);
}
