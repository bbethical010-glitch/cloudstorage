// Isolated entry point; mounts the live share page itself, not a copy of its logic.
import React from 'react';
import { createRoot } from 'react-dom/client';
import { HashRouter, Route, Routes } from 'react-router';
import { ShareLandingPageV2 } from '../../src/app-v2/pages/ShareLandingPageV2';

Object.assign(window, {
  mountSharePage() {
    createRoot(document.getElementById('root')!).render(
      <HashRouter><Routes><Route path="/share/:token" element={<ShareLandingPageV2 />} /></Routes></HashRouter>);
  },
});
