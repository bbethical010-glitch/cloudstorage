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
  mountV2SettingsWithShares() {
    sessionStorage.setItem('node_role', 'OWNER');
    window.dispatchEvent(new Event('esc-role-change'));
    const token = 'S'.repeat(43);
    root.render(<SettingsViewV2
      shares={[{ token, path: 'Shared/report.txt', isDirectory: false, permission: 'READ_ONLY', passwordProtected: true,
        createdAt: Date.now() - 1000, expiresAt: Date.now() + 3_600_000,
        shareUrl: `${location.origin}/#/share/${token}?nodeId=${'A'.repeat(64)}&v=1` }]}
      sharesState={{ status: 'success', data: [] }}
      onRevokeShare={async () => { (window as any).revokedShare = true; }}
      request={async path => new Response(path === '/api/vault/metadata' ? JSON.stringify({ status: 'UNCONFIGURED' }) : '{}',
        { status: 200, headers: { 'Content-Type': 'application/json' } })}
    />);
  },
  mountV2SettingsWithCorruptVault() {
    sessionStorage.setItem('node_role', 'OWNER');
    window.dispatchEvent(new Event('esc-role-change'));
    root.render(<SettingsViewV2
      request={async () => new Response(JSON.stringify({ status: 'CORRUPT', error: 'VAULT_METADATA_CORRUPT' }),
        { status: 503, headers: { 'Content-Type': 'application/json' } })}
    />);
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
