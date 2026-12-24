import { useEffect, useState } from 'react';
import { APP, STORES } from '../config';
import { link } from '../lib/paths';
import { DOWNLOADS, RELEASES } from '../releases';
import { AppleIcon, PlayIcon, WindowsIcon } from './StoreIcons';

export type System = 'android' | 'macos' | 'windows';
const megabytes = (bytes: number) => `${Math.round(bytes / 1e6)} MB`;
const INFO = {
  android: { id: 'android', name: 'Android', Icon: PlayIcon, needs: `${APP.minAndroid} or newer`, tint: 'var(--gs-tint-green)', art: 'phone' },
  macos: { id: 'mac', name: 'Mac', Icon: AppleIcon, needs: 'Apple chip (M1 or newer), macOS 11 or newer', tint: 'var(--gs-tint-mustard)', art: 'laptop' },
  windows: { id: 'windows', name: 'Windows', Icon: WindowsIcon, needs: 'Windows 10 or 11, 64-bit', tint: 'var(--gs-tint-blue)', art: 'laptop' },
} as const;

/** Which of the three this visitor is on; null until the page runs, and for anything else. */
export function useSystem(): System | null {
  const [system, set] = useState<System | null>(null);
  useEffect(() => { const ua = navigator.userAgent; set(/Android/.test(ua) ? 'android' : /Windows/.test(ua) ? 'windows' : /Macintosh/.test(ua) && navigator.maxTouchPoints < 2 ? 'macos' : null); }, []);
  return system;
}

/** The three versions. A version that isn't out says so; its button never pretends. */
export function Devices() {
  const mine = useSystem();
  return (
    <ul className="en-cols !items-stretch !gap-5">
      {(Object.keys(INFO) as System[]).map((system) => {
        const { id, name, Icon, needs, tint } = INFO[system]; const release = system === 'android' ? null : RELEASES[system]; const play = system === 'android' && STORES.googlePlay.status === 'live';
        return (
          <li key={system} id={id} className={`en-card en-tint flex scroll-mt-28 flex-col p-6 sm:p-7 ${mine === system ? 'en-card-lift' : ''}`} style={{ '--tint': tint } as React.CSSProperties}>
            <div className="flex items-center justify-between gap-2"><span className="grid size-14 place-items-center rounded-lg border-2 border-gs-outline bg-gs-surface"><Icon className="size-7" /></span>{mine === system && <span className="rounded bg-[#222629] px-2.5 py-1 font-head text-[13.5px] font-bold text-white">You’re on this one</span>}</div>
            <h3 className="mt-6 text-[30px] leading-none font-bold tracking-[-.035em]">{name}</h3>
            <p className="mt-2 mb-7 text-[16px]">{needs}</p>
            {release ? <div className="mt-auto"><a href={`${DOWNLOADS}/${release.file}`} className="en-btn en-btn-red w-full">Download for {name}</a><p className="mt-4 text-[14.5px] font-medium min-[960px]:min-h-[3em]">Test version {release.version}, {megabytes(release.bytes)}. <a className="underline underline-offset-4" href={link('/download/#install')}>How to install it</a>{system === 'windows' && <>. <a className="underline underline-offset-4" href={link('/download/#blocked')}>Some Windows 11 PCs block it</a></>}</p></div>
              : play ? <div className="mt-auto"><a href={STORES.googlePlay.href} className="en-btn en-btn-red w-full">Get it on Google Play</a><p className="mt-4 text-[14.5px] font-medium min-[960px]:min-h-[3em]">Version {APP.version}</p></div>
                : <div className="mt-auto"><span className="en-btn w-full" aria-disabled="true">Coming soon</span><p className="mt-4 text-[14.5px] font-medium min-[960px]:min-h-[3em]">{system === 'android' ? 'It will be on Google Play. It isn’t there yet.' : 'It isn’t out yet.'}</p></div>}
          </li>
        );
      })}
    </ul>
  );
}
