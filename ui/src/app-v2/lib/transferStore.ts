import { useSyncExternalStore } from 'react';

export type TransferStatus =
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
}

export const IN_FLIGHT_TRANSFER_STATES: readonly TransferStatus[] = [
  'starting', 'active', 'verifying', 'cancelling', 'paused',
];

export function isTransferInFlight(status: TransferStatus): boolean {
  return IN_FLIGHT_TRANSFER_STATES.includes(status);
}

export function transferStatusLabel(status: TransferStatus): string {
  switch (status) {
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
  starting: ['active', 'verifying', 'cancelling', 'completed', 'failed', 'cancelled', 'ambiguous', 'paused'],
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

  subscribe = (listener: () => void): (() => void) => {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  };

  getSnapshot = (): readonly TransferRecord[] => this.snapshot;

  setScope(scope: TransferSessionScope | null): void {
    if (sameSession(this.scope, scope)) return;
    this.scope = scope;
    this.records.clear();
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

  clearHistory(): void {
    for (const [id, record] of this.records) {
      if (!isTransferInFlight(record.status)) this.records.delete(id);
    }
    this.publish();
  }

  private publish(): void {
    this.snapshot = [...this.records.values()].sort((left, right) => right.timestamp - left.timestamp);
    this.listeners.forEach(listener => listener());
  }
}

export const transferStore = new AuthoritativeTransferStore();

export function useTransferRecords(): readonly TransferRecord[] {
  return useSyncExternalStore(transferStore.subscribe, transferStore.getSnapshot, transferStore.getSnapshot);
}
