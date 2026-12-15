import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { App } from './App';
import './styles.css';

// Apply the saved light/dark choice before the first render, so sign-in follows it too (the shell's toggle saves it
// as 'esc-theme'; 'system' or nothing follows the device). No inline script: the CSP forbids it.
try {
  const saved = localStorage.getItem('esc-theme');
  if (saved === 'light' || saved === 'dark') document.documentElement.setAttribute('data-theme', saved);
} catch {
  // Storage blocked: follow the device setting.
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
