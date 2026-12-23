import React from 'react';
import ReactDOM from 'react-dom/client';
import AppV2 from './AppV2';
import { PageProblemV2 } from './app-v2/components/states/PageProblemV2';
import { BootScreenV2 } from './app-v2/components/states/BootScreenV2';

const rootEl = document.getElementById('root');
if (rootEl) {
  ReactDOM.createRoot(rootEl).render(
    <React.StrictMode>
      <PageProblemV2>
        <AppV2 />
      </PageProblemV2>
      <BootScreenV2 />
    </React.StrictMode>
  );
}
