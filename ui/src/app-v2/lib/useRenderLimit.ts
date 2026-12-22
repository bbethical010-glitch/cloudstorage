import { useEffect, useRef, useState } from 'react';

/**
 * Draws a long list in steps: the first [step] items, then [step] more each time the end comes into view (or the
 * "Show more" button is pressed). A 3 000-file folder otherwise put tens of thousands of elements on the page at once.
 * Search and selection still work on the whole list; only drawing is stepped.
 */
export function useRenderLimit(total: number, step = 240) {
  const [limit, setLimit] = useState(step);
  const sentinel = useRef<HTMLDivElement | null>(null);
  const more = () => setLimit(current => Math.min(total, current + step));
  useEffect(() => {
    const node = sentinel.current;
    if (!node || limit >= total || typeof IntersectionObserver === 'undefined') return;
    const observer = new IntersectionObserver(entries => { if (entries.some(entry => entry.isIntersecting)) more(); }, { rootMargin: '600px' });
    observer.observe(node);
    return () => observer.disconnect();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [limit, total]);
  return { limit: Math.min(limit, total), hidden: Math.max(0, total - limit), more, sentinel };
}
