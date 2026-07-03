// src/app/lib/crypto.ts
var vaultKey = null;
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
async function encryptChunk(key, data) {
  const iv = window.crypto.getRandomValues(new Uint8Array(12));
  const encrypted = await window.crypto.subtle.encrypt(
    { name: "AES-GCM", iv },
    key,
    data
  );
  const encryptedChunk = new Uint8Array(iv.length + encrypted.byteLength);
  encryptedChunk.set(iv, 0);
  encryptedChunk.set(new Uint8Array(encrypted), iv.length);
  return encryptedChunk;
}
async function decryptChunk(key, data) {
  if (data.length < 12) {
    throw new Error("Invalid encrypted chunk: too short");
  }
  const iv = data.slice(0, 12);
  const encryptedPayload = data.slice(12);
  const decrypted = await window.crypto.subtle.decrypt(
    { name: "AES-GCM", iv },
    key,
    encryptedPayload
  );
  return new Uint8Array(decrypted);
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
async function encryptFilename(key, filename) {
  const enc = new TextEncoder();
  const encrypted = await encryptChunk(key, enc.encode(filename));
  return bytesToBase64Url(encrypted) + ".vault";
}
async function decryptFilename(key, encryptedFilename) {
  if (!encryptedFilename.endsWith(".vault")) return encryptedFilename;
  const base64 = encryptedFilename.slice(0, -6);
  const encrypted = base64UrlToBytes(base64);
  const decrypted = await decryptChunk(key, encrypted);
  const dec = new TextDecoder();
  return dec.decode(decrypted);
}

// src/app/lib/StorageAdapter.ts
function getAuthToken() {
  return sessionStorage.getItem("node_session_token") || localStorage.getItem("cloud_storage_token") || localStorage.getItem("cloud_storage_android_token") || "";
}
function buildFilesUrl(path) {
  const normalizedPath = path?.trim() || "/";
  const params = new URLSearchParams();
  if (normalizedPath !== "/" && normalizedPath !== "") {
    params.set("path", normalizedPath);
  }
  const query = params.toString();
  return query ? `/api/files?${query}` : `/api/files`;
}
var StorageAdapter = {
  listFiles: async (path, activeTab, apiFetch) => {
    const endpoint = activeTab === "Trash" ? "/api/trash" : buildFilesUrl(path);
    const getNodeIdFromHash = () => {
      let nodeId = "";
      const hashString = window.location.hash.includes("?") ? window.location.hash.split("?")[1] : "";
      nodeId = new URLSearchParams(hashString).get("nodeId") || "";
      if (!nodeId) {
        const match = window.location.hash.match(/\/(?:console|node|admin|viewer|manager|contractor)\/([^/?#]+)/);
        if (match) {
          nodeId = match[1];
        }
      }
      if (nodeId) {
        nodeId = nodeId.trim().toUpperCase();
      }
      return nodeId;
    };
    console.log("[DIAGNOSTIC_LOG]", {
      message: "Before every /api/files request",
      path,
      endpoint,
      nodeId: getNodeIdFromHash(),
      token: getAuthToken(),
      currentFolder: path
    });
    let items = [];
    if (apiFetch) {
      const res = await apiFetch(endpoint);
      if (!res.ok) throw new Error("Failed to fetch files");
      const data = await res.json();
      items = Array.isArray(data) ? data : data.items || [];
    } else {
      const token = getAuthToken();
      const res = await fetch(endpoint, {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (!res.ok) throw new Error("Failed to fetch files");
      const data = await res.json();
      items = Array.isArray(data) ? data : data.items || [];
    }
    const isSecureVault = path.includes("SecureVault") || endpoint.includes("SecureVault");
    if (isSecureVault) {
      const key = getVaultKey();
      if (!key) {
        window.dispatchEvent(new CustomEvent("vault-locked"));
        throw new Error("VAULT_LOCKED");
      }
      items = await Promise.all(items.map(async (item) => {
        item.originalName = item.name;
        try {
          item.name = await decryptFilename(key, item.name);
        } catch (e) {
          console.error("Failed to decrypt item name", e);
        }
        return item;
      }));
    }
    return items;
  },
  getStorageStats: async (apiFetch) => {
    const endpoint = "/api/storage";
    if (apiFetch) {
      const res = await apiFetch(endpoint);
      if (!res.ok) throw new Error("Failed to get storage stats");
      return await res.json();
    } else {
      const token = getAuthToken();
      const res = await fetch(endpoint, {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (!res.ok) throw new Error("Failed to get storage stats");
      return await res.json();
    }
  },
  deleteItem: async (params, apiFetch) => {
    const isSecureVault = params.path?.includes("SecureVault") || params.path === "SecureVault";
    let targetId = params.id;
    if (isSecureVault && targetId) {
      const key = getVaultKey();
      if (key) {
        targetId = await encryptFilename(key, targetId);
      }
    }
    const endpoint = `/api/delete`;
    const searchParams = new URLSearchParams();
    if (targetId) searchParams.append("id", targetId);
    if (params.path) searchParams.append("path", params.path);
    const fullEndpoint = `${endpoint}?${searchParams.toString()}`;
    if (apiFetch) {
      const res = await apiFetch(fullEndpoint, { method: "DELETE" });
      if (!res.ok) throw new Error("Failed to delete item");
      return await res.json();
    } else {
      const token = getAuthToken();
      const res = await fetch(fullEndpoint, {
        method: "DELETE",
        headers: { Authorization: `Bearer ${token}` }
      });
      if (!res.ok) throw new Error("Failed to delete item");
      return await res.json();
    }
  },
  renameItem: async (params, apiFetch) => {
    const isSecureVault = params.path?.includes("SecureVault") || params.path === "SecureVault";
    let targetId = params.id;
    let targetNewName = params.newName;
    if (isSecureVault) {
      const key = getVaultKey();
      if (key) {
        if (targetId) targetId = await encryptFilename(key, targetId);
        if (targetNewName) targetNewName = await encryptFilename(key, targetNewName);
      }
    }
    const endpoint = `/api/rename`;
    const body = new URLSearchParams();
    if (targetId) body.append("id", targetId);
    if (params.path) body.append("path", params.path);
    body.append("newName", targetNewName);
    if (apiFetch) {
      const res = await apiFetch(endpoint, {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: body.toString()
      });
      if (!res.ok) throw new Error("Failed to rename item");
      return await res.json();
    } else {
      const token = getAuthToken();
      const res = await fetch(endpoint, {
        method: "POST",
        headers: {
          "Content-Type": "application/x-www-form-urlencoded",
          Authorization: `Bearer ${token}`
        },
        body: body.toString()
      });
      if (!res.ok) throw new Error("Failed to rename item");
      return await res.json();
    }
  },
  createFolder: async (params, apiFetch) => {
    const isSecureVault = params.path?.includes("SecureVault") || params.path === "SecureVault" || params.name === "SecureVault";
    let targetName = params.name;
    if (isSecureVault && targetName !== "SecureVault") {
      const key = getVaultKey();
      if (key) {
        targetName = await encryptFilename(key, targetName);
      }
    }
    const endpoint = `/api/folder`;
    const body = new URLSearchParams();
    body.append("name", targetName);
    body.append("path", params.path);
    if (apiFetch) {
      const res = await apiFetch(endpoint, {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: body.toString()
      });
      if (!res.ok) throw new Error("Failed to create folder");
      return await res.json();
    } else {
      const token = getAuthToken();
      const res = await fetch(endpoint, {
        method: "POST",
        headers: {
          "Content-Type": "application/x-www-form-urlencoded",
          Authorization: `Bearer ${token}`
        },
        body: body.toString()
      });
      if (!res.ok) throw new Error("Failed to create folder");
      return await res.json();
    }
  },
  moveItems: async (params, apiFetch) => {
    const endpoint = `/api/move`;
    if (apiFetch) {
      const res = await apiFetch(endpoint, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(params)
      });
      if (!res.ok) throw new Error("Failed to move items");
      return await res.json();
    } else {
      const token = getAuthToken();
      const res = await fetch(endpoint, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`
        },
        body: JSON.stringify(params)
      });
      if (!res.ok) throw new Error("Failed to move items");
      return await res.json();
    }
  }
};

// ../.agents/teamwork_preview_challenger_core_logic_2/test_storage_adapter.mjs
var capturedFetchHeaders = null;
var capturedApiFetchHeaders = null;
global.fetch = async (url, options) => {
  capturedFetchHeaders = options?.headers;
  return {
    ok: true,
    json: async () => []
  };
};
var mockApiFetch = async (url, options) => {
  capturedApiFetchHeaders = options?.headers || {};
  return {
    ok: true,
    json: async () => []
  };
};
var storageMap = /* @__PURE__ */ new Map();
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
global.window = { location: { hash: "" }, dispatchEvent: () => {
} };
sessionStorage.setItem("node_session_token", "SECRET_SESSION_TOKEN_12345");
console.log("=== EMPIRICAL STORAGE ADAPTER TOKEN TEST ===");
console.log("getAuthToken():", getAuthToken());
capturedFetchHeaders = null;
await StorageAdapter.listFiles("/test", void 0, void 0);
console.log("\nCASE 1: Standard fetch (direct HTTP):");
console.log("Headers sent:", capturedFetchHeaders);
capturedApiFetchHeaders = null;
await StorageAdapter.listFiles("/test", void 0, mockApiFetch);
console.log("\nCASE 2: P2P fetch (apiFetch passed to listFiles):");
console.log("Headers sent:", capturedApiFetchHeaders);
capturedApiFetchHeaders = null;
await StorageAdapter.deleteItem({ id: "file1", path: "/file1" }, mockApiFetch);
console.log("\nCASE 3: P2P deleteItem (apiFetch passed):");
console.log("Headers sent:", capturedApiFetchHeaders);
capturedApiFetchHeaders = null;
await StorageAdapter.renameItem({ id: "file1", path: "/file1", newName: "file2" }, mockApiFetch);
console.log("\nCASE 4: P2P renameItem (apiFetch passed):");
console.log("Headers sent:", capturedApiFetchHeaders);
