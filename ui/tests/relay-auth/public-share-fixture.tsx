// Isolated entry point; mounts the actual production components, not copies of their logic.
import React from 'react';
import { createRoot } from 'react-dom/client';
import { HashRouter, Route, Routes } from 'react-router';
import { ShareLandingPage } from '../../src/app/pages/ShareLandingPage';
import ShareModal from '../../src/app/components/web/components/ShareModal';
import ShareManager from '../../src/app/components/web/components/ShareManager';

const root = createRoot(document.getElementById('root')!);
let renderKey = 0;
Object.assign(window, {
  mountPublicShare(baseUrl?: string) {
    root.render(<HashRouter key={++renderKey}><Routes><Route path="/share/:token" element={<ShareLandingPage baseUrl={baseUrl} />} /></Routes></HashRouter>);
  },
  mountShareManagement() {
    sessionStorage.setItem('node_role', 'MANAGER');
    root.render(<ShareManager key={++renderKey} baseUrl="" getHeaders={() => ({ 'X-Node-Id': 'synthetic-node', 'X-Session-Token': 'synthetic-manager-session' })} />);
  },
  mountShareCreation(nodeId: string) {
    root.render(<ShareModal key={++renderKey} baseUrl="" path="Shared/docs"
      getHeaders={() => ({ 'X-Node-Id': nodeId, 'X-Session-Token': 'synthetic-manager-session' })}
      onClose={() => root.render(<p>Share dialog closed</p>)} />);
  },
});
