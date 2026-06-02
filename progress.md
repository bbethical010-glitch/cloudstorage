Web Console UI Fixes & Enhancements
Fix critical UX issues in the web console: preview loading performance, floating selection toolbar positioning, and add a first-time interactive tutorial.

Proposed Changes
1. Fix Preview Panel — Eliminate Buffering / Long Load Times
The PreviewModal currently has two problems causing "infinite buffering":

For relay/local mode files (images, text, PDFs), it uses shouldDirectStream which sets directStreamUrl — but for the preview panel (embedded in the sidebar), the same full-blob-fetch logic runs even for small images. The aspect-square container and nested loading spinners give the impression of perpetual buffering.
The isLoading state shows a SquareLoader with "Buffering Stream..." text but has no timeout or retry. If the fetch fails silently or hangs, the user sees infinite buffering.
Changes to 
PreviewModal.tsx
:

Add a 10-second timeout to the blob fetch with auto-retry (max 2 attempts) and a clear error message if all retries fail
Add a progress indicator during loading (show "Loading 2.4 MB..." using file size from metadata)
For images in relay/local mode, use directStreamUrl with an <img> tag directly (no blob fetch needed — the browser handles it natively with HTTP caching)
Remove the aspect-square constraint on the preview container that forces a fixed box even while content is loading — use min-h-[180px] instead, allowing the content to size naturally
Add loading="eager" and decoding="async" attributes to <img> tags for faster rendering
For video, add preload="auto" instead of preload="metadata" when the file is small (< 50MB)
2. Fix Floating Bulk Actions Bar — Viewport-Centered & Responsive
The bulk-bar currently uses position: absolute; left: 50%; transform: translateX(-50%) inside the <main> file panel, which means it's centered relative to the file panel — not the viewport. When sidebars resize, it gets clipped or hidden behind them.

Changes to 
console.css
:

Change .bulk-bar from position: absolute to position: fixed
Set bottom: 24px; left: 50%; transform: translateX(-50%); z-index: 100 to center it on the viewport
This makes it always visible regardless of sidebar state
Changes to 
WebConsole.tsx
:

Move the {/* Floating Bulk Actions Bar */} JSX block out of the <main> element and place it at the top-level overlay section (alongside the upload toast, delete confirm modals, etc.) so it renders relative to the viewport, not the panel
3. Add Interactive First-Time Tutorial
Create a new ConsoleTutorial component that provides a step-by-step guided tour of the web console. It should:

Highlight key UI areas (sidebar, file browser, preview panel, upload button, search bar)
Show tooltips/spotlights pointing to each feature
Allow the user to skip at any time
Persist a tutorial_completed flag in localStorage so it only appears on first login
Not block the UI — the tutorial overlays on top of the existing console
New file: 
ConsoleTutorial.tsx
:

Self-contained component with ~8 tutorial steps
Each step highlights a region of the screen with a spotlight/cutout overlay
Navigation: "Next", "Previous", "Skip Tutorial" buttons
Steps cover: Welcome, Sidebar Navigation, File Browser, Upload Files, Search, Preview Panel, Bulk Actions, Keyboard Shortcuts
Glassmorphic tooltip design matching the console's dark theme
Smooth transitions between steps using framer-motion
Changes to 
WebConsole.tsx
:

Import and render <ConsoleTutorial /> at the overlay level
Add data-tutorial-id attributes to key elements (sidebar, upload button, search input, file browser area, preview panel) so the tutorial can target them
4. Refactoring from UI_ISSUES.md
The UI_ISSUES.md file identifies 4 major issues. Given the scope of issues 1-3 above, I will address the practical, high-impact items from the document in this change:

4a. Extract Inline Sub-Components from WebConsole.tsx
Move AnimatedFolder and SquareLoader to shared utility files (they're duplicated in both WebConsole.tsx and PreviewModal.tsx)
Extract DeleteConfirmModal and BulkActionModal to their own file 
ConsoleModals.tsx
 (append to existing file)
Extract the inline useNodeStatus hook to 
useNodeStatus.ts
Extract the duplicate fetchJson function (defined inline in WebConsole.tsx, lines 103-124, shadowing the import from apiUtils) — remove the duplicate
4b. Consistent Notification System
Standardize user feedback by ensuring all file actions (upload, delete, rename, move, create folder) use sonner toast notifications consistently
NOTE

The full architectural refactoring recommended in UI_ISSUES.md (Zustand state management, unified StorageProvider, shared component trees) is a multi-day effort. This plan addresses the immediate, user-facing issues and begins the refactoring by extracting the most egregious inline components and hooks.

Verification Plan
Automated Tests
npm run build:ui — ensure production build succeeds with no errors
./gradlew assembleDebug — ensure APK builds successfully
Manual Verification
Open the web console, select files → verify the bulk action bar appears centered on the viewport and remains centered when resizing sidebars
Select a file (image, video, text) → verify preview loads within 2-3 seconds without infinite buffering
Clear localStorage and reload → verify the tutorial appears on first visit
Complete or skip the tutorial → reload → verify it does not appear again