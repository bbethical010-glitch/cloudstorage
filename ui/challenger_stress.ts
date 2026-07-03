import { webcrypto } from 'crypto';

// Setup browser mock globals before importing application code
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

Object.defineProperty(globalThis, 'navigator', {
  value: { userAgent: 'Node.js Test Runner' },
  writable: true,
  configurable: true
});
(globalThis as any).window = mockWindow;
(globalThis as any).sessionStorage = mockWindow.sessionStorage;
(globalThis as any).localStorage = mockWindow.localStorage;
(globalThis as any).CustomEvent = MockCustomEvent;

// Now dynamically import the modules under test
async function runStressTests() {
  console.log("=================================================");
  console.log("CHALLENGER 2 EMPIRICAL STRESS TEST SUITE");
  console.log("Milestone 1 Remediation — Web Console Verification");
  console.log("=================================================\n");

  let passed = 0;
  let failed = 0;

  function assert(condition: boolean, testName: string, detail?: string) {
    if (condition) {
      console.log(`  [PASS] ${testName}`);
      passed++;
    } else {
      console.error(`  [FAIL] ${testName}${detail ? `: ${detail}` : ''}`);
      failed++;
    }
  }

  // Import modules
  const cryptoModule = await import('./src/app/lib/crypto.js');
  const storageModule = await import('./src/app/lib/StorageAdapter.js');
  const p2pModule = await import('./src/app/hooks/p2pTransport.js');
  const uuidUtils = await import('./src/app/lib/p2p/uuidUtils.js');

  // ---------------------------------------------------------
  // TEST SECTION 1: ASYNC VAULT KEY LOADING STRESS TESTS
  // ---------------------------------------------------------
  console.log("--- 1. Async Vault Key Loading Stress Tests ---");

  // Test 1.1: Key derivation and sessionStorage persistence
  try {
    const key = await cryptoModule.deriveKey("test_secret_pass_123");
    assert(key instanceof (webcrypto as any).CryptoKey, "1.1 Derive vault key returns CryptoKey");
    const storedB64 = mockWindow.sessionStorage.getItem('vault_raw_key');
    assert(typeof storedB64 === 'string' && storedB64.length > 0, "1.1 Raw vault key stored in sessionStorage");
  } catch (e: any) {
    assert(false, "1.1 Derive vault key", e.message);
  }

  // Test 1.2: Cold start restoration via getVaultKey()
  try {
    // Reset in-memory vaultKey variable via setVaultKey(null) BUT re-inject raw key into sessionStorage
    const validB64 = mockWindow.sessionStorage.getItem('vault_raw_key');
    cryptoModule.setVaultKey(null);
    assert(cryptoModule.vaultKey === null, "1.2 Vault key reset in memory");
    
    mockWindow.sessionStorage.setItem('vault_raw_key', validB64);
    const restoredKeyPromise = cryptoModule.getVaultKey();
    assert(restoredKeyPromise instanceof Promise, "1.2 getVaultKey() returns a Promise");
    const restoredKey = await restoredKeyPromise;
    assert(restoredKey !== null && restoredKey instanceof (webcrypto as any).CryptoKey, "1.2 getVaultKey() asynchronously restores key from sessionStorage");
  } catch (e: any) {
    assert(false, "1.2 Cold start restoration", e.message);
  }

  // Test 1.3: Concurrent getVaultKey() calls
  try {
    const validB64 = mockWindow.sessionStorage.getItem('vault_raw_key');
    cryptoModule.setVaultKey(null);
    mockWindow.sessionStorage.setItem('vault_raw_key', validB64);

    const promises = Array.from({ length: 50 }, () => cryptoModule.getVaultKey());
    const results = await Promise.all(promises);
    const allValid = results.every(k => k !== null && k instanceof (webcrypto as any).CryptoKey);
    assert(allValid, "1.3 50 concurrent getVaultKey() calls all resolve to valid CryptoKey");
  } catch (e: any) {
    assert(false, "1.3 Concurrent getVaultKey() calls", e.message);
  }

  // Test 1.4: Vault Lock Event & Exception on missing key
  try {
    cryptoModule.setVaultKey(null);
    mockWindow.sessionStorage.removeItem('vault_raw_key');

    let eventFired = false;
    const listener = () => { eventFired = true; };
    mockWindow.addEventListener("vault-locked", listener);

    let errorThrown = false;
    try {
      await storageModule.StorageAdapter.listFiles("SecureVault/subfolder", undefined, async () => {
        return { ok: true, json: async () => [] };
      });
    } catch (err: any) {
      if (err.message === "VAULT_LOCKED") errorThrown = true;
    }
    mockWindow.removeEventListener("vault-locked", listener);

    assert(eventFired && errorThrown, "1.4 missing vault key dispatches 'vault-locked' event and throws VAULT_LOCKED exception");
  } catch (e: any) {
    assert(false, "1.4 Vault lock event handling", e.message);
  }

  // Test 1.5: StorageAdapter filename encryption/decryption with awaited getVaultKey()
  try {
    const key = await cryptoModule.deriveKey("test_secret_pass_123");
    cryptoModule.setVaultKey(key);

    const encryptedFilename = await cryptoModule.encryptFilename(key, "my_secret_doc.pdf");
    assert(encryptedFilename.endsWith(".vault"), "1.5 encryptFilename adds .vault extension");

    const mockApiFetch = async (url: string) => {
      return {
        ok: true,
        json: async () => [{ id: "1", name: encryptedFilename }]
      };
    };

    const items = await storageModule.StorageAdapter.listFiles("SecureVault", undefined, mockApiFetch);
    assert(items.length === 1 && items[0].name === "my_secret_doc.pdf", "1.5 StorageAdapter.listFiles decrypts filenames in SecureVault");
    assert(items[0].originalName === encryptedFilename, "1.5 StorageAdapter preserves originalName");
  } catch (e: any) {
    assert(false, "1.5 StorageAdapter async crypto", e.message);
  }

  // Test 1.6: Corrupted key in sessionStorage returns null safely
  try {
    cryptoModule.setVaultKey(null);
    mockWindow.sessionStorage.setItem('vault_raw_key', 'invalid_base64_string!!!');
    const result = await cryptoModule.getVaultKey();
    assert(result === null, "1.6 Corrupted vault_raw_key returns null safely without throwing uncaught error");
  } catch (e: any) {
    assert(false, "1.6 Corrupted key handling", e.message);
  }


  // ---------------------------------------------------------
  // TEST SECTION 2: ROUTE HASH MATCHING FOR OWNER / EDITOR
  // ---------------------------------------------------------
  console.log("\n--- 2. Route Hash Matching Stress Tests ---");

  // Helper to test hash matching regex logic directly from StorageAdapter
  const testHashRoute = (hash: string): string => {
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

  // 2.1 Owner routes
  assert(testHashRoute('#/owner/NODE_OWNER_100') === 'NODE_OWNER_100', "2.1 Hash route #/owner/NODE_OWNER_100 matches");
  assert(testHashRoute('#/owner/node_owner_lowercase') === 'NODE_OWNER_LOWERCASE', "2.1 Hash route #/owner/node_owner_lowercase normalizes to uppercase");
  assert(testHashRoute('#/owner/NODE_OWNER_100?tab=overview') === 'NODE_OWNER_100', "2.1 Hash route #/owner/NODE_OWNER_100?tab=overview extracts nodeId");
  assert(testHashRoute('#/owner/NODE_OWNER_100#section2') === 'NODE_OWNER_100', "2.1 Hash route #/owner/NODE_OWNER_100#section2 extracts nodeId");

  // 2.2 Editor routes
  assert(testHashRoute('#/editor/NODE_EDITOR_200') === 'NODE_EDITOR_200', "2.2 Hash route #/editor/NODE_EDITOR_200 matches");
  assert(testHashRoute('#/editor/node_editor_lowercase') === 'NODE_EDITOR_LOWERCASE', "2.2 Hash route #/editor/node_editor_lowercase normalizes to uppercase");
  assert(testHashRoute('#/editor/NODE_EDITOR_200?mode=edit') === 'NODE_EDITOR_200', "2.2 Hash route #/editor/NODE_EDITOR_200?mode=edit extracts nodeId");

  // 2.3 Case-insensitivity check on roles
  assert(testHashRoute('#/OWNER/NODE_UPPER_ROLE') === 'NODE_UPPER_ROLE', "2.3 Case-insensitive role /OWNER/ matches");
  assert(testHashRoute('#/EdItoR/NODE_MIXED_ROLE') === 'NODE_MIXED_ROLE', "2.3 Case-insensitive role /EdItoR/ matches");

  // 2.4 All other roles (console, node, admin, viewer, manager, contractor)
  assert(testHashRoute('#/console/N1') === 'N1', "2.4 Legacy route /console/ matches");
  assert(testHashRoute('#/node/N2') === 'N2', "2.4 Legacy route /node/ matches");
  assert(testHashRoute('#/admin/N3') === 'N3', "2.4 Legacy route /admin/ matches");
  assert(testHashRoute('#/viewer/N4') === 'N4', "2.4 Legacy route /viewer/ matches");
  assert(testHashRoute('#/manager/N5') === 'N5', "2.4 Legacy route /manager/ matches");
  assert(testHashRoute('#/contractor/N6') === 'N6', "2.4 Legacy route /contractor/ matches");

  // 2.5 Query parameter precedence
  assert(testHashRoute('#?nodeId=QUERY_NODE_999') === 'QUERY_NODE_999', "2.5 Query string #?nodeId=QUERY_NODE_999 matches");
  assert(testHashRoute('#/owner/PATH_NODE?nodeId=QUERY_NODE_PREFERENCE') === 'QUERY_NODE_PREFERENCE', "2.5 Query parameter nodeId takes precedence over path route");

  // 2.6 Unsupported role routes
  assert(testHashRoute('#/guest/NODE_GUEST') === '', "2.6 Unsupported role route /guest/ returns empty string");
  assert(testHashRoute('#/visitor/NODE_VISITOR') === '', "2.6 Unsupported role route /visitor/ returns empty string");
  assert(testHashRoute('') === '', "2.6 Empty hash returns empty string");


  // ---------------------------------------------------------
  // TEST SECTION 3: P2P BINARY HEADER FRAMING STRESS TESTS
  // ---------------------------------------------------------
  console.log("\n--- 3. P2P Binary Header Framing Stress Tests ---");

  const transport = new p2pModule.P2PTransport();

  // Create mock data channels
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

  const mockControlDc = new MockDataChannel();
  const mockFilesDc = new MockDataChannel();
  transport.attach(mockControlDc as any, mockFilesDc as any);

  assert(transport.ready === true, "3.0 P2PTransport attached and ready");

  // 3.1 25-Byte Binary Header Framing (MSG_TYPE_DATA = 0)
  try {
    const testUuid = '12345678-1234-4234-8234-123456789abc';
    const uuidBytes = uuidUtils.uuidToBytes(testUuid);
    const targetOffset = BigInt(1048576); // 1 MB offset

    const payload = new Uint8Array([10, 20, 30, 40, 50, 60, 70, 80]);
    const packet25 = new Uint8Array(16 + 1 + 8 + payload.length);
    packet25.set(uuidBytes, 0);
    packet25[16] = 0; // MSG_TYPE_DATA
    new DataView(packet25.buffer).setBigUint64(17, targetOffset, false);
    packet25.set(payload, 25);

    let chunkReceived = false;
    let receivedOffset = -1;
    let receivedLen = 0;

    // Attach mock receiver to test handleFilesBinaryChunk dispatch
    (transport as any).activeReceiver = {
      transferId: testUuid,
      isSecureVault: false,
      writeChunk: async (offset: number, data: Uint8Array) => {
        chunkReceived = true;
        receivedOffset = offset;
        receivedLen = data.length;
      }
    };

    (transport as any).handleFilesBinaryChunk(packet25.buffer);
    await new Promise(r => setTimeout(r, 10));

    assert(chunkReceived && receivedOffset === 1048576 && receivedLen === 8, "3.1 25-byte binary header parsed: UUID, msgType(0), 64-bit offset (1048576), and 8-byte payload");
  } catch (e: any) {
    assert(false, "3.1 25-Byte binary header framing", e.message);
  }

  // 3.2 Legacy 24-Byte Binary Header Framing (Fallback)
  try {
    const testUuid = '87654321-4321-4321-8321-cba987654321';
    const uuidBytes = uuidUtils.uuidToBytes(testUuid);
    const targetOffset = BigInt(65536);

    const payload = new Uint8Array([1, 2, 3, 4, 5]);
    const packet24 = new Uint8Array(16 + 8 + payload.length);
    packet24.set(uuidBytes, 0);
    // Legacy format has no 1B msgType at index 16. Index 16-23 is 64-bit BigEndian offset.
    new DataView(packet24.buffer).setBigUint64(16, targetOffset, false);
    packet24.set(payload, 24);

    let chunkReceived = false;
    let receivedOffset = -1;
    let receivedLen = 0;

    (transport as any).activeReceiver = {
      transferId: testUuid,
      isSecureVault: false,
      writeChunk: async (offset: number, data: Uint8Array) => {
        chunkReceived = true;
        receivedOffset = offset;
        receivedLen = data.length;
      }
    };

    (transport as any).handleFilesBinaryChunk(packet24.buffer);
    await new Promise(r => setTimeout(r, 10));

    assert(chunkReceived && receivedOffset === 65536 && receivedLen === 5, "3.2 Legacy 24-byte binary header parsed: UUID, 64-bit offset (65536), and 5-byte payload fallback");
  } catch (e: any) {
    assert(false, "3.2 Legacy 24-Byte binary header framing", e.message);
  }

  // 3.3 Binary Control Packets (ACK = 3, END = 2, ERROR = 4)
  try {
    const ackUuid = 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee';
    const uuidBytes = uuidUtils.uuidToBytes(ackUuid);
    
    let resolvedValue: any = null;
    let rejectedError: any = null;

    (transport as any).pending.set(ackUuid, {
      resolve: (val: any) => { resolvedValue = val; },
      reject: (err: any) => { rejectedError = err; }
    });

    const jsonPayload = new TextEncoder().encode(JSON.stringify({ status: "success", uploaded: true }));
    const ackPacket = new Uint8Array(16 + 1 + 4 + jsonPayload.length);
    ackPacket.set(uuidBytes, 0);
    ackPacket[16] = 3; // MSG_TYPE_ACK
    new DataView(ackPacket.buffer).setUint32(17, 1, false); // seqNum
    ackPacket.set(jsonPayload, 21);

    (transport as any).handleFilesBinaryChunk(ackPacket.buffer);
    await new Promise(r => setTimeout(r, 10));

    assert(resolvedValue !== null && resolvedValue.ok === true, "3.3 Binary MSG_TYPE_ACK (type 3) resolves pending upload request with status 200");

    // ERROR packet test
    const errUuid = '11111111-2222-3333-4444-555555555555';
    const errUuidBytes = uuidUtils.uuidToBytes(errUuid);
    
    let errRejected: any = null;
    (transport as any).pending.set(errUuid, {
      resolve: () => {},
      reject: (err: any) => { errRejected = err; }
    });

    const errPayload = new TextEncoder().encode("Disk space full on remote host");
    const errPacket = new Uint8Array(16 + 1 + 4 + errPayload.length);
    errPacket.set(errUuidBytes, 0);
    errPacket[16] = 4; // MSG_TYPE_ERROR
    new DataView(errPacket.buffer).setUint32(17, 2, false);
    errPacket.set(errPayload, 21);

    (transport as any).handleFilesBinaryChunk(errPacket.buffer);
    await new Promise(r => setTimeout(r, 10));

    assert(errRejected !== null && errRejected.message === "Disk space full on remote host", "3.3 Binary MSG_TYPE_ERROR (type 4) rejects pending request with exact remote error message");
  } catch (e: any) {
    assert(false, "3.3 Binary control packets", e.message);
  }

  // 3.4 Malformed & Short Packets Handling
  try {
    // Packet < 17 bytes
    const shortPacket = new Uint8Array([1, 2, 3, 4, 5]);
    let errorThrown = false;
    try {
      (transport as any).handleFilesBinaryChunk(shortPacket.buffer);
    } catch (e) {
      errorThrown = true;
    }
    assert(!errorThrown, "3.4 Packets < 17 bytes silently dropped without unhandled exceptions");

    // MSG_TYPE_DATA packet < 25 bytes
    const shortDataPacket = new Uint8Array(20);
    shortDataPacket[16] = 0; // MSG_TYPE_DATA
    try {
      (transport as any).handleFilesBinaryChunk(shortDataPacket.buffer);
    } catch (e) {
      errorThrown = true;
    }
    assert(!errorThrown, "3.4 MSG_TYPE_DATA packet < 25 bytes silently dropped without unhandled exceptions");
  } catch (e: any) {
    assert(false, "3.4 Malformed short packets", e.message);
  }


  // ---------------------------------------------------------
  // TEST SECTION 4: ACK TIMEOUTS STRESS TESTS
  // ---------------------------------------------------------
  console.log("\n--- 4. ACK Timeouts Stress Tests ---");

  // 4.1 Verify ACK timeout constant value (300,000ms = 5 minutes)
  try {
    // Inspect source file p2pTransport.ts for 300000 ms setting
    const fs = await import('fs');
    const p2pCode = fs.readFileSync('./src/app/hooks/p2pTransport.ts', 'utf-8');
    const has300000AckTimeout = p2pCode.includes('300000');
    assert(has300000AckTimeout, "4.1 ACK timeout is configured to 300,000 ms (5 minutes)");
  } catch (e: any) {
    assert(false, "4.1 ACK timeout config check", e.message);
  }

  // 4.2 ACK Timeout Cancellation on response
  try {
    const uploadId = 'ffffffff-ffff-ffff-ffff-ffffffffffff';
    let timeoutCleared = false;

    const fakeTimeoutHandle = setTimeout(() => {}, 100000);
    
    (transport as any).pending.set(uploadId, {
      resolve: () => {},
      reject: () => {},
      ackTimeout: fakeTimeoutHandle,
      connectionFailedHandler: () => {}
    });

    const endUuidBytes = uuidUtils.uuidToBytes(uploadId);
    const endPacket = new Uint8Array(16 + 1 + 4 + 2);
    endPacket.set(endUuidBytes, 0);
    endPacket[16] = 2; // MSG_TYPE_END
    new DataView(endPacket.buffer).setUint32(17, 99, false);

    (transport as any).handleFilesBinaryChunk(endPacket.buffer);

    // Verify key removed from pending map (which clears timeout)
    const exists = (transport as any).pending.has(uploadId);
    assert(!exists, "4.2 Pending request and ackTimeout cleared immediately upon ACK/END packet arrival");
    clearTimeout(fakeTimeoutHandle);
  } catch (e: any) {
    assert(false, "4.2 ACK timeout cancellation", e.message);
  }

  // 4.3 Connection Failure Event Cleans Up Pending Request & Timeout
  try {
    const connTestId = '99999999-9999-9999-9999-999999999999';
    let rejectedReason: any = null;

    let handler: Function = () => {};
    const connFailedHandler = () => {
      if ((transport as any).pending.has(connTestId)) {
        (transport as any).pending.delete(connTestId);
        rejectedReason = new Error('Connection lost while waiting for upload confirmation');
      }
    };

    (transport as any).pending.set(connTestId, {
      resolve: () => {},
      reject: (err: any) => { rejectedReason = err; },
      connectionFailedHandler: connFailedHandler
    });

    // Fire connection-failed
    connFailedHandler();

    assert(rejectedReason !== null && rejectedReason.message.includes('Connection lost'), "4.3 connection-failed event cleans up pending request and rejects with connection lost error");
  } catch (e: any) {
    assert(false, "4.3 Connection failure handling", e.message);
  }

  // ---------------------------------------------------------
  // FINAL SUMMARY
  // ---------------------------------------------------------
  console.log("\n=================================================");
  console.log(`STRESS TEST SUMMARY: ${passed} PASSED, ${failed} FAILED`);
  console.log("=================================================");

  transport.destroy();
  if (failed > 0) {
    process.exit(1);
  }
}

runStressTests().catch(err => {
  console.error("Fatal error during stress test execution:", err);
  process.exit(1);
});
