// Test StorageAdapter token propagation with and without apiFetch

let capturedFetchHeaders = null;
let capturedApiFetchHeaders = null;

// Mock global fetch
global.fetch = async (url, options) => {
  capturedFetchHeaders = options?.headers;
  return {
    ok: true,
    json: async () => ([])
  };
};

// Mock apiFetch (representing p2pTransport.fetch)
const mockApiFetch = async (url, options) => {
  capturedApiFetchHeaders = options?.headers || {};
  return {
    ok: true,
    json: async () => ([])
  };
};

// Mock sessionStorage / localStorage
const storageMap = new Map();
global.sessionStorage = {
  getItem: (k) => storageMap.get(k) || null,
  setItem: (k, v) => storageMap.set(k, String(v)),
  removeItem: (k) => storageMap.delete(k)
};
global.localStorage = {
  getItem: (k) => storageMap.get(k) || null,
  setItem: (k, v) => storageMap.set(k, String(v)),
  removeItem: (k) => storageMap.delete(k)
};
global.window = { location: { hash: '' }, dispatchEvent: () => {} };

// Set a session token
sessionStorage.setItem('node_session_token', 'SECRET_SESSION_TOKEN_12345');

// Import StorageAdapter dynamically or simulate functions
import { StorageAdapter, getAuthToken } from '../../ui/src/app/lib/StorageAdapter.ts';

console.log("=== EMPIRICAL STORAGE ADAPTER TOKEN TEST ===");
console.log("getAuthToken():", getAuthToken());

// CASE 1: Standard fetch (apiFetch NOT passed)
capturedFetchHeaders = null;
await StorageAdapter.listFiles('/test', undefined, undefined);
console.log("\nCASE 1: Standard fetch (direct HTTP):");
console.log("Headers sent:", capturedFetchHeaders);

// CASE 2: P2P fetch (apiFetch IS passed)
capturedApiFetchHeaders = null;
await StorageAdapter.listFiles('/test', undefined, mockApiFetch);
console.log("\nCASE 2: P2P fetch (apiFetch passed to listFiles):");
console.log("Headers sent:", capturedApiFetchHeaders);

// CASE 3: P2P deleteItem
capturedApiFetchHeaders = null;
await StorageAdapter.deleteItem({ id: 'file1', path: '/file1' }, mockApiFetch);
console.log("\nCASE 3: P2P deleteItem (apiFetch passed):");
console.log("Headers sent:", capturedApiFetchHeaders);

// CASE 4: P2P renameItem
capturedApiFetchHeaders = null;
await StorageAdapter.renameItem({ id: 'file1', path: '/file1', newName: 'file2' }, mockApiFetch);
console.log("\nCASE 4: P2P renameItem (apiFetch passed):");
console.log("Headers sent:", capturedApiFetchHeaders);
