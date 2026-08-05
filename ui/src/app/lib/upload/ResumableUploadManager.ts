import { consoleFetch } from "../apiUtils";

type UploadState = "uploading" | "paused" | "failed" | "completed";

interface Callbacks {
  onProgress?: (percent: number, uploadedBytes: number) => void;
  onPaused?: () => void;
  onState?: (state: UploadState) => void;
}

const DB_NAME = "resumable_uploads_db";
const STORE_NAME = "uploads";

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, 1);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME, { keyPath: "fingerprint" });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

async function idbGet(fingerprint: string): Promise<string | null> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, "readonly");
    const st = tx.objectStore(STORE_NAME);
    const r = st.get(fingerprint as any);
    r.onsuccess = () => resolve(r.result ? r.result.uploadId : null);
    r.onerror = () => reject(r.error);
  });
}

async function idbSet(fingerprint: string, uploadId: string) {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, "readwrite");
    const st = tx.objectStore(STORE_NAME);
    const r = st.put({ fingerprint, uploadId });
    r.onsuccess = () => resolve(null);
    r.onerror = () => reject(r.error);
  });
}

async function idbDelete(fingerprint: string) {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, "readwrite");
    const st = tx.objectStore(STORE_NAME);
    const r = st.delete(fingerprint as any);
    r.onsuccess = () => resolve(null);
    r.onerror = () => reject(r.error);
  });
}

export default class ResumableUploadManager {
  private chunkSize = 5 * 1024 * 1024; // 5MB
  private fingerprint(file: File) {
    return `${file.name}_${file.size}_${file.lastModified}`;
  }

  async upload(file: File, targetPath: string | undefined, callbacks: Callbacks = {}, transform?: (chunk: Blob) => Promise<Blob | Uint8Array | ArrayBuffer>) {
    const fingerprint = this.fingerprint(file);
    let uploadId = await idbGet(fingerprint);

    // Init if not present
    if (!uploadId) {
      const totalChunks = Math.max(1, Math.ceil(file.size / this.chunkSize));
      const body = {
        filename: file.name,
        totalSize: file.size,
        totalChunks,
        chunkSize: this.chunkSize,
        targetPath: targetPath || "",
      };

      const res = await consoleFetch("/api/uploads/init", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });

      if (!res.ok) throw new Error(`Init failed: ${res.status}`);
      const json = await res.json();
      uploadId = json.uploadId;
      await idbSet(fingerprint, uploadId);
    }

    let aborted = false;
    let state: UploadState = "uploading";

    const pause = () => {
      aborted = true;
      state = "paused";
      callbacks.onState?.(state);
      callbacks.onPaused?.();
    };

    const doResume = async () => {
      if (!uploadId) return;
      state = "uploading";
      callbacks.onState?.(state);

      // fetch status
      const statusRes = await consoleFetch(`/api/uploads/${uploadId}/status`);
      if (!statusRes.ok) {
        state = "failed";
        callbacks.onState?.(state);
        return;
      }
      const statusJson = await statusRes.json();
      const completedChunks: number[] = statusJson.completedChunks || [];
      const completedSet = new Set(completedChunks);
      const totalChunks = statusJson.totalChunks || Math.max(1, Math.ceil(file.size / this.chunkSize));

      let uploadedBytes = (completedSet.size) * this.chunkSize;
      // Clamp to file size
      if (uploadedBytes > file.size) uploadedBytes = file.size;

      for (let chunkIndex = 0; chunkIndex < totalChunks; chunkIndex++) {
        if (aborted) return;
        if (completedSet.has(chunkIndex)) continue;

        const start = chunkIndex * this.chunkSize;
        const end = Math.min(start + this.chunkSize, file.size);
        const chunk = file.slice(start, end);

        // sequential upload with retries
        let attempt = 0;
        let success = false;
        while (attempt < 3 && !success) {
          try {
            const url = `/api/uploads/${uploadId}/chunk?chunkIndex=${chunkIndex}`;
            let bodyToSend: Blob | Uint8Array | ArrayBuffer = chunk;
            if (transform) {
              try {
                const transformed = await transform(chunk);
                if (transformed instanceof ArrayBuffer || transformed instanceof Uint8Array) {
                  bodyToSend = transformed;
                } else {
                  bodyToSend = transformed as Blob;
                }
              } catch (e) {
                throw e;
              }
            }
            const putRes = await consoleFetch(url, {
              method: "PUT",
              headers: { "Content-Type": "application/octet-stream" },
              body: bodyToSend,
            });
            if (!putRes.ok) throw new Error(`HTTP ${putRes.status}`);
            success = true;
            uploadedBytes += (end - start);
            const percent = Math.round((uploadedBytes / file.size) * 100);
            callbacks.onProgress?.(percent, uploadedBytes);
          } catch (err) {
            attempt++;
            const backoff = 2000 * Math.pow(2, attempt - 1);
            await new Promise((r) => setTimeout(r, backoff));
          }
        }

        if (!success) {
          // pause and emit
          state = "paused";
          callbacks.onState?.(state);
          callbacks.onPaused?.();
          return;
        }
      }

      // Completed — mark state and optionally remove IDB mapping
      state = "completed";
      await idbDelete(fingerprint);
      callbacks.onState?.(state);
      callbacks.onProgress?.(100, file.size);
    };

    // Start immediately
    doResume().catch((e) => {
      state = "failed";
      callbacks.onState?.(state);
    });

    return {
      resume: async () => {
        if (state !== "paused") return;
        aborted = false;
        await doResume();
      },
      pause,
      cancel: async () => {
        if (uploadId) {
          try {
            await consoleFetch(`/api/uploads/${uploadId}`, { method: "DELETE" });
          } catch (_) {}
        }
        await idbDelete(fingerprint);
        state = "failed";
        callbacks.onState?.(state);
      },
    };
  }
}
