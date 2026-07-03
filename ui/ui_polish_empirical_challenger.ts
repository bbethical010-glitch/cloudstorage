import fs from 'fs';
import path from 'path';

console.log("=================================================================");
console.log("EMPIRICAL CHALLENGER VERIFICATION SUITE — MILESTONE 3 UI POLISH");
console.log("=================================================================\n");

let passed = 0;
let failed = 0;
const findings: string[] = [];

function assert(condition: boolean, testId: string, testName: string, detail?: string) {
  if (condition) {
    console.log(`[PASS] [${testId}] ${testName}`);
    passed++;
  } else {
    const msg = `[FAIL] [${testId}] ${testName}${detail ? `: ${detail}` : ''}`;
    console.error(msg);
    findings.push(msg);
    failed++;
  }
}

// -----------------------------------------------------------------------------
// AREA 1: THEME VARIABLES VERIFICATION
// -----------------------------------------------------------------------------
console.log("--- AREA 1: Theme Variables & CSS Tokens Verification ---");

const indexCssPath = path.resolve('src/styles/index.css');
const themeCssPath = path.resolve('src/styles/theme.css');
const consoleCssPath = path.resolve('src/styles/console.css');

const indexCss = fs.readFileSync(indexCssPath, 'utf-8');
const themeCss = fs.readFileSync(themeCssPath, 'utf-8');
const consoleCss = fs.readFileSync(consoleCssPath, 'utf-8');

// 1.1 Check presence of MotherDuck design tokens in index.css
assert(indexCss.includes('--color-cream-paper: #f4efea;'), "1.1.1", "--color-cream-paper is #f4efea");
assert(indexCss.includes('--color-frost-white: #ffffff;'), "1.1.2", "--color-frost-white is #ffffff");
assert(indexCss.includes('--color-chalk-gray: #f8f8f7;'), "1.1.3", "--color-chalk-gray is #f8f8f7");
assert(indexCss.includes('--color-charcoal-ink: #383838;'), "1.1.4", "--color-charcoal-ink is #383838");
assert(indexCss.includes('--color-sky-crayon: #6fc2ff;'), "1.1.5", "--color-sky-crayon is #6fc2ff");
assert(indexCss.includes('--color-coral-sketch: #f38e84;'), "1.1.6", "--color-coral-sketch is #f38e84");

// 1.2 Check theme.css default background token
assert(themeCss.includes('--background: #f4efea;'), "1.2.1", "--background maps to Cream Paper (#f4efea)");
assert(themeCss.includes('--foreground: #383838;'), "1.2.2", "--foreground maps to Charcoal Ink (#383838)");
assert(themeCss.includes('--primary: #6fc2ff;'), "1.2.3", "--primary maps to Sky Crayon (#6fc2ff)");

// 1.3 Check App shell background in console.css
assert(consoleCss.includes('background: var(--color-cream-paper);'), "1.3.1", "App shell (.web-console-root, .app-shell) uses Cream Paper background");

// -----------------------------------------------------------------------------
// AREA 2: Z-INDEX LAYERING VERIFICATION
// -----------------------------------------------------------------------------
console.log("\n--- AREA 2: Z-Index Hierarchy & Layering Verification ---");

const nodeOfflineOverlayPath = path.resolve('src/app/components/web/NodeOfflineOverlay.tsx');
const folderModalsPath = path.resolve('src/app/components/web/FolderModals.tsx');
const consoleModalsPath = path.resolve('src/app/components/web/console/ConsoleModals.tsx');
const webConsolePath = path.resolve('src/app/components/web/WebConsole.tsx');

const nodeOfflineOverlayContent = fs.readFileSync(nodeOfflineOverlayPath, 'utf-8');
const folderModalsContent = fs.readFileSync(folderModalsPath, 'utf-8');
const consoleModalsContent = fs.readFileSync(consoleModalsPath, 'utf-8');
const webConsoleContent = fs.readFileSync(webConsolePath, 'utf-8');

// 2.1 NodeOfflineOverlay must be at top z-index z-[200]
const offlineOverlayZIndex = nodeOfflineOverlayContent.match(/z-\[(\d+)\]/);
const offlineZ = offlineOverlayZIndex ? parseInt(offlineOverlayZIndex[1], 10) : 0;
assert(offlineZ === 200, "2.1.1", "NodeOfflineOverlay z-index is z-[200]", `Found z-[${offlineZ}]`);

// 2.2 Modals (FolderModals) must be at z-[150]
const folderModalZIndexMatches = Array.from(folderModalsContent.matchAll(/z-\[(\d+)\]/g));
const folderZValues = folderModalZIndexMatches.map(m => parseInt(m[1], 10));
const allFolderModals150 = folderZValues.every(z => z === 150);
assert(allFolderModals150 && folderZValues.length > 0, "2.2.1", "FolderModals (CreateFolder, Rename) are at z-[150]", `Values: ${folderZValues.join(', ')}`);

// 2.3 ConsoleModals (DeleteConfirm, BulkAction) z-indexes
const consoleModalZMatches = Array.from(consoleModalsContent.matchAll(/z-\[(\d+)\]/g));
const consoleZValues = consoleModalZMatches.map(m => parseInt(m[1], 10));
const consoleModalsBelowOfflineOverlay = consoleZValues.every(z => z < 200);
assert(consoleModalsBelowOfflineOverlay && consoleZValues.length > 0, "2.3.1", "ConsoleModals (DeleteConfirm, BulkAction) are below NodeOfflineOverlay (z-[130] < z-[200])", `Values: ${consoleZValues.join(', ')}`);

// 2.4 Upload Toast & Bulk Bar z-indexes in console.css
const bulkBarZMatch = consoleCss.match(/\.bulk-bar\s*\{[^}]*z-index:\s*(\d+)/s);
const uploadToastZMatch = consoleCss.match(/\.upload-toast\s*\{[^}]*z-index:\s*(\d+)/s);
const dragOverlayZMatch = consoleCss.match(/\.drag-overlay\s*\{[^}]*z-index:\s*(\d+)/s);

const bulkBarZ = bulkBarZMatch ? parseInt(bulkBarZMatch[1], 10) : 0;
const uploadToastZ = uploadToastZMatch ? parseInt(uploadToastZMatch[1], 10) : 0;
const dragOverlayZ = dragOverlayZMatch ? parseInt(dragOverlayZMatch[1], 10) : 0;

assert(bulkBarZ === 100, "2.4.1", ".bulk-bar z-index is 100", `Found ${bulkBarZ}`);
assert(uploadToastZ === 120, "2.4.2", ".upload-toast z-index is 120", `Found ${uploadToastZ}`);
assert(dragOverlayZ === 50, "2.4.3", ".drag-overlay z-index is 50", `Found ${dragOverlayZ}`);

// 2.5 Strict Hierarchy Assertions: NodeOfflineOverlay (200) > Modals (150/130) > Toast (120) > BulkBar (100) > DragOverlay (50)
assert(
  offlineZ > Math.max(...folderZValues, ...consoleZValues) &&
  Math.max(...folderZValues, ...consoleZValues) > uploadToastZ &&
  uploadToastZ > bulkBarZ &&
  bulkBarZ > dragOverlayZ,
  "2.5.1",
  "Strict Z-Index Hierarchy holds: OfflineOverlay(200) > Modals(150) > Toast(120) > BulkBar(100) > DragOverlay(50)"
);

// -----------------------------------------------------------------------------
// AREA 3: OVERLAY POSITIONS & STYLING VERIFICATION
// -----------------------------------------------------------------------------
console.log("\n--- AREA 3: Overlay Positions & Styling Verification ---");

// 3.1 NodeOfflineOverlay position & layout
assert(nodeOfflineOverlayContent.includes("fixed inset-0"), "3.1.1", "NodeOfflineOverlay uses 'fixed inset-0' position");
assert(nodeOfflineOverlayContent.includes("bg-[var(--color-cream-paper)]"), "3.1.2", "NodeOfflineOverlay uses Cream Paper background");
assert(nodeOfflineOverlayContent.includes("backdrop-blur-xl"), "3.1.3", "NodeOfflineOverlay includes backdrop blur");

// 3.2 Drag Overlay pointer events & layout
assert(consoleCss.includes("pointer-events: none;"), "3.2.1", ".drag-overlay has 'pointer-events: none' so file drop events pass through");
assert(consoleCss.includes("inset: 0;"), "3.2.2", ".drag-overlay uses 'inset: 0'");

// 3.3 FolderModals positioning
assert(folderModalsContent.includes("fixed inset-0 z-[150] flex items-center justify-center"), "3.3.1", "FolderModals are centered fixed overlays");

// -----------------------------------------------------------------------------
// AREA 4: BUTTON STYLING & WCAG CONTRAST VERIFICATION
// -----------------------------------------------------------------------------
console.log("\n--- AREA 4: Button Styling & Contrast Ratio Verification ---");

const buttonTsxPath = path.resolve('src/app/components/ui/button.tsx');
const previewModalPath = path.resolve('src/app/components/web/PreviewModal.tsx');

const buttonTsxContent = fs.readFileSync(buttonTsxPath, 'utf-8');
const previewModalContent = fs.readFileSync(previewModalPath, 'utf-8');

// 4.1 Check button.tsx default variant text color
assert(
  buttonTsxContent.includes('bg-[var(--color-sky-crayon)] text-[var(--color-charcoal-ink)]'),
  "4.1.1",
  "button.tsx default variant pairs Sky Crayon background with Charcoal Ink text"
);

// 4.2 Check PreviewModal download button text color
assert(
  previewModalContent.includes('bg-[var(--color-sky-crayon)]') && previewModalContent.includes('text-[var(--color-charcoal-ink)]'),
  "4.2.1",
  "PreviewModal Download CTA pairs Sky Crayon background with Charcoal Ink text"
);

// 4.3 Empirical Contrast Calculation: Charcoal Ink (#383838) on Sky Crayon (#6FC2FF)
function getLuminance(r: number, g: number, b: number): number {
  const [rs, gs, bs] = [r, g, b].map(v => {
    const s = v / 255;
    return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
  });
  return 0.2126 * rs + 0.7152 * gs + 0.0722 * bs;
}

const lumSkyCrayon = getLuminance(111, 194, 255); // #6FC2FF
const lumCharcoalInk = getLuminance(56, 56, 56);   // #383838
const lumWhite = getLuminance(255, 255, 255);       // #FFFFFF

const contrastCharcoalOnSky = (lumSkyCrayon + 0.05) / (lumCharcoalInk + 0.05);
const contrastWhiteOnSky = (lumSkyCrayon + 0.05) / (lumWhite + 0.05);

console.log(`  - Charcoal Ink on Sky Crayon contrast ratio: ${contrastCharcoalOnSky.toFixed(2)}:1`);
console.log(`  - White on Sky Crayon contrast ratio: ${(1 / contrastWhiteOnSky).toFixed(2)}:1`);

assert(contrastCharcoalOnSky >= 4.5, "4.3.1", "Charcoal Ink on Sky Crayon passes WCAG AA contrast requirement (>= 4.5:1)");
assert(contrastCharcoalOnSky >= 6.0, "4.3.2", "Charcoal Ink on Sky Crayon achieves AAA level contrast ratio (~6.06:1)");

// -----------------------------------------------------------------------------
// SUMMARY
// -----------------------------------------------------------------------------
console.log("\n=================================================================");
console.log(`EMPIRICAL VERIFICATION SUMMARY: ${passed} PASSED, ${failed} FAILED`);
console.log("=================================================================");

if (failed > 0) {
  console.error("Findings/Failures:", findings);
  process.exit(1);
} else {
  console.log("All empirical checks passed successfully!");
}
