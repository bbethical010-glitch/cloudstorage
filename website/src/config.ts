import { link } from './lib/paths';
/**
 * Every fact the website states about the product, its stores, its owner and its services lives here, so a launch is a
 * one-line change and nothing on the site can drift from the truth. What only the owner can fill in is marked
 * TODO(owner); `npm run dev` shows those as dashed blanks, the built site leaves them out, and `npm run build` lists them.
 */
export const SITE = { name: 'Enablit', tagline: 'Put your drive online. The easy way.', origin: 'https://enablit.pages.dev', year: 2026 };

export const APP = { /** app/build.gradle.kts */ version: '1.0.6', /** minSdk 26 */ minAndroid: 'Android 8', packageId: 'com.pratham.cloudstorage' };

export const STORES = {
  /** 'live' since 2026-12-28 because the owner asked for it, although the listing still answered 404 that day. Windows and Mac: src/releases.ts. */
  googlePlay: { status: 'live' as 'live' | 'soon', href: 'https://play.google.com/store/apps/details?id=com.pratham.cloudstorage' },
};

export const CONTACT = {
  /** TODO(owner): the support address. Pages show this placeholder, and a "Draft" note, until it is replaced. */
  email: 'support@enablit.example',
  placeholder: true,
  /** TODO(owner): the legal name that publishes the app (a person or a company), for the legal pages. */
  publisher: 'the Enablit developer',
  /** TODO(owner): the country whose law governs the terms. */
  jurisdiction: 'India',
};

/** The person behind Enablit, for /founder/, the only page about them. */
export const FOUNDER = {
  name: 'Pratham Pandey', first: 'Pratham',
  /** TODO(owner): a picture in public/, such as '/founder.webp', at least 800 px wide. */
  photo: '',
  /** Set to true once the owner has approved or rewritten the story below. Until then the page says "Coming soon" instead of it. */
  storyApproved: false,
  /** TODO(owner): these are suggestions, written from what Enablit is for. Put them in your own words. */
  story: [
    'Most of us own a small pile of drives. A pen drive on the key ring, a hard drive in a drawer, an SSD full of photos. They hold things we care about, and they only work when they are in our hand.',
    'I wanted mine to work from anywhere, without buying another box or paying every month to put my own files on somebody else’s computer.',
    'So I’m building Enablit. Plug the drive into a phone or computer you already have, turn it on, and open it wherever you are. It should be that simple for everybody, not only for people who like settings.',
  ],
};

/** TODO(owner): paste the full addresses. An empty one is left out of the built site. */
export const SOCIALS = [
  { id: 'instagram', name: 'Instagram', href: 'https://www.instagram.com/enablit_storage/' },
  { id: 'x', name: 'X', href: '' },
  { id: 'linkedin', name: 'LinkedIn', href: '' },
  { id: 'youtube', name: 'YouTube', href: '' },
  { id: 'github', name: 'GitHub', href: '' },
] as const satisfies readonly { id: string; name: string; href: string }[];

/** The form on /report/ sends to Enablit's control service. */
export const REPORTS = {
  api: (import.meta.env.VITE_CONTROL_API as string | undefined) ?? 'https://easy-storage-control-api.pratham07work.workers.dev',
  /**
   * Reports about a shared link work today. Problems and complaints need POST /v1/public/problem-reports to answer
   * browsers (CORS), which the live service doesn't do yet: it would keep the message but the page couldn't tell.
   * Until that is deployed, the form writes an email instead. Then set this to true.
   */
  problems: false,
};

/** The services the app talks to, named in the privacy policy and terms. */
export const SERVICES = {
  relay: 'easy-storage-relay.onrender.com', relayHost: 'Render', controlHost: 'Cloudflare', turnHost: 'Microsoft Azure',
  siteHost: 'Cloudflare Pages', push: 'Google Firebase Cloud Messaging',
};

export const LEGAL = {
  updated: 'December 24, 2026',
  links: [
    { label: 'Privacy Policy', href: link('/privacy/') }, { label: 'Terms of Service', href: link('/terms/') }, { label: 'Terms & Conditions', href: link('/conditions/') },
    { label: 'Deleting your data', href: link('/deletion/') },
  ],
};
