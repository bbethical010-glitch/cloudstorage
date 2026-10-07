// Test entry point only; mounts production components/hooks without copying their logic.
import React from 'react';
import { createRoot } from 'react-dom/client';
import NodesPanel from '../../src/app/components/web/NodesPanel';
import { useWebRTC } from '../../src/app/hooks/useWebRTC';

const root = createRoot(document.getElementById('root')!);
function TurnProbe({ nodeId }: { nodeId: string }) {
  const { reconnect } = useWebRTC({ relayUrl: location.origin, shareCode: nodeId });
  return <button onClick={reconnect}>Reconnect</button>;
}

Object.assign(window, {
  mountPanel(nodeId: string) { root.render(<NodesPanel nodeId={nodeId} />); },
  mountTurn(nodeId: string) { root.render(<TurnProbe nodeId={nodeId} />); },
});
