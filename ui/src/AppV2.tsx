import React from 'react';
import { HashRouter, Routes, Route } from 'react-router';
import './app-v2/styles/v2-theme.css';
import { WebConsoleV2 } from './app-v2/pages/WebConsoleV2';
import { ShareLandingPageV2 } from './app-v2/pages/ShareLandingPageV2';

export default function AppV2() {
  return (
    <HashRouter>
      <Routes>
        <Route path="/share/:token" element={<ShareLandingPageV2 />} />
        <Route path="/console/:shareCode" element={<WebConsoleV2 />} />
        <Route path="/*" element={<WebConsoleV2 />} />
      </Routes>
    </HashRouter>
  );
}
