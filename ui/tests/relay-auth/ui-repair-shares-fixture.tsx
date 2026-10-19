import React, { useState } from 'react';
import { createRoot } from 'react-dom/client';
import { ShareModalV2 } from '../../src/app-v2/components/shared/ShareModalV2';
import { createShare } from '../../src/app-v2/lib/shareApi';
import '../../src/app-v2/styles/v2-theme.css';

const nodeId = 'A'.repeat(64);
const item = { id: 'selected-file', path: 'Shared/docs', name: 'docs', isDirectory: true, size: 0 };

function Fixture() {
  const [open, setOpen] = useState(true);
  const mode = new URLSearchParams(window.location.search).get('mode');
  return <>
    <button onClick={() => setOpen(true)}>Open share dialog</button>
    <ShareModalV2 item={item} isOpen={open} onClose={() => setOpen(false)} connectCode={nodeId}
      onCreateShare={async params => {
        if (mode === 'reject') throw new Error('Share creation was denied.');
        if (mode === 'link') return `${window.location.origin}/#/share/${'S'.repeat(43)}?nodeId=${nodeId}&v=1`;
        return createShare(params, { nodeId, request: (path: string, init: RequestInit) => fetch(path, init) });
      }} />
  </>;
}

createRoot(document.getElementById('root')!).render(<Fixture />);
