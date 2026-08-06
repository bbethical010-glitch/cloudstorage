import { consoleFetch } from "../../../lib/apiUtils";

export type ActionType = 'upload' | 'delete' | 'rename' | 'mkdir';
export type ActionStatus = 'PENDING' | 'REPLAYING' | 'COMPLETED' | 'FAILED';

export interface QueuedAction {
  id: string;
  type: ActionType;
  payload: UploadPayload | DeletePayload | RenamePayload | MkdirPayload;
  queuedAt: number;
  status: ActionStatus;
  attempts: number;
}

export interface UploadPayload {
  files: File[];
  targetPath: string;
  isFolderUpload: boolean;
  displayName: string;
}

export interface DeletePayload {
  path: string;
  name: string;
}

export interface RenamePayload {
  path: string;
  oldName: string;
  newName: string;
}

export interface MkdirPayload {
  path: string;
  name: string;
}

const DB_NAME = 'action_queue_db';
const STORE_NAME = 'actions';
const DB_VERSION = 1;

let dbPromise: Promise<IDBDatabase> | null = null;

function openDb(): Promise<IDBDatabase> {
  if (dbPromise) return dbPromise;
  
  dbPromise = new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        const store = db.createObjectStore(STORE_NAME, { keyPath: 'id' });
        store.createIndex('status', 'status', { unique: false });
        store.createIndex('queuedAt', 'queuedAt', { unique: false });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
  
  return dbPromise;
}

function serializeAction(action: QueuedAction): QueuedAction & { payload: any } {
  // File objects can't be stored in IndexedDB, so we need to serialize them
  if (action.type === 'upload' && action.payload.files) {
    return {
      ...action,
      payload: {
        ...action.payload,
        files: action.payload.files.map(file => ({
          name: file.name,
          size: file.size,
          type: file.type,
          lastModified: file.lastModified,
          webkitRelativePath: (file as any).webkitRelativePath || '',
        }))
      }
    };
  }
  return action;
}

function deserializeAction(action: QueuedAction & { payload: any }): QueuedAction {
  if (action.type === 'upload' && action.payload.files) {
    return {
      ...action,
      payload: {
        ...action.payload,
        files: action.payload.files.map((f: any) => {
          const file = new File([''], f.name, { type: f.type });
          Object.defineProperty(file, 'size', { value: f.size, writable: false });
          Object.defineProperty(file, 'lastModified', { value: f.lastModified, writable: false });
          if (f.webkitRelativePath) {
            (file as any).webkitRelativePath = f.webkitRelativePath;
          }
          return file;
        })
      }
    };
  }
  return action;
}

export async function enqueue(action: QueuedAction): Promise<void> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite');
    const store = tx.objectStore(STORE_NAME);
    const serialized = serializeAction(action);
    const req = store.put(serialized);
    req.onsuccess = () => resolve();
    req.onerror = () => reject(req.error);
  });
}

export async function getAllActions(): Promise<QueuedAction[]> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readonly');
    const store = tx.objectStore(STORE_NAME);
    const req = store.getAll();
    req.onsuccess = () => {
      const actions = req.result.map(deserializeAction);
      // Sort by queuedAt to maintain queue order
      actions.sort((a, b) => a.queuedAt - b.queuedAt);
      resolve(actions);
    };
    req.onerror = () => reject(req.error);
  });
}

export async function getPendingActions(): Promise<QueuedAction[]> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readonly');
    const store = tx.objectStore(STORE_NAME);
    const index = store.index('status');
    const req = index.getAll('PENDING');
    req.onsuccess = () => {
      const actions = req.result.map(deserializeAction);
      actions.sort((a, b) => a.queuedAt - b.queuedAt);
      resolve(actions);
    };
    req.onerror = () => reject(req.error);
  });
}

export async function updateAction(action: QueuedAction): Promise<void> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite');
    const store = tx.objectStore(STORE_NAME);
    const serialized = serializeAction(action);
    const req = store.put(serialized);
    req.onsuccess = () => resolve();
    req.onerror = () => reject(req.error);
  });
}

export async function cancel(actionId: string): Promise<void> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite');
    const store = tx.objectStore(STORE_NAME);
    const req = store.delete(actionId);
    req.onsuccess = () => resolve();
    req.onerror = () => reject(req.error);
  });
}

export async function clear(): Promise<void> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite');
    const store = tx.objectStore(STORE_NAME);
    const index = store.index('status');
    
    // Get all COMPLETED and FAILED actions
    const completedReq = index.getAllKeys('COMPLETED');
    completedReq.onsuccess = () => {
      const completedKeys = completedReq.result;
      const failedReq = index.getAllKeys('FAILED');
      failedReq.onsuccess = () => {
        const failedKeys = failedReq.result;
        const allKeys = [...completedKeys, ...failedKeys];
        let deleted = 0;
        if (allKeys.length === 0) {
          resolve();
          return;
        }
        for (const key of allKeys) {
          const delReq = store.delete(key);
          delReq.onsuccess = () => {
            deleted++;
            if (deleted === allKeys.length) resolve();
          };
          delReq.onerror = () => reject(delReq.error);
        }
      };
      failedReq.onerror = () => reject(failedReq.error);
    };
    completedReq.onerror = () => reject(completedReq.error);
  });
}

// Helper function to execute upload using resumable upload manager
async function executeUpload(action: QueuedAction, baseUrl: string, getHeaders: () => Record<string, string>): Promise<void> {
  const payload = action.payload as UploadPayload;
  
  // Use resumable upload for each file
  const { default: ResumableUploadManager } = await import('../../../lib/upload/ResumableUploadManager');
  const uploadManager = new ResumableUploadManager();
  
  for (const file of payload.files) {
    const targetPath = payload.targetPath;
    await new Promise<void>((resolve, reject) => {
      uploadManager.upload(file, targetPath, {
        onProgress: () => {},
        onState: (state) => {
          if (state === 'completed') {
            resolve();
          } else if (state === 'failed') {
            reject(new Error(`Upload failed for ${file.name}`));
          }
        },
      });
    });
  }
}

// Helper function to execute delete
async function executeDelete(action: QueuedAction, baseUrl: string, getHeaders: () => Record<string, string>): Promise<void> {
  const payload = action.payload as DeletePayload;
  const res = await consoleFetch(`${baseUrl}/api/delete?path=${encodeURIComponent(payload.path)}`, {
    method: 'DELETE',
    headers: getHeaders(),
  });
  if (!res.ok) throw new Error(`Delete failed (${res.status})`);
}

// Helper function to execute rename
async function executeRename(action: QueuedAction, baseUrl: string, getHeaders: () => Record<string, string>): Promise<void> {
  const payload = action.payload as RenamePayload;
  const params = new URLSearchParams();
  params.append('path', payload.path === '/' ? '' : payload.path);
  params.append('oldName', payload.oldName);
  params.append('newName', payload.newName);
  const res = await consoleFetch(`${baseUrl}/api/rename`, {
    method: 'POST',
    headers: { ...getHeaders(), 'Content-Type': 'application/x-www-form-urlencoded' },
    body: params.toString(),
  });
  if (!res.ok) throw new Error(`Rename failed (${res.status})`);
}

// Helper function to execute mkdir
async function executeMkdir(action: QueuedAction, baseUrl: string, getHeaders: () => Record<string, string>): Promise<void> {
  const payload = action.payload as MkdirPayload;
  const params = new URLSearchParams();
  params.append('path', payload.path === '/' ? '' : payload.path);
  params.append('name', payload.name);
  const res = await consoleFetch(`${baseUrl}/api/mkdir`, {
    method: 'POST',
    headers: { ...getHeaders(), 'Content-Type': 'application/x-www-form-urlencoded' },
    body: params.toString(),
  });
  if (!res.ok) throw new Error(`Create folder failed (${res.status})`);
}

let replayInProgress = false;
let lastReplayTime = 0;
const REPLAY_DEBOUNCE_MS = 5000;

export async function replayAll(baseUrl: string, getHeaders: () => Record<string, string>): Promise<{ success: number; failed: number }> {
  // Debounce: don't replay more than once every 5 seconds
  const now = Date.now();
  if (now - lastReplayTime < REPLAY_DEBOUNCE_MS) {
    console.log('[ActionQueue] Replay debounced');
    return { success: 0, failed: 0 };
  }
  if (replayInProgress) {
    console.log('[ActionQueue] Replay already in progress');
    return { success: 0, failed: 0 };
  }
  
  replayInProgress = true;
  lastReplayTime = now;
  
  try {
    const pendingActions = await getPendingActions();
    if (pendingActions.length === 0) {
      return { success: 0, failed: 0 };
    }
    
    let successCount = 0;
    let failedCount = 0;
    
    for (const action of pendingActions) {
      // Mark as REPLAYING
      action.status = 'REPLAYING';
      await updateAction(action);
      
      try {
        switch (action.type) {
          case 'upload':
            await executeUpload(action, baseUrl, getHeaders);
            break;
          case 'delete':
            await executeDelete(action, baseUrl, getHeaders);
            break;
          case 'rename':
            await executeRename(action, baseUrl, getHeaders);
            break;
          case 'mkdir':
            await executeMkdir(action, baseUrl, getHeaders);
            break;
        }
        
        // Mark as COMPLETED
        action.status = 'COMPLETED';
        await updateAction(action);
        successCount++;
      } catch (error) {
        console.error(`[ActionQueue] Failed to replay action ${action.id}:`, error);
        action.attempts++;
        if (action.attempts >= 3) {
          action.status = 'FAILED';
        } else {
          action.status = 'PENDING'; // Will retry next time
        }
        await updateAction(action);
        failedCount++;
        
        // If permanently failed, stop retrying this action but continue with others
        if (action.attempts >= 3) {
          console.warn(`[ActionQueue] Action ${action.id} permanently failed after 3 attempts`);
        }
      }
    }
    
    return { success: successCount, failed: failedCount };
  } finally {
    replayInProgress = false;
  }
}

// Event listeners for connection state changes
let connectionRestoredListener: (() => void) | null = null;

export function setConnectionRestoredListener(listener: () => void): void {
  connectionRestoredListener = listener;
}

export function notifyConnectionRestored(): void {
  if (connectionRestoredListener) {
    connectionRestoredListener();
  }
}

// Toast notification helper
export function showToast(message: string): void {
  // Dispatch a custom event that the UI can listen for
  window.dispatchEvent(new CustomEvent('action-queue-toast', { detail: { message } }));
}

// Listen for connection restored events from WebRTC hook
if (typeof window !== 'undefined') {
  window.addEventListener('connection-restored', () => {
    notifyConnectionRestored();
  });
}