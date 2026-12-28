import { driveProblem } from './driveProblems';
import { decryptFilename, encryptFilename, getVaultKey } from "./crypto";
import { consoleFetch } from "../lib/apiUtils";

export function getAuthToken(): string {
  return (
    sessionStorage.getItem('node_session_token') ||
    sessionStorage.getItem("cloud_storage_token") ||
    sessionStorage.getItem("cloud_storage_android_token") ||
    ''
  );
}

/** The connection stopped waiting for a change the phone may still be making. It is not known to have failed. */
export class StillWorkingError extends Error {
  constructor() { super('Your cloud is still working on this. Refresh in a while to see whether it finished.'); }
}

async function readMutationResponse(response: Response): Promise<unknown> {
  try {
    return await response.json();
  } catch {
    // Hosts answer some successful mutations without a JSON body: folder creation
    // returned plain text, and the node's /rename returns 200 with an empty body
    // (device run 2026-12-10 showed a completed rename reported as a JSON error).
    return { success: true };
  }
}

function buildFilesUrl(path: string): string {
    const normalizedPath = path?.trim() || '/'
    const params = new URLSearchParams()
    
    // Only include path param if it's not root — let backend default to root
    if (normalizedPath !== '/' && normalizedPath !== '') {
        params.set('path', normalizedPath)
    }
    
    const query = params.toString()
    return query ? `/api/files?${query}` : `/api/files`
}

export const StorageAdapter = {
  listFiles: async (path: string, activeTab?: string, apiFetch?: any) => {
    const endpoint = activeTab === "Trash" ? "/api/trash" : buildFilesUrl(path);
    
    // Extract nodeId from URL hash using same logic as App.tsx
    const getNodeIdFromHash = () => {
      let nodeId = '';
      const hashString = window.location.hash.includes('?') ? window.location.hash.split('?')[1] : '';
      nodeId = new URLSearchParams(hashString).get('nodeId') || '';
      if (!nodeId) {
        const match = window.location.hash.match(/\/(?:console|node|admin|viewer|manager|contractor|owner|editor)\/([^/?#]+)/i);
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
        currentFolder: path
    });

    let items = [];
    if (apiFetch) {
      const res = await apiFetch(endpoint);
      if (!res.ok) throw new Error("Failed to fetch files");
      const data = await res.json();
      items = Array.isArray(data) ? data : (data.files || data.items || []);
    } else {
      const token = getAuthToken();
      const res = await consoleFetch(endpoint, {
        headers: { 
            Authorization: `Bearer ${token}`,
            'X-Session-Token': token
        }
      });
      if (!res.ok) throw new Error("Failed to fetch files");
      const data = await res.json();
      items = Array.isArray(data) ? data : (data.files || data.items || []);
    }

    const isSecureVault = path.includes("SecureVault") || endpoint.includes("SecureVault");
    if (isSecureVault) {
      const key = await getVaultKey();
      if (!key) {
        window.dispatchEvent(new CustomEvent("vault-locked"));
        throw new Error("VAULT_LOCKED");
      }
      items = await Promise.all(items.map(async (item: any) => {
        item.originalName = item.name;
        // A SecureVault listing must never display a malformed stored name as
        // plaintext. The original encrypted name remains the lookup identity.
        item.name = await decryptFilename(key, item.name);
        return item;
      }));
    }
    
    return items;
  },
  getStorageStats: async (apiFetch?: any) => {
    const endpoint = "/api/storage";
    if (apiFetch) {
        const res = await apiFetch(endpoint);
        if (!res.ok) throw new Error("Failed to get storage stats");
        return await res.json();
    } else {
        const token = getAuthToken();
        const res = await consoleFetch(endpoint, {
            headers: { 
            Authorization: `Bearer ${token}`,
            'X-Session-Token': token
        }
        });
        if (!res.ok) throw new Error("Failed to get storage stats");
        return await res.json();
    }
  },
  deleteItem: async (params: { id?: string; path?: string }, apiFetch?: any) => {
    const isSecureVault = params.path?.includes("SecureVault") || params.path === "SecureVault";
    let targetId = params.id;
    if (isSecureVault) {
      const key = await getVaultKey();
      if (!key) throw new Error("VAULT_UNAVAILABLE");
      // targetId is the exact encrypted stored name returned by listing. A
      // fresh randomized encryption cannot locate the existing object.
    }

    const endpoint = `/api/delete`;
    const searchParams = new URLSearchParams();
    if (targetId) searchParams.append("id", targetId);
    if (params.path) searchParams.append("path", params.path);
    const fullEndpoint = `${endpoint}?${searchParams.toString()}`;

    if (apiFetch) {
      const res = await apiFetch(fullEndpoint, { method: "DELETE" });
      if (res.status === 503) {
        const body = await res.json().catch(() => null);
        if (body?.error === "BIN_UNAVAILABLE") throw new Error("Your cloud couldn’t move that to the Bin, so nothing was deleted. Try again.");
        if (body?.error === "BIN_FULL") throw new Error("Your Bin is full, so nothing was deleted. Empty the Bin, then try again.");
        const drive = driveProblem(body?.error);
        if (drive) throw new Error(`${drive.message} Nothing was deleted.`);
        if (body?.error === "STORAGE_NOT_ANSWERING") throw new Error("Your drive isn’t answering, so nothing was deleted. Try again in a moment.");
      }
      if (res.status === 403) throw new Error("You’re not allowed to delete that. Nothing was changed.");
      if (res.status === 504) throw new StillWorkingError();
      if (!res.ok) throw new Error(`Couldn’t delete that (error ${res.status}). Nothing was changed. Try again.`);
      return await readMutationResponse(res);
    } else {
      const token = getAuthToken();
      const res = await consoleFetch(fullEndpoint, {
        method: "DELETE",
        headers: { 
            Authorization: `Bearer ${token}`,
            'X-Session-Token': token
        }
      });
      if (!res.ok) throw new Error("Failed to delete item");
      return await readMutationResponse(res);
    }
  },
  renameItem: async (params: { id?: string; path?: string, newName: string }, apiFetch?: any) => {
    const isSecureVault = params.path?.includes("SecureVault") || params.path === "SecureVault";
    let targetId = params.id;
    let targetNewName = params.newName;
    if (isSecureVault) {
      const key = await getVaultKey();
      if (!key) throw new Error("VAULT_UNAVAILABLE");
      // Keep the existing encrypted name as the lookup identity; only the new
      // display name receives a fresh authenticated encrypted name.
      if (targetNewName) targetNewName = await encryptFilename(key, targetNewName);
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
        return await readMutationResponse(res);
    } else {
        const token = getAuthToken();
        const res = await consoleFetch(endpoint, {
            method: "POST",
            headers: { 
                "Content-Type": "application/x-www-form-urlencoded",
                Authorization: `Bearer ${token}` 
            },
            body: body.toString()
        });
        if (!res.ok) throw new Error("Failed to rename item");
        return await readMutationResponse(res);
    }
  },
  createFolder: async (params: { name: string, path: string }, apiFetch?: any) => {
    const isSecureVault = params.path?.includes("SecureVault") || params.path === "SecureVault" || params.name === "SecureVault";
    let targetName = params.name;
    if (isSecureVault) {
      const key = await getVaultKey();
      if (!key) throw new Error("VAULT_UNAVAILABLE");
      if (targetName !== "SecureVault") targetName = await encryptFilename(key, targetName);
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
        return await readMutationResponse(res);
    } else {
        const token = getAuthToken();
        const res = await consoleFetch(endpoint, {
            method: "POST",
            headers: { 
                "Content-Type": "application/x-www-form-urlencoded",
                Authorization: `Bearer ${token}` 
            },
            body: body.toString()
        });
        if (!res.ok) throw new Error("Failed to create folder");
        return await readMutationResponse(res);
    }
  },
  /** The console itself uses moveApi.ts, which also follows long moves and says what stayed. */
  moveItems: async (params: { paths: string[], destination: string }, apiFetch: any = consoleFetch) => {
    const clean = (path: string) => path.replace(/^\/+|\/+$/g, "");
    const items = params.paths.map(clean).map(path => ({ path: path.split("/").slice(0, -1).join("/"), name: path.split("/").pop() }));
    const res = await apiFetch("/api/bulk_action", {
        method: "POST",
        headers: { "Content-Type": "application/json", ...(apiFetch === consoleFetch ? { Authorization: `Bearer ${getAuthToken()}` } : {}) },
        body: JSON.stringify({ action: "move", items, destinationPath: clean(params.destination) })
    });
    if (!res.ok) throw new Error("Failed to move items");
    return await readMutationResponse(res);
  }
};
