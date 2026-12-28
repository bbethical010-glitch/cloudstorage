/** Sign-ups from the website's /get/ page: what may be stored, and the words people receive. */
export const DEVICES = ['android', 'windows', 'macos'] as const;
export type Device = (typeof DEVICES)[number];
export type Channel = 'email' | 'whatsapp';
/** collecting: only stored, nothing goes out. early: the test links. launched: Google Play. */
export const MODES = ['collecting', 'early', 'launched'] as const;
export type SignupMode = (typeof MODES)[number];

/** One address, however often it is entered, gets at most this many links by itself. */
export const MOST_SENDS = 3;

const EMAIL = /^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+$/;

/** One plain address in lower case, or null. No commas or line breaks: the mailer would read them as more people. */
export function cleanEmail(value: unknown): string | null {
  if (typeof value !== 'string') return null;
  const email = value.trim().toLowerCase();
  return email.length <= 254 && EMAIL.test(email) ? email : null;
}

/** A number with its country, as +919876543210, or null. */
export function cleanPhone(value: unknown): string | null {
  if (typeof value !== 'string') return null;
  const phone = value.replace(/[\s().-]/g, '').replace(/^00/, '+').replace(/^\+910/, '+91');
  if (phone.startsWith('+91')) return /^\+91[6-9]\d{9}$/.test(phone) ? phone : null;
  return /^\+[1-9]\d{7,14}$/.test(phone) ? phone : null;
}

const PLAY = 'https://play.google.com/store/apps/details?id=com.pratham.cloudstorage';
const DOWNLOAD = 'https://enablit.pages.dev/download/';

export interface SignupLinks {
  mode: SignupMode;
  groupLink: string;
  testLink: string;
}

type Step = { text: string; link?: string };
function stepsFor(device: Device, links: SignupLinks): Step[] {
  if (device !== 'android') {
    return [
      { text: `Open this page on your ${device === 'macos' ? 'Mac' : 'Windows laptop'} and download Enablit`, link: DOWNLOAD },
      { text: 'Follow the pictures on the page to install it.' },
      { text: 'Plug in your drive, pick a folder and turn it on.' },
    ];
  }
  if (links.mode === 'launched') return [{ text: 'Get Enablit from the Play Store', link: PLAY }, { text: 'Plug in your drive, pick a folder and turn it on.' }];
  return [
    { text: 'Join the group', link: links.groupLink },
    { text: 'Open this and tap “Become a tester”', link: links.testLink },
    { text: 'Install Enablit from the Play Store, plug in your drive and turn it on.' },
  ];
}

const ACCOUNT = 'Use the Google account that is on your phone for all three.';
const HABIT = 'Keep Enablit on, and your drive stays online.';
const COPY = 'Keep a second copy of anything you can’t lose.';
const escape = (s: string) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

/** What the person is told besides the steps. Honest about the early version, because Google's own page says it as well. */
function notes(device: Device, mode: SignupMode): string[] {
  if (mode === 'launched') return [HABIT, COPY];
  const android = device === 'android';
  return [
    ...(android ? [ACCOUNT] : []),
    `This is an early version, so something may go wrong. If it does, just reply to this email.${android ? ' Please keep it for at least 14 days: Google asks for that before everyone can have it.' : ''}`,
    `${HABIT} ${COPY}`,
  ];
}

export function emailFor(device: Device, links: SignupLinks): { subject: string; text: string; html: string } {
  const early = links.mode === 'early';
  const hello = `Hi! Here is your Enablit link.${early ? ' You’re one of the first people to get it.' : ''}`;
  const why = 'You got this because someone entered this address at enablit.pages.dev. Not you? Ignore it, or reply “delete” and we’ll remove it.';
  const steps = stepsFor(device, links);
  const more = notes(device, links.mode);
  const text = [hello, steps.map((s, i) => `${i + 1}. ${s.text}${s.link ? `:\n   ${s.link}` : ''}`).join('\n'), ...more, '– Enablit', why].join('\n\n');
  const p = (inner: string, style = '') => `<p style="margin:0 0 16px;${style}">${inner}</p>`;
  const item = (s: Step) =>
    `<li style="margin:0 0 14px">${s.link ? `<a href="${escape(s.link)}" style="color:#AA2D24;font-weight:bold">${escape(s.text)}</a>` : escape(s.text)}</li>`;
  const html = `<div style="font:16px/1.55 Arial,Helvetica,sans-serif;color:#222629;max-width:520px">${p(escape(hello))}<ol style="margin:0 0 16px;padding-left:22px">${steps.map(item).join('')}</ol>${more
    .map((m) => p(escape(m)))
    .join('')}${p('– Enablit')}${p(escape(why), 'font-size:13px;color:#555B5E')}</div>`;
  return { subject: 'Your Enablit link', text, html };
}

/** The message the owner sends by hand, one person at a time. */
export function whatsappFor(device: Device, links: SignupLinks): string {
  const early = links.mode === 'early';
  return [
    'Hi! You asked for your Enablit link 🙂',
    ...stepsFor(device, links).map((s, i) => `${i + 1}. ${s.text}${s.link ? `: ${s.link}` : ''}`),
    ...(early && device === 'android' ? [`${ACCOUNT} Please keep it for 14 days.`] : []),
    early ? 'It’s an early version, so tell me here if anything confuses you!' : HABIT,
  ].join('\n');
}
