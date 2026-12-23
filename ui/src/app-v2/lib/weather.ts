/**
 * The Weather core element for the web console (G2). Same nine states as the Android app; here they come from what
 * the browser really knows about the phone: its connection status, the browser's own network, transfers in flight
 * and the typed request error. Nothing is inferred beyond those signals.
 */
import type { RequestErrorKind } from './requestState';

export type WeatherState = 'off' | 'starting' | 'on' | 'busy' | 'waiting' | 'local' | 'nofolder' | 'offline' | 'needs';

export const WEATHER_COPY: Record<WeatherState, { title: string; line: string }> = {
  off: { title: 'Off', line: 'Your cloud is not answering' },
  starting: { title: 'Starting', line: 'Checking your cloud…' },
  on: { title: 'On', line: 'Your cloud is on' },
  busy: { title: 'Moving files', line: 'Moving files' },
  waiting: { title: 'Reconnecting', line: 'Getting back online…' },
  local: { title: 'Home Wi-Fi only', line: 'Only on your Wi-Fi' },
  nofolder: { title: 'Folder missing', line: "Can't find your folder" },
  offline: { title: 'No internet', line: 'This computer is offline' },
  needs: { title: 'Needs you', line: 'Needs your help' },
};

export type ConsoleConnection = 'direct' | 'relay' | 'connecting' | 'offline' | 'failed' | 'unknown';

/** Most urgent first: this computer offline → folder missing → needs you → connection. */
export function weatherForConsole(input: {
  connection: ConsoleConnection;
  browserOnline: boolean;
  movingFiles: boolean;
  errorKind?: RequestErrorKind | null;
}): WeatherState {
  if (!input.browserOnline) return 'offline';
  if (input.errorKind === 'storage-disconnected') return 'nofolder';
  if (input.errorKind === 'authentication-expired' || input.errorKind === 'permission-denied' || input.errorKind === 'needs-review') return 'needs';
  if (input.errorKind === 'phone-unavailable') return 'off';
  switch (input.connection) {
    case 'direct':
    case 'relay':
      return input.movingFiles ? 'busy' : 'on';
    case 'connecting':
      return 'waiting';
    case 'offline':
    case 'failed':
      return 'off';
    default:
      return 'starting';
  }
}
