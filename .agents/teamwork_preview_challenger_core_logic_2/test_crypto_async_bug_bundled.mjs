// src/app/lib/crypto.ts
var vaultKey = null;
function setVaultKey(key) {
  vaultKey = key;
  if (key) {
    window.crypto.subtle.exportKey("raw", key).then((rawBuffer) => {
      const b64 = bytesToBase64Url(new Uint8Array(rawBuffer));
      sessionStorage.setItem("vault_raw_key", b64);
    }).catch(() => {
    });
  } else {
    sessionStorage.removeItem("vault_raw_key");
  }
}
function getVaultKey() {
  if (vaultKey) return vaultKey;
  const storedB64 = sessionStorage.getItem("vault_raw_key");
  if (storedB64) {
    try {
      const rawBytes = base64UrlToBytes(storedB64);
      window.crypto.subtle.importKey(
        "raw",
        rawBytes,
        { name: "AES-GCM", length: 256 },
        true,
        ["encrypt", "decrypt"]
      ).then((importedKey) => {
        vaultKey = importedKey;
      }).catch(() => {
      });
    } catch (e) {
    }
  }
  return vaultKey;
}
function bytesToBase64Url(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.byteLength; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}
function base64UrlToBytes(base64) {
  base64 = base64.replace(/-/g, "+").replace(/_/g, "/");
  while (base64.length % 4) {
    base64 += "=";
  }
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

// ../.agents/teamwork_preview_challenger_core_logic_2/test_crypto_async_bug.mjs
var storageMap = /* @__PURE__ */ new Map();
global.sessionStorage = {
  getItem: (k) => storageMap.get(k) || null,
  setItem: (k, v) => storageMap.set(k, String(v)),
  removeItem: (k) => storageMap.delete(k)
};
global.window = {
  crypto: {
    subtle: {
      exportKey: async (format, key) => new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32]).buffer,
      importKey: async (format, keyData, algo, extractable, usages) => ({ name: "AES-GCM" })
    }
  }
};
console.log("=== EMPIRICAL CRYPTO VAULT KEY ASYNC BUG TEST ===");
var mockKey = { name: "AES-GCM" };
setVaultKey(mockKey);
await new Promise((r) => setTimeout(r, 50));
console.log("SessionStorage vault_raw_key after setVaultKey:", sessionStorage.getItem("vault_raw_key"));
setVaultKey(null);
sessionStorage.setItem("vault_raw_key", "AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyA");
console.log("\n--- Page Reload Simulated ---");
console.log("sessionStorage contains key, in-memory vaultKey is null.");
var retrievedKeySync = getVaultKey();
console.log("Synchronous getVaultKey() result:", retrievedKeySync);
if (retrievedKeySync === null) {
  console.error("CRITICAL FAILURE: getVaultKey() returned null despite vault_raw_key existing in sessionStorage!");
} else {
  console.log("SUCCESS: getVaultKey() returned key!");
}
