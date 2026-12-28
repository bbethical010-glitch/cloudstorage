/**
 * The weather is Enablit's one status language: the same nine states the Android, Mac and Windows apps show.
 * On this site each state is also a place: a flat field of brand colour with its own moving sky (SkyCanvas).
 */
export type Weather = 'on' | 'busy' | 'off' | 'starting' | 'waiting' | 'local' | 'nofolder' | 'offline' | 'needs';

export interface Sky { field: string; fg: string; line: string; cloud: string; sun: string; soft: string }

const INK = '#222629'; const PAPER = '#F0F0ED';
/** Colours are Graphite Signal values. They stay the same in light and dark: a red poster is red at night too. */
export const SKIES: Record<Weather, Sky> = {
  on: { field: '#C9362B', fg: '#FFFFFF', line: INK, cloud: '#FFFFFF', sun: '#E9BE4C', soft: '#AA2D24' },
  busy: { field: '#315F9E', fg: '#FFFFFF', line: INK, cloud: '#FFFFFF', sun: '#E9BE4C', soft: '#28508A' },
  off: { field: '#151719', fg: PAPER, line: PAPER, cloud: '#2B3033', sun: '#E9BE4C', soft: '#2B3033' },
  starting: { field: '#D7A928', fg: INK, line: INK, cloud: '#FFFFFF', sun: '#C9362B', soft: '#BD921E' },
  waiting: { field: '#DEDFDC', fg: INK, line: INK, cloud: '#FFFFFF', sun: '#D7A928', soft: '#B8BCB8' },
  local: { field: '#F8E9BD', fg: INK, line: INK, cloud: '#FFFFFF', sun: '#D7A928', soft: '#EDD48A' },
  nofolder: { field: '#2B3033', fg: PAPER, line: PAPER, cloud: '#41474A', sun: '#E9BE4C', soft: '#41474A' },
  offline: { field: '#B8BCB8', fg: INK, line: INK, cloud: PAPER, sun: '#D7A928', soft: '#E8E9E6' },
  needs: { field: '#D9E5F4', fg: INK, line: INK, cloud: '#FFFFFF', sun: '#D7A928', soft: '#A9C3E3' },
};

const rgb = (hex: string) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16));
/** `a` with `t` parts of `b` over it, as one solid colour. */
export const mix = (a: string, b: string, t: number) => { const to = rgb(b); return `#${rgb(a).map((v, i) => Math.round(v + (to[i] - v) * t).toString(16).padStart(2, '0')).join('')}`; };
/** A shadow has the hue of what it falls on: a darker shade of the field, or a lighter one where the field is almost black. */
export const shadowOn = (field: string) => { const [r, g, b] = rgb(field); return r * .3 + g * .59 + b * .11 < 60 ? mix(field, '#FFFFFF', .26) : mix(field, '#000000', .62); };

export const skyVars = (sky: Sky) => ({
  '--en-shadow': shadowOn(sky.field),
  '--sky': sky.field, '--sky-fg': sky.fg, '--sky-line': sky.line, '--sky-cloud': sky.cloud, '--sky-sun': sky.sun, '--sky-soft': sky.soft,
}) as Record<string, string>;

/** What each weather means, in the words the apps use, and what to do about it. */
export const WEATHER: Record<Weather, { name: string; picture: string; says: string; means: string; /** How soon, in words: a colour or a badge alone doesn't tell everybody. */ soon: string; todo?: string[] }> = {
  on: { name: 'On', picture: 'Sunny', soon: 'Nothing to do', says: 'Your cloud is on', means: 'Everything is fine. While Enablit stays on, you can open your drive from anywhere with your link.' },
  busy: { name: 'Moving files', picture: 'Rain', soon: 'Don’t unplug it yet', says: 'Moving files', means: 'Files are on their way to or from your drive right now. Leave the drive plugged in until the rain stops.' },
  off: { name: 'Off', picture: 'Moon', soon: 'No hurry', says: 'Your cloud is resting', means: 'Nobody can open the drive, not even you. Your files are safe where they are.', todo: ['Tap the moon to turn your cloud on.', 'If it turns off by itself on a phone, set the battery use for Enablit to Unrestricted.'] },
  starting: { name: 'Starting', picture: 'Sunrise', soon: 'Give it a moment', says: 'Waking up', means: 'Your cloud is turning on. This takes a few seconds, and after a quiet spell up to a minute.' },
  waiting: { name: 'Reconnecting', picture: 'Wind', soon: 'Wait a minute first', says: 'Getting back online', means: 'The internet dropped for a moment. Enablit keeps trying by itself.', todo: ['Wait a minute. It usually comes back without you.', 'If not, check that the phone or computer is still on Wi-Fi or mobile data.'] },
  local: { name: 'Home Wi-Fi only', picture: 'Cloudy', soon: 'No hurry', says: 'Only on your Wi-Fi', means: 'People on your own Wi-Fi can open the drive, but nobody outside can.', todo: ['To open the drive when you’re away from home, turn on remote access in the app.'] },
  nofolder: { name: 'Drive missing', picture: 'Thunder', soon: 'Do this now', says: 'Can’t find your drive', means: 'The drive or folder you chose isn’t there. Most of the time the plug came loose.', todo: ['Push the plug in, or take the drive out and plug it in again.', 'Still thunder? Choose Change next to your drive and pick it again.'] },
  offline: { name: 'No internet', picture: 'Fog', soon: 'Do this soon', says: 'Waiting for internet', means: 'The phone or computer with your drive has no internet, so your link can’t work.', todo: ['Check its Wi-Fi or mobile data.', 'When the internet is back, the fog clears by itself.'] },
  needs: { name: 'Needs you', picture: 'Snow', soon: 'Do this now', says: 'Needs your help', means: 'Something is stuck and Enablit can’t solve it alone.', todo: ['Open the app. It tells you what it needs in one sentence.', 'If that doesn’t help, choose Report this problem, right under the message.'] },
};
export const ORDER: Weather[] = ['on', 'busy', 'off', 'starting', 'waiting', 'local', 'nofolder', 'offline', 'needs'];
