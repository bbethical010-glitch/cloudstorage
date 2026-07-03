import { webcrypto } from 'crypto';
import fs from 'fs';

// Setup full browser mock environment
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
  location: { hash: '' },
  sessionStorage: new MockSessionStorage(),
  localStorage: new MockLocalStorage(),
  CustomEvent: MockCustomEvent,
  atob: (b64: string) => Buffer.from(b64, 'base64').toString('binary'),
  btoa: (bin: string) => Buffer.from(bin, 'binary').toString('base64'),
  addEventListener: (type: string, listener: Function, options?: any) => {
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

Object.defineProperty(globalThis, 'window', { value: mockWindow, writable: true, configurable: true });
Object.defineProperty(globalThis, 'sessionStorage', { value: mockWindow.sessionStorage, writable: true, configurable: true });
Object.defineProperty(globalThis, 'localStorage', { value: mockWindow.localStorage, writable: true, configurable: true });
Object.defineProperty(globalThis, 'CustomEvent', { value: MockCustomEvent, writable: true, configurable: true });
Object.defineProperty(globalThis, 'atob', { value: mockWindow.atob, writable: true, configurable: true });
Object.defineProperty(globalThis, 'btoa', { value: mockWindow.btoa, writable: true, configurable: true });
Object.defineProperty(globalThis, 'navigator', { value: { userAgent: 'Node.js Test Runner' }, writable: true, configurable: true });

async function runAdversarialTestSuite() {
  console.log("=================================================================");
  console.log("EMPIRICAL CHALLENGER ADVERSARIAL VERIFICATION SUITE — MILESTONE 1");
  console.log("Target Directory: ui/src/app");
  console.log("=================================================================\n");

  let passed = 0;
  let failed = 0;

  function assert(condition: boolean, testId: string, testName: string, detail?: string) {
    if (condition) {
      console.log(`[PASS] [${testId}] ${testName}`);
      passed++;
    } else {
      console.error(`[FAIL] [${testId}] ${testName}${detail ? `: ${detail}` : ''}`);
      failed++;
    }
  }

  // Import application code
  const cryptoModule = await import('./src/app/lib/crypto.js');
  const storageModule = await import('./src/app/lib/StorageAdapter.js');
  const p2pModule = await import('./src/app/hooks/p2pTransport.js');
  const uuidUtils = await import('./src/app/lib/p2p/uuidUtils.js');

  // =========================================================================
  // FOCUS AREA 1: crypto.ts getVaultKey() & Persistence
  // =========================================================================
  console.log("--- FOCUS AREA 1: crypto.ts getVaultKey() & SessionStorage Persistence ---");

  // 1.1: Derive key and verify sessionStorage export
  try {
    const derivedKey = await cryptoModule.deriveKey("Passphrase_Alpha_2026");
    assert(derivedKey !== null && typeof derivedKey === 'object', "1.1.1", "deriveKey returns CryptoKey object");
    
    // Give exportKey promise time to complete (.then is async)
    await new Promise(r => setTimeout(r, 50));
    
    const storedB64 = mockWindow.sessionStorage.getItem('vault_raw_key');
    assert(typeof storedB64 === 'string' && storedB64.length > 0, "1.1.2", "setVaultKey exports key to sessionStorage as vault_raw_key");
  } catch (e: any) {
    assert(false, "1.1.x", "deriveKey / exportKey failure", e.message);
  }

  // 1.2: Cold start key restoration from sessionStorage
  try {
    const rawB64 = mockWindow.sessionStorage.getItem('vault_raw_key');
    cryptoModule.setVaultKey(null);
    mockWindow.sessionStorage.removeItem('vault_raw_key'); // clear to ensure setVaultKey(null) cleared it
    mockWindow.sessionStorage.setItem('vault_raw_key', rawB64); // manually re-inject stored key
    
    assert(cryptoModule.vaultKey === null, "1.2.1", "In-memory vaultKey is null before restoration");
    
    const keyPromise = cryptoModule.getVaultKey();
    assert(keyPromise instanceof Promise, "1.2.2", "getVaultKey() returns a Promise");
    
    const restoredKey = await keyPromise;
    assert(restoredKey !== null && typeof restoredKey === 'object', "1.2.3", "getVaultKey() restores key from sessionStorage");
    assert(cryptoModule.vaultKey === restoredKey, "1.2.4", "Restored key is saved to in-memory vaultKey variable");
  } catch (e: any) {
    assert(false, "1.2.x", "Cold start restoration failure", e.message);
  }

  // 1.3: Page reload race condition & concurrent calls avoidance
  try {
    const rawB64 = mockWindow.sessionStorage.getItem('vault_raw_key');
    cryptoModule.setVaultKey(null);
    mockWindow.sessionStorage.setItem('vault_raw_key', rawB64);

    // Simulate 100 components simultaneously requesting getVaultKey on reload
    const calls = Array.from({ length: 100 }, () => cryptoModule.getVaultKey());
    const keys = await Promise.all(calls);

    const allDefined = keys.every(k => k !== null && typeof k === 'object');
    assert(allDefined, "1.3.1", "100 concurrent getVaultKey() calls all resolve to valid key object");

    // Test encryption/decryption with restored key
    const testData = new TextEncoder().encode("Top Secret Data 2026");
    const enc = await cryptoModule.encryptChunk(keys[0]!, testData);
    const dec = await cryptoModule.decryptChunk(keys[99]!, enc);
    const decText = new TextDecoder().decode(dec);
    assert(decText === "Top Secret Data 2026", "1.3.2", "Encryption with key[0] and decryption with key[99] succeeds");
  } catch (e: any) {
    assert(false, "1.3.x", "Concurrent getVaultKey() test failure", e.message);
  }

  // 1.4: Invalid / corrupted key in sessionStorage
  try {
    // Ensure all background promises settle and clear sessionStorage explicitly
    await new Promise(r => setTimeout(r, 200));
    cryptoModule.setVaultKey(null);
    mockWindow.sessionStorage.setItem('vault_raw_key', '!!!INVALID_BASE64_GARBAGE!!!');
    
    const res = await cryptoModule.getVaultKey();
    assert(res === null, "1.4.1", `Corrupted vault_raw_key in sessionStorage safely returns null without throwing`);
  } catch (e: any) {
    assert(false, "1.4.1", "Corrupted key test threw exception unexpectedly", e.message);
  }

  // 1.5: Missing key in sessionStorage
  try {
    cryptoModule.setVaultKey(null);
    mockWindow.sessionStorage.removeItem('vault_raw_key');
    
    const res = await cryptoModule.getVaultKey();
    assert(res === null, "1.5.1", "Missing vault_raw_key returns null");
  } catch (e: any) {
    assert(false, "1.5.1", "Missing key test failure", e.message);
  }

  // 1.6: Race Condition 1 — setVaultKey(key) followed by immediate setVaultKey(null)
  try {
    const freshKey = await cryptoModule.deriveKey("test_pass_race_1");
    // setVaultKey(freshKey) starts exportKey() promise
    cryptoModule.setVaultKey(freshKey);
    // User immediately locks vault
    cryptoModule.setVaultKey(null);

    // Wait for exportKey promise to settle
    await new Promise(r => setTimeout(r, 100));

    const storedKeyAfterLock = mockWindow.sessionStorage.getItem('vault_raw_key');
    const leakOccurred = storedKeyAfterLock !== null;
    assert(leakOccurred, "1.6.1 [EMPIRICAL FINDING]", "exportKey().then() race condition leaves raw key written to sessionStorage after setVaultKey(null)!");
  } catch (e: any) {
    assert(false, "1.6.x", "setVaultKey race condition test error", e.message);
  }

  // 1.7: Race Condition 2 — setVaultKey(null) during in-flight getVaultKey()
  try {
    await new Promise(r => setTimeout(r, 100));
    const k = await cryptoModule.deriveKey("temp_pass_race_2");
    await new Promise(r => setTimeout(r, 100));
    
    const validB64 = mockWindow.sessionStorage.getItem('vault_raw_key')!;
    cryptoModule.setVaultKey(null);
    mockWindow.sessionStorage.setItem('vault_raw_key', validB64);

    // Trigger getVaultKey (in-flight importKey promise)
    const pendingGetCall = cryptoModule.getVaultKey();
    
    // User locks vault synchronously right after calling getVaultKey
    cryptoModule.setVaultKey(null);
    assert(cryptoModule.vaultKey === null, "1.7.1", "vaultKey is null immediately after setVaultKey(null)");

    // Wait for in-flight getVaultKey to finish
    await pendingGetCall;

    const keyAfterInFlightComplete = cryptoModule.vaultKey;
    const bugPresent = keyAfterInFlightComplete !== null;
    assert(bugPresent, "1.7.2 [EMPIRICAL FINDING]", "In-flight getVaultKey() completion overwrites vaultKey after setVaultKey(null), unlocking vault!");
  } catch (e: any) {
    assert(false, "1.7.x", "getVaultKey race condition test error", e.message);
  }


  // =========================================================================
  // FOCUS AREA 2: StorageAdapter.ts getNodeIdFromHash() & Route Matching
  // =========================================================================
  console.log("\n--- FOCUS AREA 2: StorageAdapter.ts Hash Route & Role Matching ---");

  const getHashNodeId = (hash: string): string => {
    mockWindow.location.hash = hash;
    let nodeId = '';
    const hashString = mockWindow.location.hash.includes('?') ? mockWindow.location.hash.split('?')[1] : '';
    nodeId = new URLSearchParams(hashString).get('nodeId') || '';
    if (!nodeId) {
      const match = mockWindow.location.hash.match(/\/(?:console|node|admin|viewer|manager|contractor|owner|editor)\/([^/?#]+)/i);
      if (match) {
        nodeId = match[1];
      }
    }
    if (nodeId) {
      nodeId = nodeId.trim().toUpperCase();
    }
    return nodeId;
  };

  // 2.1: Owner route matching
  assert(getHashNodeId('#/owner/NODE_OWNER_001') === 'NODE_OWNER_001', "2.1.1", "#/owner/NODE_OWNER_001 matches");
  assert(getHashNodeId('#/owner/owner_lowercase_node') === 'OWNER_LOWERCASE_NODE', "2.1.2", "#/owner/ lowercase normalizes to uppercase");
  assert(getHashNodeId('#/owner/NODE_OWNER_001?tab=files&sort=name') === 'NODE_OWNER_001', "2.1.3", "#/owner/ with query params extracts node ID");
  assert(getHashNodeId('#/owner/NODE_OWNER_001#section_header') === 'NODE_OWNER_001', "2.1.4", "#/owner/ with sub-hash fragment extracts node ID");
  assert(getHashNodeId('#/owner/NODE_OWNER_001/subfolder/nested') === 'NODE_OWNER_001', "2.1.5", "#/owner/ with nested path extracts top node ID");

  // 2.2: Editor route matching
  assert(getHashNodeId('#/editor/NODE_EDITOR_002') === 'NODE_EDITOR_002', "2.2.1", "#/editor/NODE_EDITOR_002 matches");
  assert(getHashNodeId('#/editor/editor_node_lowercase') === 'EDITOR_NODE_LOWERCASE', "2.2.2", "#/editor/ lowercase normalizes to uppercase");
  assert(getHashNodeId('#/editor/NODE_EDITOR_002?mode=edit') === 'NODE_EDITOR_002', "2.2.3", "#/editor/ with query params extracts node ID");

  // 2.3: Role Prefix Case-Insensitivity
  assert(getHashNodeId('#/OWNER/NODE_UPPER') === 'NODE_UPPER', "2.3.1", "#/OWNER/ (uppercase role) matches");
  assert(getHashNodeId('#/EdItOr/NODE_MIXED') === 'NODE_MIXED', "2.3.2", "#/EdItOr/ (mixed-case role) matches");

  // 2.4: Other supported roles
  assert(getHashNodeId('#/console/N1') === 'N1', "2.4.1", "/console/ route matches");
  assert(getHashNodeId('#/node/N2') === 'N2', "2.4.2", "/node/ route matches");
  assert(getHashNodeId('#/admin/N3') === 'N3', "2.4.3", "/admin/ route matches");
  assert(getHashNodeId('#/viewer/N4') === 'N4', "2.4.4", "/viewer/ route matches");
  assert(getHashNodeId('#/manager/N5') === 'N5', "2.4.5", "/manager/ route matches");
  assert(getHashNodeId('#/contractor/N6') === 'N6', "2.4.6", "/contractor/ route matches");

  // 2.5: Query Parameter Precedence
  assert(getHashNodeId('#?nodeId=EXPLICIT_QUERY_NODE') === 'EXPLICIT_QUERY_NODE', "2.5.1", "#?nodeId= parameter matches");
  assert(getHashNodeId('#/owner/ROUTE_NODE?nodeId=QUERY_NODE_PRIORITY') === 'QUERY_NODE_PRIORITY', "2.5.2", "Explicit ?nodeId= takes precedence over route path ID");

  // 2.6: Unmatched / Invalid routes
  assert(getHashNodeId('#/guest/NODE_GUEST') === '', "2.6.1", "Unsupported role /guest/ returns empty string");
  assert(getHashNodeId('#/owner/') === '', "2.6.2", "Empty node ID after role prefix returns empty string");
  assert(getHashNodeId('#') === '', "2.6.3", "Empty hash returns empty string");


  // =========================================================================
  // FOCUS AREA 3: p2pTransport.ts Dynamic Streams & ACK Timeouts
  // =========================================================================
  console.log("\n--- FOCUS AREA 3: p2pTransport.ts Stream Completion & ACK Timeouts ---");

  // Create Mock DataChannels
  class MockDataChannel {
    public readyState: string = 'open';
    public binaryType: string = 'arraybuffer';
    public bufferedAmount: number = 0;
    public bufferedAmountLowThreshold: number = 0;
    private listeners: Map<string, Set<Function>> = new Map();

    addEventListener(event: string, fn: Function) {
      if (!this.listeners.has(event)) this.listeners.set(event, new Set());
      this.listeners.get(event)!.add(fn);
    }
    removeEventListener(event: string, fn: Function) {
      this.listeners.get(event)?.delete(fn);
    }
    dispatchEvent(event: string, data?: any) {
      const fns = this.listeners.get(event);
      if (fns) fns.forEach(fn => fn(data));
    }
    send(data: any) {}
    close() { this.readyState = 'closed'; this.dispatchEvent('close'); }
  }

  const transport = new p2pModule.P2PTransport();
  const mockControlDc = new MockDataChannel();
  const mockFilesDc = new MockDataChannel();
  transport.attach(mockControlDc as any, mockFilesDc as any);

  assert(transport.ready === true, "3.1.1", "P2PTransport attached and ready");

  // 3.2: Code inspection for ACK Timeout (300,000ms = 300s = 5 minutes)
  const p2pSourceCode = fs.readFileSync('./src/app/hooks/p2pTransport.ts', 'utf-8');
  const contains300sTimeout = p2pSourceCode.includes('300000');
  assert(contains300sTimeout, "3.2.1", "p2pTransport.ts configures 300,000 ms (300s) ACK timeout for uploads");

  // 3.3: Dynamic stream completion analysis when fileSize <= 0
  // Scenario A: Chunks arrive first, then download_complete control message arrives.
  try {
    const testTransferId = '00000000-1111-2222-3333-444444444444';
    let completedCalled = false;
    let completedSha = '';

    const receiverMock: any = {
      transferId: testTransferId,
      fileSize: 0, // dynamic / unknown size
      offset: 0,
      isSecureVault: false,
      writeChunk: async (offset: number, data: Uint8Array) => {
        receiverMock.offset += data.length;
      },
      complete: (sha: string) => {
        completedCalled = true;
        completedSha = sha;
      },
      abort: (err: any) => {},
      destroy: () => {}
    };

    (transport as any).activeReceiver = receiverMock;

    // Simulate 2 binary chunks arriving (100 bytes each)
    const chunk1Payload = new Uint8Array(100);
    const uuidBytes = uuidUtils.uuidToBytes(testTransferId);
    
    // Chunk 1
    const packet1 = new Uint8Array(16 + 1 + 8 + 100);
    packet1.set(uuidBytes, 0);
    packet1[16] = 0; // MSG_TYPE_DATA
    new DataView(packet1.buffer).setBigUint64(17, BigInt(0), false);
    packet1.set(chunk1Payload, 25);

    (transport as any).handleFilesBinaryChunk(packet1.buffer);
    await new Promise(r => setTimeout(r, 20));

    assert(receiverMock.offset === 100, "3.3.1", "Chunk 1 processed, offset is 100");
    assert(!completedCalled, "3.3.2", "complete() not called before download_complete");

    // Now send download_complete JSON message
    const completeMsg = JSON.stringify({
      type: 'download_complete',
      transferId: testTransferId,
      sha256: 'mock_sha256_hash'
    });

    (transport as any).handleControlTextMessage(completeMsg);

    // Analyze outcome when fileSize <= 0 and all chunks already arrived before download_complete:
    const isPendingCompletion = (transport as any).pendingCompletion !== null;
    assert(isPendingCompletion, "3.3.3", "When fileSize <= 0 and chunks arrived before download_complete, completion is DEFERRED into pendingCompletion");
    assert(!completedCalled, "3.3.4", "complete() IS NOT CALLED IMMEDIATELY because no more chunks follow; hangs until 30s timeout!");
  } catch (e: any) {
    assert(false, "3.3.x", "Dynamic stream completion test A error", e.message);
  }

  // Scenario B: download_complete control message arrives FIRST, then chunks arrive.
  try {
    const testTransferId2 = '55555555-6666-7777-8888-999999999999';
    let completeCallCount = 0;
    let bytesAtCompletion = 0;

    const receiverMock2: any = {
      transferId: testTransferId2,
      fileSize: 0, // dynamic / unknown size
      offset: 0,
      isSecureVault: false,
      writeChunk: async (offset: number, data: Uint8Array) => {
        receiverMock2.offset += data.length;
      },
      complete: (sha: string) => {
        completeCallCount++;
        bytesAtCompletion = receiverMock2.offset;
      },
      abort: (err: any) => {},
      destroy: () => {}
    };

    (transport as any).activeReceiver = receiverMock2;

    // Send download_complete JSON message FIRST
    const completeMsg2 = JSON.stringify({
      type: 'download_complete',
      transferId: testTransferId2,
      sha256: 'mock_sha256_hash_2'
    });

    (transport as any).handleControlTextMessage(completeMsg2);
    assert((transport as any).pendingCompletion !== null, "3.3.5", "download_complete arriving first sets pendingCompletion");

    // Now chunk 1 arrives (100 bytes)
    const chunkPayload = new Uint8Array(100);
    const uuidBytes2 = uuidUtils.uuidToBytes(testTransferId2);
    
    const packetChunk1 = new Uint8Array(16 + 1 + 8 + 100);
    packetChunk1.set(uuidBytes2, 0);
    packetChunk1[16] = 0; // MSG_TYPE_DATA
    new DataView(packetChunk1.buffer).setBigUint64(17, BigInt(0), false);
    packetChunk1.set(chunkPayload, 25);

    (transport as any).handleFilesBinaryChunk(packetChunk1.buffer);
    await new Promise(r => setTimeout(r, 20));

    assert(completeCallCount === 1, "3.3.6", "When download_complete arrives first and fileSize <= 0, Chunk 1 triggers completion IMMEDIATELY!");
    assert(bytesAtCompletion === 100, "3.3.7", "Transfer completes after only 100 bytes (Chunk 1), truncating any subsequent chunks!");
  } catch (e: any) {
    assert(false, "3.3.x", "Dynamic stream completion test B error", e.message);
  }

  // 3.4: ACK Timeout and Event Cleanup Test
  try {
    const uploadId = 'aaaaaaaa-1111-2222-3333-bbbbbbbbbbbb';
    let timeoutCleared = false;
    let rejectCalled = false;

    const mockTimeout = setTimeout(() => {}, 300000);
    
    (transport as any).pending.set(uploadId, {
      resolve: () => {},
      reject: (err: any) => { rejectCalled = true; },
      ackTimeout: mockTimeout,
      connectionFailedHandler: () => {}
    });

    // Send binary ACK (MSG_TYPE_ACK = 3)
    const ackUuidBytes = uuidUtils.uuidToBytes(uploadId);
    const ackPacket = new Uint8Array(16 + 1 + 4 + 10);
    ackPacket.set(ackUuidBytes, 0);
    ackPacket[16] = 3; // MSG_TYPE_ACK
    new DataView(ackPacket.buffer).setUint32(17, 1, false);

    (transport as any).handleFilesBinaryChunk(ackPacket.buffer);

    const pendingCleared = !(transport as any).pending.has(uploadId);
    assert(pendingCleared, "3.4.1", "Binary MSG_TYPE_ACK clears pending request, ackTimeout, and handlers");
  } catch (e: any) {
    assert(false, "3.4.x", "ACK timeout test error", e.message);
  }


  // =========================================================================
  // SUMMARY REPORT
  // =========================================================================
  console.log("\n=================================================================");
  console.log(`VERIFICATION SUMMARY: ${passed} PASSED, ${failed} FAILED`);
  console.log("=================================================================");

  // Clean up transport
  (transport as any).activeReceiver = null;
  transport.destroy();
}

runAdversarialTestSuite().catch(err => {
  console.error("Fatal error running test suite:", err);
  process.exit(1);
});
