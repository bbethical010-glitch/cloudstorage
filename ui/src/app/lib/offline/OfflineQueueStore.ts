import { BrowserStore } from './BrowserStore';
import { canonicalPath, childPath, sameOwner, sameScope, sha256, validScope, type QueueScope } from './OfflineContext';

export type ActionType = 'upload' | 'delete' | 'rename' | 'mkdir';
export type ActionStatus = 'PENDING' | 'REPLAYING' | 'COMPLETED' | 'NEEDS_RESELECTION' | 'NEEDS_REVIEW' | 'CONFLICT' | 'CANCELLED';
export interface UploadPayload { files: File[]; targetPath: string; isFolderUpload: boolean; displayName: string; }
export interface DeletePayload { path: string; name: string; }
export interface RenamePayload { path: string; oldName: string; newName: string; }
export interface MkdirPayload { path: string; name: string; }
export interface SourceRecord {
  name: string; size: number; type: string; lastModified: number; relativePath: string; sha256: string; blob?: Blob;
}
export interface QueuedAction {
  id: string; type: ActionType; payload: UploadPayload | DeletePayload | RenamePayload | MkdirPayload;
  scope: QueueScope; queuedAt: number; status: ActionStatus; attempts: number;
  error?: string; order?: number; runId?: string; activeUnit?: string; activeFingerprint?: string; completedFiles?: number[]; sourceRevision?: string;
}
export interface StoredAction extends QueuedAction { version: 2; sources?: SourceRecord[]; }
export const MAX_ACTION_BYTES = 25 * 1024 * 1024;
export const MAX_QUEUE_BYTES = 100 * 1024 * 1024;
export const MAX_QUEUE_ACTIONS = 100;

const store = new BrowserStore('action_queue_db', 2, 'actions', (db, tx, oldVersion) => {
  if (!db.objectStoreNames.contains('actions')) {
    const actions = db.createObjectStore('actions', { keyPath: 'id' });
    actions.createIndex('status', 'status'); actions.createIndex('queuedAt', 'queuedAt');
  } else if (oldVersion < 2) {
    const cursor = tx.objectStore('actions').openCursor();
    cursor.onsuccess = () => {
      const row = cursor.result;
      if (!row) return;
      // An old identity or missing file bytes cannot be inferred during migration.
      row.update({ ...row.value, status: 'QUARANTINED', error: 'Legacy queue has no verified identity/bytes. Select originals and queue again.' });
      row.continue();
    };
  }
});

function owned(row: StoredAction, scope: QueueScope): boolean {
  try { return row.version === 2 && validScope(row.scope) && sameOwner(row.scope, scope); } catch { return false; }
}
function sizeOf(row: StoredAction): number { return row.sources?.reduce((bytes, source) => bytes + (source.blob instanceof Blob ? source.blob.size : 0), 0) ?? 0; }

async function records(): Promise<StoredAction[]> {
  return store.transaction('readonly', (actions, result) => {
    const request = actions.getAll(); request.onsuccess = () => result(request.result);
  });
}

function normalize(action: QueuedAction): QueuedAction {
  if (!validScope(action.scope) || !/^[A-Za-z0-9_-]{1,100}$/.test(action.id) || !Number.isSafeInteger(action.queuedAt) ||
    !['upload', 'delete', 'rename', 'mkdir'].includes(action.type)) throw new Error('Work requires a verified node/session and valid action identity.');
  let payload: QueuedAction['payload'];
  if (action.type === 'upload') {
    const upload = action.payload as UploadPayload;
    payload = { ...upload, targetPath: canonicalPath(upload.targetPath) };
  } else if (action.type === 'delete') {
    const item = action.payload as DeletePayload;
    const path = canonicalPath(item.path);
    if (!path) throw new Error('The storage root cannot be deleted.');
    payload = { path, name: item.name };
  } else if (action.type === 'rename') {
    const item = action.payload as RenamePayload;
    const path = canonicalPath(item.path);
    childPath(path, item.oldName); childPath(path, item.newName);
    payload = { path, oldName: item.oldName, newName: item.newName };
  } else {
    const item = action.payload as MkdirPayload;
    const path = canonicalPath(item.path); childPath(path, item.name); payload = { path, name: item.name };
  }
  return { ...action, scope: { ...action.scope }, payload, attempts: 0,
    status: action.type === 'delete' || action.type === 'rename' ? 'NEEDS_REVIEW' : 'PENDING',
    error: action.type === 'delete' || action.type === 'rename' ? 'Review the current source before approving this offline mutation.' : undefined };
}

async function sources(files: File[]): Promise<SourceRecord[]> {
  if (!Array.isArray(files) || !files.length || files.length > 1000) throw new Error('Select between 1 and 1,000 original files.');
  if (files.reduce((sum, file) => sum + file.size, 0) > MAX_ACTION_BYTES) {
    throw new Error('Offline buffering is limited to 25 MiB per action. Reselect these files when online or select a smaller batch.');
  }
  const paths = new Set<string>();
  const result: SourceRecord[] = [];
  for (const file of files) {
    if (!(file instanceof File)) throw new Error('Original file bytes are required. Reselect the file.');
    childPath('', file.name);
    const relativePath = canonicalPath(file.webkitRelativePath || file.name);
    if (!relativePath || relativePath.split('/').pop() !== file.name || paths.has(relativePath)) throw new Error('Duplicate or mismatched source path.');
    paths.add(relativePath);
    const blob = file.slice(); // Immutable native bytes; never trust a forged JavaScript size.
    if (blob.size !== file.size) throw new Error('Source bytes do not match their advertised size. Reselect the original file.');
    result.push({ name: file.name, size: blob.size, type: file.type, lastModified: file.lastModified,
      relativePath: file.webkitRelativePath ? relativePath : '', sha256: await sha256(blob), blob });
  }
  return result;
}

export async function enqueue(input: QueuedAction): Promise<void> {
  const action = normalize(input);
  const originals = action.type === 'upload' ? await sources((action.payload as UploadPayload).files) : undefined;
  const row: StoredAction = { ...action, version: 2, completedFiles: [], sources: originals,
    payload: action.type === 'upload' ? { ...action.payload, files: [] } as UploadPayload : action.payload };
  await store.transaction<void>('readwrite', (actions, result, fail) => {
    const request = actions.getAll();
    request.onsuccess = () => {
      try {
        const all = request.result as StoredAction[];
        if (all.some(item => item.id === row.id)) throw new Error('This action ID already exists. Work was not replaced.');
        if (all.filter(item => item.version === 2).length >= MAX_QUEUE_ACTIONS || all.reduce((total, item) => total + sizeOf(item), 0) + sizeOf(row) > MAX_QUEUE_BYTES) {
          throw new DOMException('Offline queue capacity reached.', 'QuotaExceededError');
        }
        row.order = Math.max(0, ...all.filter(item => owned(item, row.scope)).map(item => item.order ?? 0)) + 1;
        actions.put(row); result(undefined);
      } catch (error) { fail(error); }
    };
  });
}

export async function changeAction(id: string, scope: QueueScope,
  change: (row: StoredAction) => StoredAction | null): Promise<StoredAction | null> {
  return store.transaction('readwrite', (actions, result, fail) => {
    const request = actions.get(id);
    request.onsuccess = () => {
      try {
        const row = request.result as StoredAction | undefined;
        if (!row || !owned(row, scope)) { result(null); return; }
        const updated = change(row);
        if (updated) actions.put(updated); else actions.delete(id);
        result(updated);
      } catch (error) { fail(error); }
    };
  });
}

export async function getAllActions(scope?: QueueScope): Promise<QueuedAction[]> {
  if (!scope || !validScope(scope)) return [];
  const rows = (await records()).filter(row => owned(row, scope));
  const result: QueuedAction[] = [];
  for (const stored of rows) {
    let row = stored;
    let files: File[] = [];
    if (row.type === 'upload' && !['COMPLETED', 'CANCELLED'].includes(row.status)) {
      for (const source of row.sources ?? []) {
        if (!(source.blob instanceof Blob) || source.blob.size !== source.size || await sha256(source.blob) !== source.sha256) { files = []; break; }
        const file = new File([source.blob], source.name, { type: source.type, lastModified: source.lastModified });
        Object.defineProperty(file, 'webkitRelativePath', { value: source.relativePath });
        files.push(file);
      }
      if (!row.sources?.length || files.length !== row.sources.length) {
        row = await changeAction(row.id, scope, current => current.status === 'CANCELLED' || current.status === 'COMPLETED' ? current :
          { ...current, status: 'NEEDS_RESELECTION', error: 'Cached bytes are missing or corrupt. Reselect all matching original files.' }) ?? row;
      }
    }
    if (!sameScope(row.scope, scope) && !['COMPLETED', 'CANCELLED'].includes(row.status)) {
      row = { ...row, status: 'CONFLICT', error: 'The storage root/listener changed. Review and queue a new operation; this record will not be retargeted.' };
    }
    result.push({ ...row, payload: row.type === 'upload' ? { ...row.payload, files } as UploadPayload : row.payload });
  }
  return result.sort((a, b) => (a.order ?? a.queuedAt) - (b.order ?? b.queuedAt));
}
export async function getPendingActions(scope?: QueueScope): Promise<QueuedAction[]> {
  return (await getAllActions(scope)).filter(action => action.status === 'PENDING');
}
export async function quarantineCount(): Promise<number> { return (await records()).filter(row => row.version !== 2 || !row.scope).length; }
export async function discardLegacy(): Promise<void> {
  await store.transaction<void>('readwrite', (actions, result) => {
    const request = actions.getAll();
    request.onsuccess = () => { request.result.filter(row => row.version !== 2 || !row.scope).forEach(row => actions.delete(row.id)); result(undefined); };
  });
}
export async function discardAllLocalRecords(): Promise<void> {
  await store.transaction<void>('readwrite', (actions, result) => { actions.clear(); result(undefined); });
}
export async function clear(scope: QueueScope): Promise<void> {
  await store.transaction<void>('readwrite', (actions, result) => {
    const request = actions.getAll();
    request.onsuccess = () => { request.result.filter(row => owned(row, scope) && ['COMPLETED', 'CANCELLED'].includes(row.status)).forEach(row => actions.delete(row.id)); result(undefined); };
  });
}
export async function reselect(id: string, files: File[], scope: QueueScope): Promise<void> {
  const replacements = await sources(files);
  await store.transaction<void>('readwrite', (actions, result, fail) => {
    const request = actions.getAll();
    request.onsuccess = () => {
      try {
        const all = request.result as StoredAction[];
        const row = all.find(item => item.id === id && owned(item, scope));
        if (!row) throw new Error('This action is not owned by the current identity.');
        if (!sameScope(row.scope, scope) || row.status !== 'NEEDS_RESELECTION' || !row.sources || row.sources.length !== replacements.length ||
          row.sources.some((old, index) => (['name', 'size', 'type', 'lastModified', 'relativePath', 'sha256'] as const).some(key => old[key] !== replacements[index][key]))) {
          throw new Error('Selection does not match the original source bytes/paths/metadata and destination. Work was not rebound.');
        }
        const updated: StoredAction = { ...row, sources: replacements, status: row.activeUnit ? 'NEEDS_REVIEW' : 'PENDING', error: undefined };
        if (all.reduce((total, item) => total + sizeOf(item), 0) - sizeOf(row) + sizeOf(updated) > MAX_QUEUE_BYTES) {
          throw new DOMException('Offline queue capacity reached during reselection.', 'QuotaExceededError');
        }
        actions.put(updated); result(undefined);
      } catch (error) { fail(error); }
    };
  });
}
export async function moveUp(id: string, scope: QueueScope): Promise<void> {
  await store.transaction<void>('readwrite', (actions, result, fail) => {
    const request = actions.getAll();
    request.onsuccess = () => {
      try {
        const rows = (request.result as StoredAction[]).filter(row => owned(row, scope)).sort((a, b) => (a.order ?? 0) - (b.order ?? 0));
        const index = rows.findIndex(row => row.id === id);
        if (index <= 0) { result(undefined); return; }
        const [before, current] = [rows[index - 1], rows[index]];
        if (before.status === 'REPLAYING' || current.status === 'REPLAYING') throw new Error('Running work cannot be reordered.');
        [before.order, current.order] = [current.order, before.order];
        actions.put(before); actions.put(current); result(undefined);
      } catch (error) { fail(error); }
    };
  });
}

export async function claimAction(id: string, scope: QueueScope): Promise<StoredAction | null> {
  const runId = crypto.randomUUID();
  const claimed = await changeAction(id, scope, row => {
    if (row.status !== 'PENDING' || !sameScope(row.scope, scope)) return row;
    return { ...row, status: 'REPLAYING', attempts: row.attempts + 1, runId, error: undefined };
  });
  return claimed?.runId === runId ? claimed : null;
}
