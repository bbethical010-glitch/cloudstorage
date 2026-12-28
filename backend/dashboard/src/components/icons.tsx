import type { SVGProps } from 'react';

/** One stroke family: 16px grid, 1.6 stroke, round caps. */
function Icon({ children, size = 16, ...rest }: SVGProps<SVGSVGElement> & { size?: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 16 16"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.6}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
      {...rest}
    >
      {children}
    </svg>
  );
}

type P = SVGProps<SVGSVGElement> & { size?: number };

export const IconOverview = (p: P) => (
  <Icon {...p}>
    <rect x="2" y="2" width="5" height="5" rx="1" />
    <rect x="9" y="2" width="5" height="5" rx="1" />
    <rect x="2" y="9" width="5" height="5" rx="1" />
    <rect x="9" y="9" width="5" height="5" rx="1" />
  </Icon>
);
export const IconRelay = (p: P) => (
  <Icon {...p}>
    <circle cx="8" cy="8" r="1.5" />
    <path d="M5.2 10.8a4 4 0 0 1 0-5.6M10.8 5.2a4 4 0 0 1 0 5.6M3.1 12.9a7 7 0 0 1 0-9.8M12.9 3.1a7 7 0 0 1 0 9.8" />
  </Icon>
);
export const IconPhone = (p: P) => (
  <Icon {...p}>
    <rect x="4" y="1.5" width="8" height="13" rx="1.6" />
    <path d="M7 12h2" />
  </Icon>
);
export const IconBranch = (p: P) => (
  <Icon {...p}>
    <circle cx="4.5" cy="3.5" r="1.5" />
    <circle cx="4.5" cy="12.5" r="1.5" />
    <circle cx="11.5" cy="5.5" r="1.5" />
    <path d="M4.5 5v6M11.5 7c0 2.5-2 3-5 4" />
  </Icon>
);
export const IconSliders = (p: P) => (
  <Icon {...p}>
    <path d="M2 4.5h7M12 4.5h2M2 11.5h2M7 11.5h7" />
    <circle cx="10.5" cy="4.5" r="1.5" />
    <circle cx="5.5" cy="11.5" r="1.5" />
  </Icon>
);
export const IconFlag = (p: P) => (
  <Icon {...p}>
    <path d="M3 14.5V2M3 2.5h8.5l-1.8 3 1.8 3H3" />
  </Icon>
);
export const IconKey = (p: P) => (
  <Icon {...p}>
    <circle cx="5" cy="11" r="3" />
    <path d="M7.2 8.8 13.5 2.5M11 5l1.8 1.8M9.5 6.5l1.3 1.3" />
  </Icon>
);
export const IconShield = (p: P) => (
  <Icon {...p}>
    <path d="M8 1.8 13 3.6v4c0 3.2-2.1 5.5-5 6.6-2.9-1.1-5-3.4-5-6.6v-4Z" />
    <path d="m5.8 8 1.5 1.5L10.4 6.4" />
  </Icon>
);
export const IconList = (p: P) => (
  <Icon {...p}>
    <path d="M5.5 4h8M5.5 8h8M5.5 12h8M2.5 4h.01M2.5 8h.01M2.5 12h.01" />
  </Icon>
);
export const IconCloud = (p: P) => (
  <Icon {...p}>
    <path d="M4.5 12.5a3 3 0 0 1-.3-6A4 4 0 0 1 11.9 6a2.8 2.8 0 0 1 .6 5.5Z" />
  </Icon>
);
export const IconServer = (p: P) => (
  <Icon {...p}>
    <rect x="2" y="2.5" width="12" height="4.5" rx="1" />
    <rect x="2" y="9" width="12" height="4.5" rx="1" />
    <path d="M4.5 4.75h.01M4.5 11.25h.01" />
  </Icon>
);
export const IconCheck = (p: P) => (
  <Icon {...p}>
    <circle cx="8" cy="8" r="6.2" />
    <path d="m5.4 8.2 1.8 1.8 3.4-3.6" />
  </Icon>
);
export const IconAlert = (p: P) => (
  <Icon {...p}>
    <path d="M8 2 14.5 13.5h-13Z" />
    <path d="M8 6.5v3M8 11.6h.01" />
  </Icon>
);
export const IconX = (p: P) => (
  <Icon {...p}>
    <circle cx="8" cy="8" r="6.2" />
    <path d="m5.8 5.8 4.4 4.4M10.2 5.8l-4.4 4.4" />
  </Icon>
);
export const IconInfo = (p: P) => (
  <Icon {...p}>
    <circle cx="8" cy="8" r="6.2" />
    <path d="M8 7.2v3.8M8 5h.01" />
  </Icon>
);
export const IconDash = (p: P) => (
  <Icon {...p}>
    <circle cx="8" cy="8" r="6.2" />
    <path d="M5.5 8h5" />
  </Icon>
);
export const IconClock = (p: P) => (
  <Icon {...p}>
    <circle cx="8" cy="8" r="6.2" />
    <path d="M8 4.8V8l2.2 1.4" />
  </Icon>
);
export const IconRefresh = (p: P) => (
  <Icon {...p}>
    <path d="M13.5 8a5.5 5.5 0 1 1-1.6-3.9M13.5 2.5v3h-3" />
  </Icon>
);
export const IconLogout = (p: P) => (
  <Icon {...p}>
    <path d="M6 2.5H3.5v11H6M10 5l3 3-3 3M13 8H6.5" />
  </Icon>
);
export const IconExternal = (p: P) => (
  <Icon {...p}>
    <path d="M9 2.5h4.5V7M13.5 2.5 7.5 8.5M11.5 9.5v4h-9v-9h4" />
  </Icon>
);
export const IconPasskey = (p: P) => (
  <Icon {...p}>
    <circle cx="6" cy="5" r="2.6" />
    <path d="M1.8 13.5c.4-2.4 2.1-3.8 4.2-3.8 1 0 1.9.3 2.6.9" />
    <circle cx="12" cy="9.5" r="1.6" />
    <path d="M12 11.1v3M12 12.6h1.2" />
  </Icon>
);
export const IconSun = (p: P) => (
  <Icon {...p}>
    <circle cx="8" cy="8" r="2.8" />
    <path d="M8 1.5v1.3M8 13.2v1.3M1.5 8h1.3M13.2 8h1.3M3.4 3.4l.9.9M11.7 11.7l.9.9M3.4 12.6l.9-.9M11.7 4.3l.9-.9" />
  </Icon>
);
export const IconMoon = (p: P) => (
  <Icon {...p}>
    <path d="M13.2 9.6A5.5 5.5 0 0 1 6.4 2.8a5.5 5.5 0 1 0 6.8 6.8Z" />
  </Icon>
);
export const IconFingerprint = (p: P) => (
  <Icon {...p}>
    <path d="M4.2 3.6A5.6 5.6 0 0 1 13.6 7.6v1.2" />
    <path d="M2.6 6.2A5.6 5.6 0 0 1 3.1 5" />
    <path d="M2.5 9.6v-1.8" />
    <path d="M5.2 13.4A8 8 0 0 1 4.6 9.6V8a3.4 3.4 0 0 1 6.8 0v1.4" />
    <path d="M8 8v1.8a6 6 0 0 0 1.8 4.3" />
    <path d="M11.3 11.8a10 10 0 0 0 .4 2" />
    <path d="M13.5 11a11 11 0 0 1-.1 1.6" />
  </Icon>
);
export const IconBell = (p: P) => (
  <Icon {...p}>
    <path d="M4 11V7.2a4 4 0 0 1 8 0V11l1.2 1.5H2.8Z" />
    <path d="M6.5 14a1.6 1.6 0 0 0 3 0" />
  </Icon>
);
export const IconMail = (p: P) => (
  <Icon {...p}>
    <rect x="2" y="3.5" width="12" height="9" rx="1.5" />
    <path d="M2.5 4.5 8 9l5.5-4.5" />
  </Icon>
);
export const IconBug = (p: P) => (
  <Icon {...p}>
    <rect x="5" y="5.5" width="6" height="8" rx="3" />
    <path d="M6 5.5a2 2 0 0 1 4 0M5 8 2.5 6.5M11 8l2.5-1.5M5 11l-2.5 1.5M11 11l2.5 1.5M8 8v5" />
  </Icon>
);
