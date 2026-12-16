import { link } from './lib/paths';
/**
 * Every fact the website states about the product, its stores and its owner lives here, so a launch is a one-line
 * change and nothing on the site can drift from the truth. Anything marked TODO must be filled in before the site is
 * public (see website/README.md).
 */

export const SITE = {
  name: 'Enablit',
  tagline: 'Put your SSD, hard drive, pen drive or SD card online, with a phone you already have.',
  /** TODO(owner): the public origin once hosted (a project site URL, then the domain). Not the github.io user
   *  site: that repository is another project (Meme Capsule, memecapsule.wtf). */
  origin: '',
  /** Shown in page footers and legal pages. */
  year: 2026,
};

export const APP = {
  /** Current release, from app/build.gradle.kts. */
  version: '1.18',
  /** Android 8.0 is minSdk 26. */
  minAndroid: 'Android 8.0',
  packageId: 'com.pratham.cloudstorage',
};

export type StoreStatus = 'live' | 'soon';

export const STORES = {
  /** The listing returns 404 until it is published; flip to 'live' then. */
  googlePlay: {
    status: 'soon' as StoreStatus,
    href: 'https://play.google.com/store/apps/details?id=com.pratham.cloudstorage',
  },
  /** No desktop builds exist yet (src-tauri is not built). No URLs until a real, signed build is published. */
  windows: { status: 'soon' as StoreStatus, href: '' },
  macos: { status: 'soon' as StoreStatus, href: '' },
};

export const CONTACT = {
  /** TODO(owner): the support address. The pages show this placeholder until it is replaced. */
  email: 'support@enablit.example',
  placeholder: true,
  /** TODO(owner): the legal name that publishes the app (a person or a company), for the legal pages. */
  publisher: 'the Enablit developer',
  /** TODO(owner): the country whose law governs the terms. */
  jurisdiction: 'India',
};

/** The services the app talks to, named in the privacy policy and terms. */
export const SERVICES = {
  relay: 'easy-storage-relay.onrender.com',
  relayHost: 'Render',
  controlHost: 'Cloudflare',
  turnHost: 'Microsoft Azure',
  push: 'Google Firebase Cloud Messaging',
};

/** Legal pages: paths stay the same as the old github-pages site, which Play Console may already list. */
export const LEGAL = {
  updated: 'December 16, 2026',
  links: [
    { label: 'Privacy Policy', href: link('/privacy/') },
    { label: 'Terms of Service', href: link('/terms/') },
    { label: 'Terms & Conditions', href: link('/conditions/') },
    { label: 'Data deletion', href: link('/deletion/') },
    { label: 'Support', href: link('/support/') },
  ],
};

/** What's new, newest first: the rolling note above the headline. Only shipped features. */
export const WHATS_NEW = [
  'Works with SSDs, hard drives, pen drives and SD cards',
  'Deleted files wait 30 days in the Bin',
  'Recent, Favorites and Shared links in your browser',
  'Scan a code to open another phone',
];
