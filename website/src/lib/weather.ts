/** Copied from ui/src/app-v2/lib/weather.ts (the console): the Weather states and their words. */
/**
 * The Weather core element for the web console (G2). Same nine states as the Android app; here they come from what
 * the browser really knows about the phone: its connection status, the browser's own network, transfers in flight
 * and the typed request error. Nothing is inferred beyond those signals.
 */

export type WeatherState = 'off' | 'starting' | 'on' | 'busy' | 'waiting' | 'local' | 'nofolder' | 'offline' | 'needs';

export const WEATHER_COPY: Record<WeatherState, { title: string; line: string }> = {
  off: { title: 'Off', line: 'Your phone is not answering' },
  starting: { title: 'Starting', line: 'Checking your phone…' },
  on: { title: 'On', line: 'Your cloud is on' },
  busy: { title: 'Moving files', line: 'Moving files' },
  waiting: { title: 'Reconnecting', line: 'Getting back online…' },
  local: { title: 'Home Wi-Fi only', line: 'Only on your Wi-Fi' },
  nofolder: { title: 'Folder missing', line: "Can't find your folder" },
  offline: { title: 'No internet', line: 'This computer is offline' },
  needs: { title: 'Needs you', line: 'Needs your help' },
};
