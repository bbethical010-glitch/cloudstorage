import { create } from 'zustand';
import { P2PTransport } from '../hooks/p2pTransport';
import { RelayTransport } from '../lib/p2p/RelayTransport';

export type P2PConnectionState = 'disconnected' | 'connecting' | 'signaling' | 'ice-gathering' | 'dc-opening' | 'connected' | 'fallback' | 'failed';

interface WebRTCState {
  connectionState: P2PConnectionState;
  isReady: boolean;
  isDataChannelReady: boolean;
  iceServers: RTCIceServer[];
  transport: P2PTransport | null;
  relayTransport: RelayTransport | null;

  setConnectionState: (state: P2PConnectionState) => void;
  setIsReady: (isReady: boolean) => void;
  setIsDataChannelReady: (isDataChannelReady: boolean) => void;
  setIceServers: (servers: RTCIceServer[]) => void;
  setTransport: (transport: P2PTransport) => void;
  setRelayTransport: (relayTransport: RelayTransport) => void;
  reset: () => void;
}

export const useWebRTCStore = create<WebRTCState>((set) => ({
  connectionState: 'disconnected',
  isReady: false,
  isDataChannelReady: false,
  iceServers: [],
  transport: null,
  relayTransport: null,

  setConnectionState: (connectionState) => set({ connectionState }),
  setIsReady: (isReady) => set({ isReady }),
  setIsDataChannelReady: (isDataChannelReady) => set({ isDataChannelReady }),
  setIceServers: (iceServers) => set({ iceServers }),
  setTransport: (transport) => set({ transport }),
  setRelayTransport: (relayTransport) => set({ relayTransport }),
  reset: () => set({
    connectionState: 'disconnected',
    isReady: false,
    isDataChannelReady: false,
    iceServers: [],
    transport: null,
    relayTransport: null,
  }),
}));
