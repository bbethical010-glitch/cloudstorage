/**
 * Internal links go through here, so the site works at a domain's root ("/", the default) and under a sub-path such
 * as a GitHub Pages project site ("SITE_BASE=/enablit/ npm run build"). Paths are written from the site root: "/privacy/".
 */
const BASE = import.meta.env.BASE_URL.replace(/\/$/, '');
export const link = (path: string) => `${BASE}${path}`;
