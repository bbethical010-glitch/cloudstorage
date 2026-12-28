/**
 * useWebRTC — React hook for WebRTC peer-to-peer connections
 * 
 * This hook manages the entire WebRTC lifecycle:
 * 1. Opens a signaling WebSocket to the relay server
 * 2. Creates an RTCPeerConnection with STUN servers for NAT traversal
 * 3. Creates an RTCDataChannel for API communication
 * 4. Exchanges SDP offer/answer and ICE candidates via the relay
 * 5. Exposes a P2PTransport instance for making API requests
 *
 * NAT Traversal (STUN):
 * The browser and Android device are typically behind NAT routers, which
 * means they don't know their own public IP/port. STUN servers help both
 * sides discover their public-facing network address. Once both peers know
 * each other's public address, they can establish a direct UDP connection
 * that bypasses the relay entirely.
 */

import { useEffect, useRef, useCallback, useMemo } from 'react';
import { P2PTransport } from './p2pTransport';
import { nextDirectRetryDelay } from '../lib/p2p/directRetryPolicy';
import { RelayTransport } from '../lib/p2p/RelayTransport';
import { useWebRTCStore } from '../stores/useWebRTCStore';
import { consoleFetch } from "../lib/apiUtils";
import { toWebSocketUrl } from "../lib/endpointContract";

export type P2PConnectionState = 'disconnected' | 'connecting' | 'signaling' | 'ice-gathering' | 'dc-opening' | 'connected' | 'fallback' | 'failed';

// Fix 4: Agent online/offline status event
export type AgentStatus = { agentOnline: boolean };

interface UseWebRTCOptions {
  relayUrl: string;
  shareCode: string;
  enabled?: boolean;
}

interface UseWebRTCReturn {
  reconnect: () => void;
}

/** A socket that held this long was fine: losing it later is a new event, not one more failure in a row. */
const STEADY_SOCKET_MS = 60_000;
/** Longest wait between two tries to reach the relay again; a page nobody looks at asks less often. */
const RECONNECT_MAX_MS = 30_000;
const RECONNECT_HIDDEN_MS = 5 * 60_000;

const FALLBACK_ICE_SERVERS: RTCIceServer[] = [{ urls: 'stun:stun.l.google.com:19302' }];

/** Says in the console whether the direct link really is direct or goes over TURN. The phone counts the bytes of each. */
async function logRoute(pc: RTCPeerConnection): Promise<void> {
  try {
    const stats = new Map<string, any>();
    (await pc.getStats()).forEach((entry: any) => stats.set(entry.id, entry));
    const all = [...stats.values()];
    const pair = stats.get(all.find(entry => entry.type === 'transport')?.selectedCandidatePairId)
      ?? all.find(entry => entry.type === 'candidate-pair' && entry.nominated && entry.state === 'succeeded');
    const ends = [stats.get(pair?.localCandidateId)?.candidateType, stats.get(pair?.remoteCandidateId)?.candidateType];
    console.info(`[ROUTE] the direct link ${ends.includes('relay') ? 'uses TURN' : ends.every(Boolean) ? 'is direct' : 'has an unknown route'} (${ends.join(', ')})`);
  } catch { /* only a note for tests */ }
}

export function useWebRTC({ relayUrl, shareCode, enabled = true }: UseWebRTCOptions): UseWebRTCReturn {
  const connectionState = useWebRTCStore(state => state.connectionState);
  const isReady = useWebRTCStore(state => state.isReady);
  const isDataChannelReady = useWebRTCStore(state => state.isDataChannelReady);
  const setConnectionState = useWebRTCStore(state => state.setConnectionState);
  const setIsReady = useWebRTCStore(state => state.setIsReady);
  const setIsDataChannelReady = useWebRTCStore(state => state.setIsDataChannelReady);
  const setIceServers = useWebRTCStore(state => state.setIceServers);

  const iceServersRef = useRef<RTCIceServer[]>([]);

  const turnRequestRef = useRef<AbortController | null>(null);

  const transportRef = useRef<P2PTransport>(new P2PTransport());
  const relayTransportRef = useRef<RelayTransport>(new RelayTransport());
  const pcRef = useRef<RTCPeerConnection | null>(null);
  const wsRef = useRef<WebSocket | null>(null);
  const dcRef = useRef<RTCDataChannel | null>(null);
  const controlDcRef = useRef<RTCDataChannel | null>(null);
  const heartbeatIntervalRef = useRef<any>(null);
  const cancelledRef = useRef(false);
  const connectionAttemptRef = useRef(0);
  // Fix 5: Auto-reconnect tracking
  const autoReconnectTimerRef = useRef<any>(null);
  const reconnectBackoffRef = useRef(1000);
  const scheduleReconnectRef = useRef<() => void>(() => {});
  const reconnectRef = useRef<number>(0);
  // Bounded direct retries after a fallback to the relay (see directRetryPolicy).
  const directFailuresRef = useRef(0);
  const directRetryTimerRef = useRef<any>(null);
  const iceRestartedRef = useRef(false);
  const startNewSessionRef = useRef<((ws: WebSocket, attemptId: number) => Promise<void>) | null>(null);
  const connectionStateRef = useRef<P2PConnectionState>(connectionState);

  // Strict Stage Timeouts
  const sessionStartedRef = useRef(false);
  const initTimeoutRef = useRef<any | null>(null);
  const offerTimeoutRef = useRef<any | null>(null);
  const iceTimeoutRef = useRef<any | null>(null);
  const dcTimeoutRef = useRef<any | null>(null);

  const iceCandidateQueueRef = useRef<RTCIceCandidateInit[]>([]);

  useEffect(() => {
    connectionStateRef.current = connectionState;
  }, [connectionState]);

  // Fetch ICE servers from the relay server using the session token
  const fetchIceServers = useCallback(async (signal: AbortSignal): Promise<RTCIceServer[]> => {
    try {
      const sessionToken = sessionStorage.getItem('node_session_token');
      if (!sessionToken) {
        console.warn('[ICE_DEBUG] No session token available, using fallback STUN servers');
        return FALLBACK_ICE_SERVERS;
      }

      const response = await consoleFetch(`${relayUrl.replace(/\/$/, '')}/api/turn-credentials`, {
        method: 'GET',
        signal,
        headers: {
          'X-Session-Token': sessionToken,
          'X-Node-Id': shareCode
        }
      });

      if (!response.ok) {
        console.warn('[ICE_DEBUG] TURN credential fetch failed:', response.status);
        return FALLBACK_ICE_SERVERS;
      }

      const iceServers = await response.json();
      if (signal.aborted || sessionStorage.getItem('node_session_token') !== sessionToken) return FALLBACK_ICE_SERVERS;
      if (Array.isArray(iceServers) && iceServers.length > 0) {
        console.log('[ICE_DEBUG] Successfully fetched TURN servers:', iceServers.length);
        return iceServers;
      } else {
        console.warn('[ICE_DEBUG] Invalid TURN servers response, using fallback');
        return FALLBACK_ICE_SERVERS;
      }
    } catch (error) {
      console.warn('[ICE_DEBUG] Error fetching TURN credentials:', error);
      return FALLBACK_ICE_SERVERS;
    }
  }, [relayUrl, shareCode]);

  const clearAllTimeouts = useCallback(() => {
    if (initTimeoutRef.current) { clearTimeout(initTimeoutRef.current); initTimeoutRef.current = null; }
    if (offerTimeoutRef.current) { clearTimeout(offerTimeoutRef.current); offerTimeoutRef.current = null; }
    if (iceTimeoutRef.current) { clearTimeout(iceTimeoutRef.current); iceTimeoutRef.current = null; }
    if (dcTimeoutRef.current) { clearTimeout(dcTimeoutRef.current); dcTimeoutRef.current = null; }
  }, []);

  const clearDirectRetry = useCallback(() => {
    if (directRetryTimerRef.current) { clearTimeout(directRetryTimerRef.current); directRetryTimerRef.current = null; }
  }, []);

  /** Closes only the peer connection and its channels; the signalling socket also carries relay traffic. */
  const closePeer = useCallback(() => {
    if (dcRef.current) {
      dcRef.current.onopen = null;
      dcRef.current.onclose = null;
      dcRef.current.close();
      dcRef.current = null;
    }
    if (controlDcRef.current) {
      controlDcRef.current.onopen = null;
      controlDcRef.current.onclose = null;
      controlDcRef.current.onmessage = null;
      controlDcRef.current.close();
      controlDcRef.current = null;
    }
    if (heartbeatIntervalRef.current) {
      clearInterval(heartbeatIntervalRef.current);
      heartbeatIntervalRef.current = null;
    }
    if (pcRef.current) {
      pcRef.current.onicecandidate = null;
      pcRef.current.onconnectionstatechange = null;
      pcRef.current.oniceconnectionstatechange = null;
      pcRef.current.onnegotiationneeded = null;
      pcRef.current.close();
      pcRef.current = null;
    }
    iceCandidateQueueRef.current = [];
    setIsReady(false);
    setIsDataChannelReady(false);
  }, [setIsReady, setIsDataChannelReady]);

  const scheduleDirectRetry = useCallback(() => {
    if (directRetryTimerRef.current) return;
    const ws = wsRef.current;
    // The offer travels over the signalling socket, so a lost one (the laptop slept, the network changed) comes first.
    if (!ws || ws.readyState !== WebSocket.OPEN) { scheduleReconnectRef.current(); return; }
    const delay = nextDirectRetryDelay(directFailuresRef.current);
    directFailuresRef.current += 1;
    if (delay === null) {
      console.warn(`[PC_DEBUG] Direct connection unavailable after ${directFailuresRef.current} attempts; staying on the relay until reconnect.`);
      return;
    }
    const attemptId = connectionAttemptRef.current;
    console.log(`[PC_DEBUG] Retrying the direct connection in ${delay} ms`);
    directRetryTimerRef.current = setTimeout(() => {
      directRetryTimerRef.current = null;
      if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
      if (wsRef.current !== ws || ws.readyState !== WebSocket.OPEN || !sessionStartedRef.current) return;
      void startNewSessionRef.current?.(ws, attemptId);
    }, delay);
  }, []);

  const failAndFallback = useCallback((reason: string) => {
    console.warn(`[PC_DEBUG] HARD_FAIL: ${reason}. Triggering fallbackToRelay().`);
    setConnectionState('fallback');
    clearAllTimeouts();
    // Stop this attempt for good: a failed peer connection left open kept restarting ICE forever.
    closePeer();
    scheduleDirectRetry();
  }, [clearAllTimeouts, closePeer, scheduleDirectRetry]);

  const cleanup = useCallback(() => {
    cancelledRef.current = true;
    turnRequestRef.current?.abort();
    turnRequestRef.current = null;
    window.dispatchEvent(new CustomEvent('connection-failed'));
    clearAllTimeouts();
    // Fix 5: Clear auto-reconnect timer
    if (autoReconnectTimerRef.current) {
      clearTimeout(autoReconnectTimerRef.current);
      autoReconnectTimerRef.current = null;
    }
    clearDirectRetry();

    if (dcRef.current) {
      dcRef.current.onopen = null;
      dcRef.current.onclose = null;
      dcRef.current.close();
      dcRef.current = null;
    }

    if (controlDcRef.current) {
      controlDcRef.current.onopen = null;
      controlDcRef.current.onclose = null;
      controlDcRef.current.onmessage = null;
      controlDcRef.current.close();
      controlDcRef.current = null;
    }

    if (heartbeatIntervalRef.current) {
      clearInterval(heartbeatIntervalRef.current);
      heartbeatIntervalRef.current = null;
    }
    
    if (pcRef.current) {
      pcRef.current.onicecandidate = null;
      pcRef.current.onconnectionstatechange = null;
      pcRef.current.oniceconnectionstatechange = null;
      pcRef.current.close();
      pcRef.current = null;
    }
    
    if (wsRef.current) {
      wsRef.current.onopen = null;
      wsRef.current.onmessage = null;
      wsRef.current.onerror = null;
      wsRef.current.onclose = null;
      wsRef.current.close();
      wsRef.current = null;
    }

    if (transportRef.current?.destroy) transportRef.current.destroy();
    if (relayTransportRef.current?.destroy) relayTransportRef.current.destroy();
    transportRef.current = new P2PTransport();
    relayTransportRef.current = new RelayTransport();
    
    // Update store with new transports so UI can grab them if needed
    useWebRTCStore.getState().setTransport(transportRef.current);
    useWebRTCStore.getState().setRelayTransport(relayTransportRef.current);

    iceCandidateQueueRef.current = [];
    setIsReady(false);
    setIsDataChannelReady(false);
  }, [clearAllTimeouts, clearDirectRetry, setIsReady, setIsDataChannelReady]);

  /** Starts over with a new socket. [keepCount]: the socket was lost, which alone is no reason to try the direct path three more times. */
  const connect = useCallback((keepCount = false) => {
    try {
      if (!enabled || !relayUrl || !shareCode) return;

      cleanup();
      cancelledRef.current = false;
      if (!keepCount) directFailuresRef.current = 0;
      const attemptId = connectionAttemptRef.current + 1;
      connectionAttemptRef.current = attemptId;
      sessionStartedRef.current = false;
      const isCancelled = () => cancelledRef.current || connectionAttemptRef.current !== attemptId;
      setConnectionState('connecting');

      // Hard fail-safe: if the WebSocket doesn't open
      if (initTimeoutRef.current) clearTimeout(initTimeoutRef.current);
      initTimeoutRef.current = setTimeout(() => {
        if (isCancelled()) return;
        if (wsRef.current?.readyState !== WebSocket.OPEN) {
          console.error("WEBRTC_INIT_ERROR: WebSocket never opened.");
          failAndFallback('HARD_INIT_WS_TIMEOUT');
        }
      }, 10000);

      const wsUrl = `${toWebSocketUrl(relayUrl)}/signal/${shareCode.toUpperCase()}`;

      const ws = new WebSocket(wsUrl);
      wsRef.current = ws;
      let openedAt = 0;
      let agentSeen = false;

      ws.onopen = () => {
        if (isCancelled()) return;
        openedAt = Date.now();
        setConnectionState('signaling');
        // Do NOT start session immediately. Wait for 'status' message saying agent is online.
      };

      ws.onmessage = (event) => {
        if (isCancelled()) return;
        if (typeof event.data === 'string') {
          try {
            const msg = JSON.parse(event.data);
            if (
              msg.type === 'response' ||
              msg.type === 'stream-response' ||
              msg.type === 'stream-response-start' ||
              msg.type === 'stream-response-end' ||
              msg.type === 'stream-response-error'
            ) {
              relayTransportRef.current?.handleMessage(event.data);
            } else if (msg.type === 'status') {
              // Fix 4: Agent online/offline status updates
              window.dispatchEvent(new CustomEvent('agent-status', {
                detail: { agentOnline: msg.agentOnline }
              }));
              console.log('[SIGNAL_DEBUG] Agent status:', msg.agentOnline ? 'ONLINE' : 'OFFLINE');
              // Dispatch connection status change for action queue
              window.dispatchEvent(new CustomEvent('p2p-connection-change', { 
                detail: { status: msg.agentOnline ? 'connected' : 'disconnected' } 
              }));
              // Phase 4: Parse Dynamic ICE Servers
              if (msg.iceServers) {
                setIceServers(msg.iceServers);
                iceServersRef.current = msg.iceServers;
              }
              
              if (msg.agentOnline) {
                if (!sessionStartedRef.current) {
                  sessionStartedRef.current = true;
                  // A phone that rejoins is a new chance for a direct path. On a new socket its first word is no news.
                  if (agentSeen) directFailuresRef.current = 0;
                  agentSeen = true;
                  clearDirectRetry();
                  void startNewSession(ws, attemptId);

                }
              } else {
                // Agent offline: wait in signaling state
                sessionStartedRef.current = false;
              }
            } else {
              handleSignalingMessage(msg, attemptId);
            }
          } catch (e) {
            console.error('[SIGNAL_DEBUG] Parse error:', e);
          }
        } else if (event.data instanceof ArrayBuffer) {
           // Direct binary frame from relay (rare, usually wrapped in JSON for now)
           relayTransportRef.current?.handleMessage(event.data);
        }
      };

      ws.onerror = (err) => {
        if (isCancelled()) return;
        console.error('[SIGNAL_DEBUG] WS_ERROR:', err);
        failAndFallback('SIGNAL_WS_ERROR');
      };

      ws.onclose = () => {
        if (isCancelled()) return;
        if (wsRef.current === ws) {
          if (connectionStateRef.current !== 'connected' && connectionStateRef.current !== 'fallback') {
            setConnectionState('disconnected');
          }
          if (openedAt && Date.now() - openedAt >= STEADY_SOCKET_MS) reconnectBackoffRef.current = 1000;
          // A direct link that works doesn't need the socket; when that ends, scheduleDirectRetry sees that it is gone.
          if (!directOpen()) scheduleReconnectRef.current();
        }
      };
    } catch (e) {
      console.error("WEBRTC_INIT_ERROR", e);
      failAndFallback('SYNC_INIT_CATCH');
    }
  }, [cleanup, relayUrl, shareCode, enabled, failAndFallback, setConnectionState, fetchIceServers]);

  startNewSessionRef.current = startNewSession;

  function directOpen(): boolean {
    return dcRef.current?.readyState === 'open' && controlDcRef.current?.readyState === 'open' && pcRef.current?.connectionState !== 'failed';
  }

  async function startNewSession(ws: WebSocket, attemptId: number) {
    if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
    if (ws.readyState === WebSocket.OPEN) {
      ws.send(JSON.stringify({
        type: 'signal',
        signal: { type: 'SESSION_RESET', nodeId: shareCode.toUpperCase() },
      }));
      console.log('[SIGNAL_DEBUG] SENT_SESSION_RESET');
    }
    await new Promise(r => setTimeout(r, 100));
    if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
    await initiatePeerConnection(ws, attemptId);
  }

  async function initiatePeerConnection(ws: WebSocket, attemptId: number) {
    if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
    console.log('[PC_DEBUG] INITIALIZING');
    iceRestartedRef.current = false;
    if (pcRef.current) {
      pcRef.current.onicecandidate = null;
      pcRef.current.ondatachannel = null;
      pcRef.current.onconnectionstatechange = null;
      pcRef.current.oniceconnectionstatechange = null;
      pcRef.current.close();
      pcRef.current = null;
    }
    await new Promise(r => setTimeout(r, 200));
    if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;

    // Each attempt obtains credentials for its current node/session. A denial must never
    // reuse credentials from a previous authenticated attempt or another node.
    turnRequestRef.current?.abort();
    const turnRequest = new AbortController();
    turnRequestRef.current = turnRequest;
    const turnTimeout = setTimeout(() => turnRequest.abort(), 30_000);
    let serversToUse: RTCIceServer[];
    try {
      serversToUse = await fetchIceServers(turnRequest.signal);
    } finally {
      clearTimeout(turnTimeout);
      if (turnRequestRef.current === turnRequest) turnRequestRef.current = null;
    }
    if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
    const pc = new RTCPeerConnection({ iceServers: serversToUse, iceCandidatePoolSize: 10 });
    pcRef.current = pc;
    iceCandidateQueueRef.current = [];

    // Stage 1: DataChannel creation BEFORE offer
    console.log('[DC_DEBUG] CREATING "files"');
    const dc = pc.createDataChannel('files', { ordered: true });
    dcRef.current = dc;

    console.log('[DC_DEBUG] CREATING "control"');
    const controlDc = pc.createDataChannel('control', { ordered: true });
    controlDcRef.current = controlDc;

    let controlOpen = false;
    let filesOpen = false;

    const checkBothOpen = () => {
      if (controlOpen && filesOpen) {
        if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
        console.log('[DC_DEBUG] BOTH DATA CHANNELS OPEN — P2P Live');
        transportRef.current?.attach(controlDc, dc);
        void logRoute(pc);
        clearAllTimeouts();
        directFailuresRef.current = 0;
        setConnectionState('connected');
        setIsReady(true);
        setIsDataChannelReady(true);

        // Dispatch connection restored event for action queue
        window.dispatchEvent(new CustomEvent('connection-restored'));
        window.dispatchEvent(new CustomEvent('p2p-connection-change', { detail: { status: 'connected' } }));
        
        // Re-authentication
        const canReauth = sessionStorage.getItem('can_reauth') === 'true';
        const nodeUsername = sessionStorage.getItem('node_username');
        const sessionToken = sessionStorage.getItem('node_session_token');
        if (canReauth && nodeUsername && sessionToken) {
          consoleFetch('/api/auth/verify', {
            method: 'POST',
            body: JSON.stringify({ username: nodeUsername, token: sessionToken }),
          })
            .then(async (res) => {
              if (res.ok) {
                const data = await res.json();
                if (data.token) {
                  sessionStorage.setItem('node_session_token', data.token);
                  sessionStorage.setItem('node_role', data.role || 'VIEWER');
                  sessionStorage.setItem('node_username', data.username || nodeUsername);
                  window.dispatchEvent(new CustomEvent('refresh-files'));
                }
              } else {
                sessionStorage.clear();
                window.dispatchEvent(new CustomEvent('session-expired'));
              }
            })
            .catch(() => {
              sessionStorage.clear();
              window.dispatchEvent(new CustomEvent('session-expired'));
            });
        }
      }
    };

    controlDc.onopen = () => {
      console.log('[DC_DEBUG] control channel open');
      controlOpen = true;
      checkBothOpen();
      
      if (heartbeatIntervalRef.current) clearInterval(heartbeatIntervalRef.current);
      heartbeatIntervalRef.current = setInterval(() => {
        if (controlDc.readyState === 'open') {
          controlDc.send(JSON.stringify({ type: 'heartbeat', ts: Date.now() }));
        }
      }, 5000);
    };

    controlDc.onclose = () => {
      if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
      console.log('[DC_DEBUG] CONTROL_CHANNEL_CLOSE');
      const wasLive = controlOpen && filesOpen;
      controlOpen = false;
      setIsReady(false);
      setIsDataChannelReady(false);
      if (heartbeatIntervalRef.current) {
        clearInterval(heartbeatIntervalRef.current);
        heartbeatIntervalRef.current = null;
      }
      if (wasLive) {
        // Dispatch connection lost event
        window.dispatchEvent(new CustomEvent('p2p-connection-change', { detail: { status: 'disconnected' } }));
        scheduleAutoReconnect();
      }
    };

    dc.onopen = () => {
      console.log('[DC_DEBUG] files channel open');
      filesOpen = true;
      checkBothOpen();
    };

    dc.onclose = () => {
      if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
      console.log('[DC_DEBUG] FILES_CHANNEL_CLOSE');
      const wasLive = controlOpen && filesOpen;
      filesOpen = false;
      setIsReady(false);
      setIsDataChannelReady(false);
      if (wasLive) {
        // Dispatch connection lost event
        window.dispatchEvent(new CustomEvent('p2p-connection-change', { detail: { status: 'disconnected' } }));
        scheduleAutoReconnect();
      }
    };

    pc.onicecandidate = (event) => {
      if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
      if (event.candidate && wsRef.current?.readyState === WebSocket.OPEN) {
        const signal = {
          type: 'signal',
          signal: {
            type: 'ice',
            candidate: event.candidate.candidate,
            sdpMid: event.candidate.sdpMid,
            sdpMLineIndex: event.candidate.sdpMLineIndex,
          },
        };
        ws.send(JSON.stringify(signal));
        console.log('[SIGNAL_DEBUG] SENT_ICE');
      }
    };

    pc.onconnectionstatechange = () => {
      if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
      console.log('[PC_DEBUG] STATE:', pc.connectionState);
      if (pc.connectionState === 'failed') {
        // One ICE restart per peer connection, then fall back (and close it).
        if (iceRestartedRef.current) { failAndFallback('PC_STATE_FAILED'); return; }
        iceRestartedRef.current = true;
        console.log('[PC_DEBUG] Attempting ICE restart before fallback');
        pc.restartIce();
        setTimeout(() => {
          if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
          if (pc.connectionState === 'failed') {
            failAndFallback('PC_STATE_FAILED_AFTER_RESTART');
          }
        }, 5000);
      }
    };

    pc.oniceconnectionstatechange = () => {
      if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
      console.log('[ICE_DEBUG] STATE:', pc.iceConnectionState);
      if (pc.iceConnectionState === 'connected' || pc.iceConnectionState === 'completed') {
        console.log('[ICE_DEBUG] SUCCESS: Signaling transition to DC_OPENING');
        if (iceTimeoutRef.current) { clearTimeout(iceTimeoutRef.current); iceTimeoutRef.current = null; }
        setConnectionState('dc-opening');
        // Fix 5: Reset reconnect backoff on successful ICE connection
        reconnectBackoffRef.current = 1000;
        
        // Fix 5: Increased DC timeout from 6s to 10s for slower connections
        dcTimeoutRef.current = setTimeout(() => {
          if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
          if (dc.readyState !== 'open') failAndFallback('FAIL_DC_TIMEOUT');
        }, 10000);
      } else if (pc.iceConnectionState === 'disconnected') {
        // Fix 5: Wait 10s for ICE to recover before cleaning up
        console.warn('[ICE_DEBUG] ICE disconnected, waiting for recovery...');
      } else if (pc.iceConnectionState === 'failed') {
        // The connection-state handler owns the single ICE restart and the fallback.
        console.warn('[ICE_DEBUG] ICE failed');
      }
    };

    // Stage 2: Create Offer (via negotiationneeded to handle initial and ICE restarts)
    pc.onnegotiationneeded = () => {
      if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
      console.log('[PC_DEBUG] NEGOTIATION_NEEDED');
      pc.createOffer().then((offer) => {
        if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
        return pc.setLocalDescription(offer).then(() => {
          if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
          const signal = {
            type: 'signal',
            signal: { type: 'offer', sdp: offer.sdp },
          };
          if (ws.readyState === WebSocket.OPEN) {
            ws.send(JSON.stringify(signal));
            console.log('[SIGNAL_DEBUG] SENT_OFFER');
            
            // Timeout 1: SDP Answer must arrive within 10s (increased for high-latency mobile networks)
            if (offerTimeoutRef.current) clearTimeout(offerTimeoutRef.current);
            offerTimeoutRef.current = setTimeout(() => {
              if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
              if (pc.signalingState === 'have-local-offer') {
                console.error('[PC_DEBUG] HARD_FAIL: FAIL_SIGNAL_TIMEOUT');
                failAndFallback('FAIL_SIGNAL_TIMEOUT');
              }
            }, 10000);
          }
        });
      }).catch((err) => {
        if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
        console.error('[PC_DEBUG] CREATE_OFFER_ERROR:', err);
        failAndFallback('PC_INIT_ERROR');
      });
    };
  }

  function handleSignalingMessage(msg: any, attemptId: number) {
      if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
    const pc = pcRef.current;
    if (!pc) return;

    if (msg.type === 'signal' && msg.signal) {
      const signal = msg.signal;

      if (signal.type === 'answer') {
        if (pc.signalingState !== 'have-local-offer') {
          console.warn('[SIGNAL_DEBUG] Unexpected answer in state:', pc.signalingState);
          return;
        }

        console.log('[SIGNAL_DEBUG] RECEIVED_ANSWER');
        if (offerTimeoutRef.current) { clearTimeout(offerTimeoutRef.current); offerTimeoutRef.current = null; }
        setConnectionState('ice-gathering');

        // Fix 5: Increased ICE timeout from 10s to 15s to allow for TCP TURN gathering
        iceTimeoutRef.current = setTimeout(() => {
          if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
          if (pc.iceConnectionState !== 'connected' && pc.iceConnectionState !== 'completed') {
            failAndFallback('FAIL_ICE_TIMEOUT');
          }
        }, 15000);

        pc.setRemoteDescription(new RTCSessionDescription({ type: 'answer', sdp: signal.sdp })).then(() => {
          if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
          console.log('[PC_DEBUG] REMOTE_SDP_SET');
          iceCandidateQueueRef.current.forEach(c => pc.addIceCandidate(new RTCIceCandidate(c)));
          iceCandidateQueueRef.current = [];
        }).catch((err) => {
          if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
          console.error('[PC_DEBUG] SET_REMOTE_ERROR:', err);
          failAndFallback('SDP_SET_ERROR');
        });

      } else if (signal.type === 'ice') {
        console.log('[SIGNAL_DEBUG] RECEIVED_ICE');
        const candidateInit = {
          candidate: signal.candidate,
          sdpMid: signal.sdpMid,
          sdpMLineIndex: signal.sdpMLineIndex,
        };

        if (!pc.remoteDescription) {
          iceCandidateQueueRef.current.push(candidateInit);
          return;
        }

        pc.addIceCandidate(new RTCIceCandidate(candidateInit)).catch((err) => {
          if (cancelledRef.current || connectionAttemptRef.current !== attemptId) return;
          console.warn('[ICE_DEBUG] CANDIDATE_ADD_ERROR:', err);
        });
      }
    }
  }

  useEffect(() => {
    if (enabled) {
      connect();
    } else {
      setConnectionState('disconnected');
      cleanup();
    }
    return () => cleanup();
  }, [enabled, connect, cleanup, setConnectionState]);

  // Fix 5: Auto-reconnect with exponential backoff
  const scheduleAutoReconnect = useCallback(() => {
    if (autoReconnectTimerRef.current) return; // Already scheduled
    if (cancelledRef.current) return;
    // A page in the background may still be downloading, so it slows down only after the quick tries have failed.
    const delay = document.hidden && reconnectBackoffRef.current >= RECONNECT_MAX_MS ? RECONNECT_HIDDEN_MS : reconnectBackoffRef.current;
    console.log(`[PC_DEBUG] Auto-reconnecting in ${delay}ms`);
    autoReconnectTimerRef.current = setTimeout(() => {
      autoReconnectTimerRef.current = null;
      if (directOpen()) return;
      reconnectBackoffRef.current = Math.min(reconnectBackoffRef.current * 2, RECONNECT_MAX_MS);
      connect(true);
    }, delay);
  }, [connect]);
  scheduleReconnectRef.current = scheduleAutoReconnect;

  // The network is back, or someone looks at the page again. A socket from before a sleep can still say it is open, so
  // after a network change it is replaced. A direct link that works is left alone.
  useEffect(() => {
    if (!enabled) return undefined;
    const again = () => {
      reconnectBackoffRef.current = 1000;
      connect();
    };
    const onOnline = () => { if (!directOpen()) again(); };
    const onVisible = () => {
      const state = wsRef.current?.readyState;
      if (!document.hidden && !directOpen() && state !== WebSocket.OPEN && state !== WebSocket.CONNECTING) again();
    };
    window.addEventListener('online', onOnline);
    document.addEventListener('visibilitychange', onVisible);
    return () => { window.removeEventListener('online', onOnline); document.removeEventListener('visibilitychange', onVisible); };
  }, [enabled, connect]);

  const reconnect = useCallback(() => {
    reconnectRef.current = 0;
    reconnectBackoffRef.current = 1000; // Reset backoff on manual reconnect
    directFailuresRef.current = 0;
    connect();
  }, [connect]);

  return useMemo(
    () => ({
      reconnect,
    }),
    [reconnect]
  );
}
