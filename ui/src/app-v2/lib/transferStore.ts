import { useSyncExternalStore } from 'react';

export type TransferStatus =
  /** Its turn hasn't come yet, or the cloud can't take it right now. */
  | 'waiting'
  | 'starting'
  | 'active'
  | 'verifying'
  | 'cancelling'
  | 'completed'
  | 'failed'
  | 'cancelled'
  | 'ambiguous'
  | 'paused';

export type TransferDirection = 'upload' | 'download';

export interface TransferSessionScope {
  origin: string;
  nodeId: string;
  sessionId: string;
}

export interface TransferScope extends TransferSessionScope {
  sourcePath?: string;
  destinationPath: string;
  storageId?: string;
  sessionHash?: string;
}

export interface TransferRecord {
  id: string;
  name: string;
  direction: TransferDirection;
  status: TransferStatus;
  progress: number;
  bytesTransferred: number;
  totalBytes?: number;
  timestamp: number;
  updatedAt: number;
  scope: TransferScope;
  expectedHash?: string;
  actualHash?: string;
  error?: string;
  /** Files sent or saved together (one pick, one drop, one multi-select download) share a batch. */
  batchId?: string;
}

/** A group of files moved together. Its size is known up front, before each file starts. */
export interface TransferBatch {
  id: string;
  direction: TransferDirection;
  fileCount: number;
  totalBytes: number;
  createdAt: number;
  /** Every file has been tried (finished, failed or stopped); nothing more will start. */
  ended: boolean;
}

export const IN_FLIGHT_TRANSFER_STATES: readonly TransferStatus[] = [
  'waiting', 'starting', 'active', 'verifying', 'cancelling', 'paused',
];

export function isTransferInFlight(status: TransferStatus): boolean {
  return IN_FLIGHT_TRANSFER_STATES.includes(status);
}

export function transferStatusLabel(status: TransferStatus): string {
  switch (status) {
    case 'waiting': return 'Waiting';
    case 'starting': return 'Starting';
    case 'active': return 'Active';
    case 'verifying': return 'Verifying';
    case 'cancelling': return 'Cancelling';
    case 'completed': return 'Completed';
    case 'failed': return 'Failed';
    case 'cancelled': return 'Cancelled';
    case 'ambiguous': return 'Needs review';
    case 'paused': return 'Paused';
  }
}

function sameSession(left: TransferSessionScope | null, right: TransferSessionScope | null): boolean {
  if (!left || !right) return left === right;
  return left.origin === right.origin && left.nodeId === right.nodeId && left.sessionId === right.sessionId;
}

const ALLOWED_TRANSITIONS: Record<TransferStatus, readonly TransferStatus[]> = {
  waiting: ['starting', 'cancelling', 'failed', 'cancelled'],
  starting: ['waiting', 'active', 'verifying', 'cancelling', 'completed', 'failed', 'cancelled', 'ambiguous', 'paused'],
  active: ['verifying', 'cancelling', 'completed', 'failed', 'cancelled', 'ambiguous', 'paused'],
  verifying: ['cancelling', 'completed', 'failed', 'cancelled', 'ambiguous', 'paused'],
  cancelling: ['cancelled', 'failed', 'ambiguous', 'paused'],
  paused: ['starting', 'active', 'cancelling', 'failed', 'cancelled', 'ambiguous'],
  completed: [],
  failed: [],
  cancelled: [],
  ambiguous: [],
};

function canTransition(from: TransferStatus, to: TransferStatus): boolean {
  return from === to || ALLOWED_TRANSITIONS[from].includes(to);
}

function normalizeProgress(bytesTransferred: number, totalBytes: number | undefined, requested: number): number {
  const bounded = Number.isFinite(requested) ? Math.max(0, Math.min(100, Math.floor(requested))) : 0;
  if (totalBytes === undefined || totalBytes <= 0) return bounded;
  return Math.max(bounded, Math.min(100, Math.floor(bytesTransferred * 100 / totalBytes)));
}

class AuthoritativeTransferStore {
  private records = new Map<string, TransferRecord>();
  private listeners = new Set<() => void>();
  private snapshot: readonly TransferRecord[] = [];
  private scope: TransferSessionScope | null = null;
  private batches = new Map<string, TransferBatch>();
  private batchSnapshot: readonly TransferBatch[] = [];

  subscribe = (listener: () => void): (() => void) => {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  };

  getSnapshot = (): readonly TransferRecord[] => this.snapshot;

  getBatchSnapshot = (): readonly TransferBatch[] => this.batchSnapshot;

  setScope(scope: TransferSessionScope | null): void {
    if (sameSession(this.scope, scope)) return;
    this.scope = scope;
    this.records.clear();
    this.batches.clear();
    this.publish();
  }

  createBatch(batch: Omit<TransferBatch, 'createdAt' | 'ended'>): void {
    if (!this.scope || this.batches.has(batch.id) || batch.fileCount <= 0) return;
    const totalBytes = Number.isSafeInteger(batch.totalBytes) && batch.totalBytes > 0 ? batch.totalBytes : 0;
    this.batches.set(batch.id, { ...batch, totalBytes, createdAt: Date.now(), ended: false });
    this.publish();
  }

  endBatch(id: string): void {
    const batch = this.batches.get(id);
    if (!batch || batch.ended) return;
    this.batches.set(id, { ...batch, ended: true });
    this.publish();
  }

  create(record: TransferRecord): void {
    if (!this.scope || !sameSession(this.scope, record.scope)) return;
    if (this.records.has(record.id)) return;
    const totalBytes = record.totalBytes !== undefined && Number.isSafeInteger(record.totalBytes) && record.totalBytes >= 0
      ? record.totalBytes : undefined;
    this.records.set(record.id, {
      ...record,
      bytesTransferred: Math.max(0, record.bytesTransferred),
      totalBytes,
      progress: normalizeProgress(record.bytesTransferred, totalBytes, record.progress),
      updatedAt: Date.now(),
    });
    this.publish();
  }

  update(id: string, patch: Partial<Omit<TransferRecord, 'id' | 'scope'>>): boolean {
    const current = this.records.get(id);
    if (!current || !isTransferInFlight(current.status) || !canTransition(current.status, patch.status ?? current.status)) return false;
    const bytesTransferred = patch.bytesTransferred === undefined
      ? current.bytesTransferred
      : Math.max(current.bytesTransferred, Math.max(0, patch.bytesTransferred));
    const totalBytes = patch.totalBytes === undefined ? current.totalBytes : patch.totalBytes;
    const status = patch.status ?? current.status;
    this.records.set(id, {
      ...current,
      ...patch,
      bytesTransferred,
      totalBytes,
      progress: status === 'completed' ? 100 : normalizeProgress(bytesTransferred, totalBytes, patch.progress ?? current.progress),
      updatedAt: Date.now(),
    });
    this.publish();
    return true;
  }

  /** Rows that are being tried again: the new try has its own row. */
  removeFinished(ids: Iterable<string>): void {
    for (const id of ids) {
      const record = this.records.get(id);
      if (record && !isTransferInFlight(record.status)) this.records.delete(id);
    }
    this.publish();
  }

  clearHistory(): void {
    for (const [id, record] of this.records) {
      if (!isTransferInFlight(record.status)) this.records.delete(id);
    }
    const live = new Set([...this.records.values()].map(record => record.batchId));
    for (const [id, batch] of this.batches) {
      if (batch.ended && !live.has(id)) this.batches.delete(id);
    }
    this.publish();
  }

  private publish(): void {
    this.snapshot = [...this.records.values()].sort((left, right) => right.timestamp - left.timestamp);
    this.batchSnapshot = [...this.batches.values()];
    this.listeners.forEach(listener => listener());
  }
}

export const transferStore = new AuthoritativeTransferStore();

export function useTransferRecords(): readonly TransferRecord[] {
  return useSyncExternalStore(transferStore.subscribe, transferStore.getSnapshot, transferStore.getSnapshot);
}

export function useTransferBatches(): readonly TransferBatch[] {
  return useSyncExternalStore(transferStore.subscribe, transferStore.getBatchSnapshot, transferStore.getBatchSnapshot);
}

const FAILED_STATES: readonly TransferStatus[] = ['failed', 'cancelled', 'ambiguous'];

/** What the transfer dock shows: everything still moving, counted by bytes across whole batches. */
export interface ActiveTransferSummary {
  direction: TransferDirection | 'mixed';
  /** Files in the running batches plus single transfers still moving. */
  fileCount: number;
  /** Of those, how many have finished (including failed or stopped ones). */
  finishedCount: number;
  failedCount: number;
  bytesDone: number;
  totalBytes: number;
  /** 0–100. Reaches 100 only when every file has finished. */
  progress: number;
  /** The file moving now, for the dock's second line. */
  current?: TransferRecord;
}

export function summarizeActiveTransfers(records: readonly TransferRecord[], batches: readonly TransferBatch[]): ActiveTransferSummary | null {
  const members = new Map<string, TransferRecord[]>();
  for (const record of records) {
    if (record.batchId) members.set(record.batchId, [...(members.get(record.batchId) ?? []), record]);
  }
  const knownBatches = new Set(batches.map(batch => batch.id));
  const active = batches.filter(batch => !batch.ended || (members.get(batch.id) ?? []).some(record => isTransferInFlight(record.status)));
  const loose = records.filter(record => isTransferInFlight(record.status) && (!record.batchId || !knownBatches.has(record.batchId)));
  if (active.length === 0 && loose.length === 0) return null;

  const fileBytes = (record: TransferRecord) => record.totalBytes ?? record.bytesTransferred;
  const doneBytes = (record: TransferRecord) => record.status === 'completed' || FAILED_STATES.includes(record.status)
    ? fileBytes(record) : Math.min(record.bytesTransferred, fileBytes(record));
  let fileCount = 0, finishedCount = 0, failedCount = 0, bytesDone = 0, totalBytes = 0;
  const directions = new Set<TransferDirection>();
  const moving: TransferRecord[] = [];
  for (const batch of active) {
    const files = members.get(batch.id) ?? [];
    directions.add(batch.direction);
    fileCount += Math.max(batch.fileCount, files.length);
    finishedCount += files.filter(record => !isTransferInFlight(record.status)).length;
    failedCount += files.filter(record => FAILED_STATES.includes(record.status)).length;
    const started = files.reduce((sum, record) => sum + fileBytes(record), 0);
    // A file's real size (an encrypted vault file is a little bigger) replaces its planned size once it starts.
    totalBytes += Math.max(batch.totalBytes, started);
    bytesDone += files.reduce((sum, record) => sum + doneBytes(record), 0);
    moving.push(...files.filter(record => isTransferInFlight(record.status)));
  }
  for (const record of loose) {
    directions.add(record.direction);
    fileCount += 1;
    totalBytes += fileBytes(record);
    bytesDone += doneBytes(record);
    moving.push(record);
  }
  bytesDone = Math.min(bytesDone, totalBytes);
  const allFinished = finishedCount >= fileCount;
  const byBytes = totalBytes > 0 ? Math.floor(bytesDone * 100 / totalBytes) : Math.floor(finishedCount * 100 / fileCount);
  const progress = allFinished ? 100 : Math.min(99, byBytes);
  const current = moving.find(record => record.status === 'active' || record.status === 'verifying') ?? moving[0];
  return {
    direction: directions.size === 1 ? [...directions][0] : 'mixed',
    fileCount, finishedCount, failedCount, bytesDone, totalBytes, progress, current,
  };
}
