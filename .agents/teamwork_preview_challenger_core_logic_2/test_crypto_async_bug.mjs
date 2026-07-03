// Test getVaultKey() behavior on page reload when key is stored in sessionStorage

const storageMap = new Map();
global.sessionStorage = {
  getItem: (k) => storageMap.get(k) || null,
  setItem: (k, v) => storageMap.set(k, String(v)),
  removeItem: (k) => storageMap.delete(k)
};

// Mock Web Crypto API
global.window = {
  crypto: {
    subtle: {
      exportKey: async (format, key) => new Uint8Array([1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,27,28,29,30,31,32]).buffer,
      importKey: async (format, keyData, algo, extractable, usages) => ({ name: 'AES-GCM' })
    }
  }
};

import { setVaultKey, getVaultKey, vaultKey } from '../../ui/src/app/lib/crypto.ts';

console.log("=== EMPIRICAL CRYPTO VAULT KEY ASYNC BUG TEST ===");

// Step 1: User sets vault key
const mockKey = { name: 'AES-GCM' };
setVaultKey(mockKey);

// Wait for exportKey promise to resolve and set sessionStorage
await new Promise(r => setTimeout(r, 50));

console.log("SessionStorage vault_raw_key after setVaultKey:", sessionStorage.getItem('vault_raw_key'));

// Step 2: Simulate page reload (reset in-memory vaultKey variable to null, keeping sessionStorage)
// We emulate clearing in-memory vaultKey by passing null or re-initializing module variable
// In browser, reloading page clears memory variable `vaultKey` but keeps `sessionStorage`.
setVaultKey(null); // Wait: setVaultKey(null) removes sessionStorage, so let's set vault_raw_key back manually
sessionStorage.setItem('vault_raw_key', 'AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyA');

console.log("\n--- Page Reload Simulated ---");
console.log("sessionStorage contains key, in-memory vaultKey is null.");

// Call getVaultKey() synchronously immediately after page reload
const retrievedKeySync = getVaultKey();
console.log("Synchronous getVaultKey() result:", retrievedKeySync);

if (retrievedKeySync === null) {
  console.error("CRITICAL FAILURE: getVaultKey() returned null despite vault_raw_key existing in sessionStorage!");
} else {
  console.log("SUCCESS: getVaultKey() returned key!");
}
