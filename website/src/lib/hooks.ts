import { useCallback, useSyncExternalStore } from 'react';

/** Server render and the first client paint assume the query fails; the real value lands right after hydration. */
export function useMediaQuery(query: string): boolean {
  const subscribe = useCallback((onChange: () => void) => {
    const list = window.matchMedia(query);
    list.addEventListener('change', onChange);
    return () => list.removeEventListener('change', onChange);
  }, [query]);
  return useSyncExternalStore(subscribe, () => window.matchMedia(query).matches, () => false);
}

export const useReducedMotion = () => useMediaQuery('(prefers-reduced-motion: reduce)');

const never = () => () => {};
/** False on the server and while hydrating, true right after: lets entrances start once, with the right timing. */
export const useHydrated = () => useSyncExternalStore(never, () => true, () => false);

export const EASE_OUT = [0.22, 1, 0.36, 1] as const;
