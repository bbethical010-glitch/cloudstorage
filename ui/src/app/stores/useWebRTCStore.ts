import { create } from 'zustand';
import { devtools } from 'zustand/middleware';
import type { P2PTransport } from '../hooks/p2pTransport';
import type { RelayTransport } from '../hooks/p2pTransport';
import type { P2PConnectionState } from '../hooks/useWebRTC';

interface WebRTCState {
  connectionState: P2PConnectionState;
  isReady: boolean;
  isDataChannelReady: boolean;
  transport: P2PTransport | null;
  relayTransport: RelayTransport | null;
  iceServers: any[];
  
  setConnectionState: (state: P2PConnectionState) => void;
  setIsReady: (isReady: boolean) => void;
  setIsDataChannelReady: (isReady: boolean) => void;
  setTransport: (transport: P2PTransport | null) => void;
  setRelayTransport: (transport: RelayTransport | null) => void;
  setIceServers: (servers: any[]) => void;
  resetState: () => void;
}

const initialState = {
  connectionState: 'idle' as P2PConnectionState,
  isReady: false,
  isDataChannelReady: false,
  transport: null,
  relayTransport: null,
  iceServers: [],
};

export const useWebRTCStore = create<WebRTCState>()(
  devtools(
    (set) => ({
      ...initialState,
      setConnectionState: (state) => set({ connectionState: state }, false, 'WebRTC/setConnectionState'),
      setIsReady: (isReady) => set({ isReady }, false, 'WebRTC/setIsReady'),
      setIsDataChannelReady: (isReady) => set({ isDataChannelReady: isReady }, false, 'WebRTC/setIsDataChannelReady'),
      setTransport: (transport) => set({ transport }, false, 'WebRTC/setTransport'),
      setRelayTransport: (transport) => set({ relayTransport: transport }, false, 'WebRTC/setRelayTransport'),
      setIceServers: (servers) => set({ iceServers: servers }, false, 'WebRTC/setIceServers'),
      resetState: () => set(initialState, false, 'WebRTC/resetState'),
    }),
    { name: 'WebRTCStore' }
  )
);
