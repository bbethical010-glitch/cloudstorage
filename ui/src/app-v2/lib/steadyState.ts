import { useEffect, useRef, useState } from 'react';
import type { ConsoleConnection, WeatherState } from './weather';

/**
 * What the console shows about the phone should not flicker. During a transfer the raw signals bounce:
 * one slow request reads as "offline", the next one as "relay"; "busy" drops to "on" between two files.
 * Getting better shows at once; getting worse shows only once it has lasted. States the person must act on
 * (sign in again, folder missing) always show at once.
 */
export const STEADY_DROP_MS = 5000;
export const STEADY_BUSY_MS = 3000;

const GOOD_CONNECTION: ReadonlySet<ConsoleConnection> = new Set(['direct', 'relay']);
const SOFT_WEATHER_DROP: ReadonlySet<WeatherState> = new Set(['waiting', 'off', 'offline', 'starting', 'local']);

/** How long [to] must last before it replaces [from] in the connection line. */
export function connectionHoldMs(from: ConsoleConnection, to: ConsoleConnection): number {
  return GOOD_CONNECTION.has(from) && !GOOD_CONNECTION.has(to) ? STEADY_DROP_MS : 0;
}

/** How long [to] must last before it replaces [from] in the weather. */
export function weatherHoldMs(from: WeatherState, to: WeatherState): number {
  if (from === 'busy' && to === 'on') return STEADY_BUSY_MS;
  if ((from === 'on' || from === 'busy') && SOFT_WEATHER_DROP.has(to)) return STEADY_DROP_MS;
  return 0;
}

/**
 * The shown value: follows [raw] at once when [holdMs] says 0, otherwise only after [raw] has stayed away from
 * the shown value for that long. A raw value that comes back in time is never shown as having left.
 */
export function useSteadyValue<T>(raw: T, holdMs: (from: T, to: T) => number): T {
  const [shown, setShown] = useState(raw);
  const holdRef = useRef(holdMs);
  holdRef.current = holdMs;
  // When the raw value first left the shown one; kept while it moves between other values.
  const leftAt = useRef<number | null>(null);

  const immediate = !Object.is(raw, shown) && holdMs(shown, raw) <= 0;

  useEffect(() => {
    if (Object.is(raw, shown)) {
      leftAt.current = null;
      return;
    }
    const wait = holdRef.current(shown, raw);
    if (wait <= 0) {
      leftAt.current = null;
      setShown(raw);
      return;
    }
    const now = Date.now();
    if (leftAt.current === null) leftAt.current = now;
    const timer = window.setTimeout(() => {
      leftAt.current = null;
      setShown(raw);
    }, Math.max(0, leftAt.current + wait - now));
    return () => window.clearTimeout(timer);
  }, [raw, shown]);

  return immediate ? raw : shown;
}
