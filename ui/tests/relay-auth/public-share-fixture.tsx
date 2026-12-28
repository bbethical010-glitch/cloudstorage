// Isolated entry point; mounts the live share page and share dialog (what AppV2 ships), not copies of their logic.
// The list of links is tested in the real console: its loading and stopping live in WebConsoleV2.
import React from 'react';
import { createRoot } from 'react-dom/client';
import { HashRouter, Route, Routes } from 'react-router';
import { ShareLandingPageV2 } from '../../src/app-v2/pages/ShareLandingPageV2';
import { ShareModalV2 } from '../../src/app-v2/components/shared/ShareModalV2';
import { createShare } from '../../src/app-v2/lib/shareApi';

const root = createRoot(document.getElementById('root')!);
const item = { id: 'shared-docs', path: 'Shared/docs', name: 'docs', isDirectory: true, size: 0 };
let renderKey = 0;
Object.assign(window, {
  mountPublicShare(baseUrl?: string) {
    root.render(<HashRouter key={++renderKey}><Routes><Route path="/share/:token" element={<ShareLandingPageV2 baseUrl={baseUrl} />} /></Routes></HashRouter>);
  },
  mountShareCreation(nodeId: string) {
    root.render(<ShareModalV2 key={++renderKey} item={item} isOpen connectCode={nodeId}
      onClose={() => root.render(<p>Share dialog closed</p>)}
      onCreateShare={params => createShare(params, { nodeId, request: (path, init) => fetch(path, init) })} />);
  },
});
