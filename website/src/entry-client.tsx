import { StrictMode } from 'react';
import { createRoot, hydrateRoot } from 'react-dom/client';
import '@fontsource/inter/latin-400.css';
import '@fontsource/inter/latin-500.css';
import '@fontsource/inter/latin-600.css';
import '@fontsource/inter/latin-700.css';
import '@fontsource/space-grotesk/latin-500.css';
import '@fontsource/space-grotesk/latin-600.css';
import '@fontsource/space-grotesk/latin-700.css';
import '@fontsource/anton/latin-400.css';
import '@fontsource/roboto-mono/latin-500.css';
import './styles/site.css';
import './lib/boot';
import { revealOnScroll } from './lib/reveal';
import { Site, type Page } from './Site';

const root = document.getElementById('root')!;
const page = (document.documentElement.dataset.page || 'index') as Page;
const app = <StrictMode><Site page={page} /></StrictMode>;

// Built pages arrive prerendered (scripts/prerender.mjs) and are hydrated; the dev server renders from scratch.
if (root.firstElementChild) hydrateRoot(root, app);
else createRoot(root).render(app);

// After React has taken over the page, and the fonts have settled where things are.
void document.fonts.ready.then(() => requestAnimationFrame(revealOnScroll));
