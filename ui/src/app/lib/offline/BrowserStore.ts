/** A request's success is not a transaction commit. All durable writes use this boundary. */
export class BrowserStore {
  private opening: Promise<IDBDatabase> | null = null;
  constructor(private name: string, private version: number, private storeName: string,
    private upgrade: (db: IDBDatabase, tx: IDBTransaction, oldVersion: number) => void) {}

  private open(): Promise<IDBDatabase> {
    if (this.opening) return this.opening;
    const opening = new Promise<IDBDatabase>((resolve, reject) => {
      let abandoned = false;
      let request: IDBOpenDBRequest;
      try { request = indexedDB.open(this.name, this.version); }
      catch (error) { reject(error); return; }
      request.onupgradeneeded = event => this.upgrade(request.result, request.transaction!, event.oldVersion);
      request.onerror = () => reject(request.error ?? new Error('Browser storage unavailable.'));
      request.onblocked = () => { abandoned = true; reject(new Error('Close other older app tabs, then retry browser storage.')); };
      request.onsuccess = () => {
        const db = request.result;
        if (abandoned) { db.close(); return; }
        db.onversionchange = () => { db.close(); this.opening = null; };
        resolve(db);
      };
    });
    this.opening = opening;
    void opening.catch(() => { if (this.opening === opening) this.opening = null; });
    return opening;
  }

  async transaction<T>(mode: IDBTransactionMode,
    work: (store: IDBObjectStore, result: (value: T) => void, fail: (error: unknown) => void) => void): Promise<T> {
    const db = await this.open();
    return new Promise<T>((resolve, reject) => {
      let tx: IDBTransaction;
      try { tx = db.transaction(this.storeName, mode); }
      catch (error) { this.opening = null; reject(error); return; }
      let value: T;
      let failure: unknown;
      const fail = (error: unknown) => { failure = error; try { tx.abort(); } catch { reject(error); } };
      tx.oncomplete = () => resolve(value);
      tx.onabort = () => reject(failure ?? tx.error ?? new Error('Browser storage transaction was aborted.'));
      tx.onerror = () => { failure ??= tx.error; };
      try { work(tx.objectStore(this.storeName), result => { value = result; }, fail); }
      catch (error) { fail(error); }
    });
  }
}

export function storageMessage(error: unknown): string {
  if (error instanceof DOMException && error.name === 'QuotaExceededError') {
    return 'Browser storage is full. Nothing was queued. Free local queue space or reselect files when online.';
  }
  return error instanceof Error ? error.message : 'Browser storage is unavailable. Nothing was durably saved; reselect files when online.';
}
