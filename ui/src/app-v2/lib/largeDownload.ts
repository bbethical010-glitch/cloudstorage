import { browserTransportController } from '../../app/lib/p2p/TransportController';
import { useWebRTCStore } from '../../app/stores/useWebRTCStore';
import { canSpool, hasRoomFor } from './diskSpool';

const CONNECTING = ['connecting', 'signaling', 'ice-gathering', 'dc-opening', 'connected'];
const CONNECT_WAIT_MS = 15_000;

/**
 * Whether a file that is too large for memory can start now; throws what to tell the person if not. Such files only
 * start over the direct link: one film through the relay would use up what it may send in a month for everyone.
 */
export async function readyForLargeFile(bytes: number, signal: AbortSignal): Promise<void> {
  if (!canSpool()) throw new Error("This browser can't save files larger than 64 MB from here. Try the newest Chrome, Edge, Firefox or Safari.");
  if (!await hasRoomFor(bytes)) throw new Error("There isn't enough free space on this device for this file. Nothing was downloaded.");
  // Just after the page opened, the direct link may still be on its way.
  const until = Date.now() + CONNECT_WAIT_MS;
  while (!browserTransportController.directReady) {
    signal.throwIfAborted();
    if (Date.now() > until || !CONNECTING.includes(useWebRTCStore.getState().connectionState)) {
      throw new Error("Files larger than 64 MB need a direct connection to your cloud, and there isn't one right now. Nothing was downloaded.");
    }
    await new Promise(resolve => setTimeout(resolve, 250));
  }
}
