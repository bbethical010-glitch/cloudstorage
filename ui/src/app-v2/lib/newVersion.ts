import { useEffect, useState } from 'react';

const EVERY_MS = 5 * 60_000;
const AT_MOST_EVERY_MS = 30_000;
/** The built script's name changes with every release. The dev server has none, and there this never says anything. */
const BUILT = /assets\/(index-[\w-]+\.js)/;

/**
 * True once the server hands out a newer console than the one running here. A tab left open keeps its old code for days,
 * and then shows errors that are long fixed (2026-12-23: "Failed to move items" after the fix was live). Looked at when
 * the person comes back to the tab, and every few minutes while they stay.
 */
export function useNewVersion(): boolean {
  const [newer, setNewer] = useState(false);
  useEffect(() => {
    const mine = [...document.scripts].map(script => BUILT.exec(script.src)?.[1]).find(Boolean);
    if (!mine || newer) return undefined;
    let last = Date.now();
    let gone = false;
    const look = async () => {
      if (document.visibilityState !== 'visible' || Date.now() - last < AT_MOST_EVERY_MS) return;
      last = Date.now();
      try {
        const response = await fetch(window.location.pathname, { cache: 'no-store', headers: { Accept: 'text/html' } });
        const now = response.ok ? BUILT.exec(await response.text())?.[1] : undefined;
        if (!gone && now && now !== mine) setNewer(true);
      } catch { /* Offline: the next look will tell. */ }
    };
    const timer = window.setInterval(() => void look(), EVERY_MS);
    const back = () => void look();
    window.addEventListener('focus', back);
    document.addEventListener('visibilitychange', back);
    return () => { gone = true; window.clearInterval(timer); window.removeEventListener('focus', back); document.removeEventListener('visibilitychange', back); };
  }, [newer]);
  return newer;
}
