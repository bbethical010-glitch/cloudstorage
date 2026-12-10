import { useCallback, useEffect, useRef, useState } from 'react';

export class ApiError extends Error {
  constructor(
    public status: number,
    public code: string,
    message?: string,
  ) {
    super(message ?? code);
  }
}

type StepUpHandler = () => Promise<boolean>;
let stepUpHandler: StepUpHandler | null = null;
let unauthorizedHandler: (() => void) | null = null;

export function setStepUpHandler(handler: StepUpHandler | null) {
  stepUpHandler = handler;
}
export function setUnauthorizedHandler(handler: (() => void) | null) {
  unauthorizedHandler = handler;
}

export async function api<T>(path: string, init: { method?: string; body?: unknown } = {}): Promise<T> {
  const method = init.method ?? (init.body === undefined ? 'GET' : 'POST');
  const send = () =>
    fetch(`/api${path}`, {
      method,
      credentials: 'same-origin',
      headers: init.body === undefined ? { accept: 'application/json' } : { accept: 'application/json', 'content-type': 'application/json' },
      body: init.body === undefined ? undefined : JSON.stringify(init.body),
    });

  let res = await send();
  let json = await res.json().catch(() => null);

  // Sensitive changes need a fresh passkey confirmation; ask, then retry once.
  if (res.status === 403 && json?.error === 'step_up_required' && stepUpHandler) {
    if (await stepUpHandler()) {
      res = await send();
      json = await res.json().catch(() => null);
    } else {
      throw new ApiError(403, 'step_up_cancelled', 'Confirmation was cancelled.');
    }
  }
  if (res.status === 401 && !path.startsWith('/auth/')) unauthorizedHandler?.();
  if (!res.ok) throw new ApiError(res.status, json?.error ?? 'request_failed', json?.message ?? describe(json?.error, res.status));
  return json as T;
}

function describe(code: string | undefined, status: number): string {
  switch (code) {
    case 'not_signed_in':
      return 'Your session ended. Sign in again.';
    case 'rate_limited':
      return 'Too many attempts. Try again later.';
    case 'bad_origin':
      return 'Request refused: it did not come from this dashboard.';
    default:
      return status >= 500 ? 'The control service had a problem. Try again.' : `Request failed (${code ?? status}).`;
  }
}

export interface Loadable<T> {
  data: T | null;
  error: ApiError | null;
  loading: boolean;
  refetching: boolean;
  reload: () => void;
}

/** Fetches on mount and when `path` changes; keeps the previous data while reloading. */
export function useApi<T>(path: string | null, intervalMs?: number): Loadable<T> {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<ApiError | null>(null);
  const [loading, setLoading] = useState(Boolean(path));
  const [refetching, setRefetching] = useState(false);
  const [tick, setTick] = useState(0);
  const hasData = useRef(false);

  useEffect(() => {
    if (!path) return;
    let cancelled = false;
    if (hasData.current) setRefetching(true);
    else setLoading(true);
    api<T>(path)
      .then((d) => {
        if (cancelled) return;
        hasData.current = true;
        setData(d);
        setError(null);
      })
      .catch((e: unknown) => {
        if (!cancelled) setError(e instanceof ApiError ? e : new ApiError(0, 'network', 'Could not reach the control service.'));
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
          setRefetching(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [path, tick]);

  useEffect(() => {
    if (!intervalMs) return;
    const id = window.setInterval(() => {
      if (document.visibilityState === 'visible') setTick((t) => t + 1);
    }, intervalMs);
    return () => window.clearInterval(id);
  }, [intervalMs]);

  const reload = useCallback(() => setTick((t) => t + 1), []);
  return { data, error, loading, refetching, reload };
}
