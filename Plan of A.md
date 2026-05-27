Here is the recommended Plan of Action, starting with the safest, highest-impact changes and moving toward the more complex protocol upgrades.

──────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

Phase 1: Tame the Monolith (Safest & Highest Priority)
Goal: Break down the 1,800-line WebConsole.tsx into maintainable pieces without changing any underlying business logic or network behavior.

What to implement first:

1. Extract Pure Presentational Components: Create a new folder ui/src/app/components/web/console/ and extract visual pieces that don’t rely heavily on state.
  • Topbar.tsx (Logo, Search bar, Settings trigger)
  • Sidebar.tsx (Navigation tabs, Storage meter)
  • FileTable.tsx / FileGrid.tsx (The actual rendering of the files)
2. Extract Business Logic into Custom Hooks: Move the raw data fetching and state mutation out of the UI components.
  • Create useFileBrowser.ts (handles fetching files, sorting, and filtering).
  • Create useFileActions.ts (handles delete, rename, and move).
3. Safety Strategy: Do this in a dedicated Git branch (e.g., refactor/web-console). Test the UI strictly in the desktop browser before worrying about the Android WebView. Because you are only moving code around (not changing logic), the risk of breaking transfers is near zero.

──────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

Phase 2: Unified Data Layer & State Management
Goal: Fix the race conditions in the UI and eliminate the redundant code between AndroidBrowser.tsx and WebConsole.tsx.

1. Introduce a Lightweight Data Fetcher (e.g., TanStack React Query or Zustand): Replace raw useEffect and useState for API calls. This will automatically handle caching, loading states, and background refetching if a WebRTC connection drops and reconnects.
2. Create a Unified StorageAdapter: Instead of AndroidBrowser.tsx calling window.Android.XYZ() and WebConsole.tsx calling transport.fetch(), create a single interface.
┌─ typescript 
│ export const StorageAdapter = {
│   listFiles: async (path) => {
│     if (window.Android) return JSON.parse(window.Android.listFiles(path));
│     return await transport.fetch(`/api/files?path=${path}`).then(r => r.json());
│   }
│ }
└─
3. Safety Strategy: You can incrementally migrate one API call at a time (e.g., start with just the /api/storage endpoint) to the new Adapter pattern to ensure it works on both platforms before migrating file uploads/downloads.

──────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

Phase 3: P2P Network Optimizations (Dynamic MTU)
Goal: Speed up transfers for non-Safari browsers (Chrome/Firefox/Edge) while maintaining the 16KB safety limit for Safari. Note: We just fixed the 29KB truncation issue, so this must be done carefully.

1. Browser Handshake: During the WebRTC signaling phase (MSG_TYPE_START or a new handshake signal), have the web client send its browser identification to the Android node.
2. Dynamic CHUNK_SIZE:
  • If the client is Safari/iOS: Lock CHUNK_SIZE to 16,348 bytes.
  • If the client is Chrome/Firefox: Negotiate CHUNK_SIZE to 65,536 (64KB) or higher.
3. Safety Strategy: The Android app (WebRTCPeer.kt) should default to 16KB. It should only upgrade to 64KB if the browser explicitly sends a "max_mtu": 65536 flag in the control channel handshake. This ensures backward compatibility.

──────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

Phase 4: TURN Server Integration (100% Connectivity)
Goal: Fix the ~15% failure rate caused by Symmetric NATs.

1. Provision a TURN Server: Don’t build this from scratch. Use a managed service like Twilio Network Traversal, Metered.ca, or deploy your own Coturn instance on a small VPS.
2. Dynamic Credentials via Relay: Currently, ICE_SERVERS is hardcoded in useWebRTC.ts. TURN servers require time-limited username/passwords.
  • Update the Relay server (RelayServer.kt) to generate and return fresh TURN credentials when a browser hits the /signal endpoint.
  • Pass these credentials into the RTCPeerConnection configuration.
3. Safety Strategy: Because WebRTC tries ICE candidates sequentially, adding a TURN server does not break STUN. The browser will try local LAN first, then STUN, and only fallback to TURN if the direct connection fails.

──────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

Phase 5: Future Epics (Do this last)
E2E Encryption at Rest: Do not attempt this until Phases 1-4 are rock solid. Encrypting files at rest means standard Android apps (Gallery, VLC) won’t be able to read the files stored by Easy Storage Cloud without decrypting them first. This changes the entire philosophy of the app (“Phone as Source of Truth”). If you pursue this, it should be an optional “Secure Vault” directory, rather than encrypting the entire external drive.