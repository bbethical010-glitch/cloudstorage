import { StrictMode } from 'react';
import { renderToString } from 'react-dom/server';
import { Site, type Page } from './Site';

/** Build-time only: renders a page to HTML for scripts/prerender.mjs. */
export function render(page: Page): string {
  return renderToString(<StrictMode><Site page={page} /></StrictMode>);
}
