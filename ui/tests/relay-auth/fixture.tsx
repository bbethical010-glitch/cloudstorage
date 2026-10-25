// Test entry point only; mounts production components/hooks without copying their logic.
import React from 'react';
import { createRoot } from 'react-dom/client';
import { HashRouter, Route, Routes } from 'react-router';
import NodesPanel from '../../src/app/components/web/NodesPanel';
import { useWebRTC } from '../../src/app/hooks/useWebRTC';
import { DashboardScreen, ProfilesScreen, SettingsScreen, VaultVisualScreen } from '../../src/app/components/web/WebConsole';
import SyncDashboard from '../../src/app/components/web/components/SyncDashboard';
import WebConsole from '../../src/app/components/web/WebConsole';
import { SettingsViewV2 } from '../../src/app-v2/components/settings/SettingsViewV2';

const root = createRoot(document.getElementById('root')!);
let consoleRenderKey = 0;
function TurnProbe({ nodeId }: { nodeId: string }) {
  const { reconnect } = useWebRTC({ relayUrl: location.origin, shareCode: nodeId });
  return <button onClick={reconnect}>Reconnect</button>;
}

Object.assign(window, {
  mountPanel(nodeId: string) { root.render(<NodesPanel nodeId={nodeId} />); },
  mountTurn(nodeId: string) { root.render(<TurnProbe nodeId={nodeId} />); },
  mountVault() { root.render(<VaultVisualScreen baseUrl={location.origin} role="OWNER" onOpen={() => {}} />); },
  mountSettings(transportMode: 'P2P' | 'Relay fallback' | 'Connecting' = 'Relay fallback') {
    root.render(<SettingsScreen isNodePublic={false} canTogglePublic={false} onTogglePublic={() => {}} onLogout={() => {}} transportMode={transportMode} />);
  },
  mountV2Settings(state: 'loading' | 'error' = 'error') {
    root.render(<SettingsViewV2 requestState={state === 'loading'
      ? { status: 'loading' }
      : { status: 'error', errorKind: 'storage-disconnected', message: 'Storage information is unavailable.' }} />);
  },
  mountDashboard() {
    root.render(<DashboardScreen storage={{}} usedPct={0} activeTransferName="" activeTransferPct={null} transportMode="Relay fallback" />);
  },
  mountProfiles() { root.render(<ProfilesScreen baseUrl={location.origin} canCreate={true} role="OWNER" />); },
  mountSync() { root.render(<SyncDashboard baseUrl={location.origin} getHeaders={() => ({ 'X-Session-Token': 'synthetic-session' })} />); },
  mountConsole() {
    root.render(<HashRouter key={++consoleRenderKey}><Routes><Route path="/console/:shareCode" element={<WebConsole />} /></Routes></HashRouter>);
  },
});
