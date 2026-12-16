import { AnimatePresence, animate, m, useMotionValue, useTransform, type MotionValue } from 'motion/react';
import { ArrowDownUp, BatteryFull, Check, Ellipsis, FileImage, FolderOpen, HardDrive, House, Link2, LoaderCircle, Signal, Wifi } from 'lucide-react';
import { useRef, type KeyboardEvent as ReactKeyboardEvent, type PointerEvent as ReactPointerEvent, type RefObject } from 'react';
import { WeatherElement } from '../components/Weather';
import { EASE_OUT } from '../lib/hooks';
import type { WeatherState } from '../lib/weather';

export type CloudStatus = 'off' | 'starting' | 'on' | 'sending' | 'done';

const WEATHER: Record<CloudStatus, WeatherState> = { off: 'off', starting: 'starting', on: 'on', sending: 'busy', done: 'on' };
const LINE: Record<CloudStatus, string> = {
  off: 'Your cloud is resting',
  starting: 'Waking up…',
  on: 'Your cloud is on',
  sending: 'Moving files',
  done: 'Your cloud is on',
};
/** The app's own start-up steps (SetupFlowV2). */
const STEPS = ['Opening your folder', 'Connecting to the internet', 'Getting your link'];
const HOLD_SECONDS = 0.7;

const sheet = {
  initial: { opacity: 0, transform: 'translateY(8px)' },
  animate: { opacity: 1, transform: 'translateY(0px)' },
  exit: { opacity: 0, transform: 'translateY(-6px)' },
  transition: { duration: 0.28, ease: EASE_OUT },
};

/** Press and hold to turn the cloud on: the button fills with signal red from the left. Enter or Space turns it on at once. */
function HoldToTurnOn({ onDone }: { onDone: () => void }) {
  const run = useRef<{ stop: () => void } | null>(null);
  const fill = useMotionValue(0);
  const reveal = useTransform(fill, (v) => `inset(0 ${100 - v * 100}% 0 0)`);

  const start = (e: ReactPointerEvent<HTMLButtonElement>) => {
    if (e.button !== 0) return;
    run.current?.stop();
    run.current = animate(fill, 1, { duration: HOLD_SECONDS * (1 - fill.get()), ease: 'linear', onComplete: () => { onDone(); fill.set(0); } });
  };
  const stop = () => {
    if (fill.get() >= 1) return;
    run.current?.stop();
    run.current = animate(fill, 0, { duration: 0.25, ease: EASE_OUT });
  };
  const key = (e: ReactKeyboardEvent<HTMLButtonElement>) => {
    if (e.key !== 'Enter' && e.key !== ' ') return;
    e.preventDefault();
    onDone();
  };

  return (
    <button
      type="button"
      onPointerDown={start}
      onPointerUp={stop}
      onPointerLeave={stop}
      onPointerCancel={stop}
      onKeyDown={key}
      aria-label="Turn on the demo cloud. Press and hold, or press Enter"
      className="en-hold relative mt-2.5 flex h-9 w-full cursor-pointer items-center justify-center overflow-hidden rounded-md text-[12px] font-semibold select-none"
    >
      <m.span aria-hidden style={{ scaleX: fill }} className="absolute inset-0 origin-left bg-gs-primary" />
      <span className="relative text-gs-bg">Hold to turn it on</span>
      <m.span aria-hidden style={{ clipPath: reveal }} className="absolute inset-0 flex items-center justify-center text-gs-on-primary">Hold to turn it on</m.span>
    </button>
  );
}

function ProgressRow({ progress, file, place }: { progress: MotionValue<number>; file: string; place: string }) {
  const width = useTransform(progress, (v) => `${Math.min(Math.max(v, 0), 1) * 100}%`);
  const pct = useTransform(progress, (v) => `${Math.min(99, Math.round(Math.min(Math.max(v, 0), 1) * 100))}%`);
  return (
    <div className="rounded-md border border-gs-border bg-gs-surface p-2">
      <div className="flex items-center gap-2">
        <FileImage aria-hidden className="size-3.5 shrink-0 text-gs-info" />
        <span className="min-w-0 flex-1 truncate text-[10.5px] font-semibold">{file}</span>
        <m.span className="font-mono text-[9.5px] text-gs-text-2">{pct}</m.span>
      </div>
      <span className="mt-1.5 block h-1 overflow-hidden rounded-full bg-gs-surface-3">
        <m.span style={{ width }} className="block h-full rounded-full bg-gs-primary" />
      </span>
      <span className="mt-1 block truncate text-[9.5px] text-gs-text-2">Opening on your laptop in {place}</span>
    </div>
  );
}

/**
 * Enablit's Home, as it looks on the phone: the Weather card that turns the cloud on, then your link and what is
 * moving. Everything shown here is a real screen of the app, simplified.
 */
export function PhoneApp({ screenRef, status, stepsDone, progress, file, place, recent, onTurnOn }: {
  screenRef: RefObject<HTMLDivElement>;
  status: CloudStatus;
  stepsDone: number;
  progress: MotionValue<number>;
  file: string;
  place: string;
  /** Files sent most recently, newest first, as the Home activity card lists them. */
  recent: { file: string; place: string }[];
  onTurnOn: () => void;
}) {
  const weather = WEATHER[status];
  return (
    <div className="en-phone relative">
      <div className="en-bezel">
        <div ref={screenRef} className="en-screen">
          <div className="pointer-events-none absolute inset-x-0 top-0 z-10 flex items-center justify-between px-5 pt-[10px] text-[10.5px] font-semibold">
            <span>10:24</span>
            <span className="flex items-center gap-1">
              <Signal aria-hidden className="size-3" />
              <Wifi aria-hidden className="size-3" />
              <BatteryFull aria-hidden className="size-3.5" />
            </span>
          </div>
          <span aria-hidden className="absolute top-[10px] left-1/2 z-10 size-[12px] -translate-x-1/2 rounded-full bg-black ring-2 ring-black/20" />

          <div className="absolute inset-x-3 top-[36px] bottom-[46px] flex flex-col gap-2">
            <span className="flex items-center gap-1.5 px-1 text-[13px] font-bold tracking-[-0.03em]">
              <WeatherElement state={weather} size={16} still decorative />
              Enablit
            </span>

            {/* The Weather card: the whole card is the switch in the app */}
            <div className="flex flex-col items-center rounded-md border border-gs-border bg-gs-surface px-2 pt-2 pb-2.5 text-center">
              <WeatherElement state={weather} size={78} decorative />
              <AnimatePresence mode="popLayout" initial={false}>
                <m.p key={LINE[status]} {...sheet} className="text-[13.5px] leading-tight font-semibold tracking-[-0.02em]">{LINE[status]}</m.p>
              </AnimatePresence>
              {status === 'off' && <HoldToTurnOn onDone={onTurnOn} />}
              {status === 'starting' && <p className="mt-1 text-[10px] text-gs-text-2">This takes a few seconds</p>}
              {(status === 'on' || status === 'done') && <p className="mt-1 text-[10px] text-gs-text-2">Tap the map to open a file there</p>}
              {status === 'sending' && <p className="mt-1 text-[10px] text-gs-text-2">1 file moving</p>}
            </div>

            {/* Your folder: the drive plugged into the phone, as Home shows it */}
            <div className="flex items-center gap-2 rounded-md border border-gs-border bg-gs-surface px-2 py-1.5">
              <HardDrive aria-hidden className="size-3.5 shrink-0" />
              <span className="min-w-0 flex-1 leading-tight">
                <span className="block text-[9px] text-gs-text-2">Your folder</span>
                <span className="block truncate text-[10.5px] font-semibold">Portable SSD · USB drive</span>
              </span>
              <span className="text-[9.5px] text-gs-text-2">Change</span>
            </div>

            <AnimatePresence mode="wait" initial={false}>
              {status === 'off' && (
                <m.div key="off" {...sheet} className="rounded-md border border-gs-border bg-gs-surface p-2 text-center text-[10px] leading-snug text-gs-text-2">
                  When it's on, you'll get a link to open your files from any browser.
                </m.div>
              )}
              {status === 'starting' && (
                <m.ul key="starting" {...sheet} className="grid gap-1.5 rounded-md border border-gs-border bg-gs-surface p-2">
                  {STEPS.map((step, i) => (
                    <li key={step} className="flex items-center gap-2 text-[10.5px]">
                      {i < stepsDone
                        ? <span className="grid size-3.5 place-items-center rounded-full bg-gs-success text-gs-bg"><Check aria-hidden className="size-2.5" strokeWidth={3.5} /></span>
                        : <LoaderCircle aria-hidden className={`size-3.5 text-gs-text-3 ${i === stepsDone ? 'animate-spin' : ''}`} />}
                      <span className={i < stepsDone ? 'text-gs-text' : 'text-gs-text-2'}>{step}</span>
                    </li>
                  ))}
                </m.ul>
              )}
              {(status === 'on' || status === 'sending' || status === 'done') && (
                <m.div key="on" {...sheet} className="flex flex-col gap-2">
                  <div className="rounded-md border border-gs-border bg-gs-surface p-2">
                    <div className="flex items-center justify-between text-[10.5px]">
                      <span className="font-semibold">Your link</span>
                      <span className="text-gs-text-2">Works in any browser</span>
                    </div>
                    <span className="mt-1.5 flex items-center gap-1.5 rounded-[4px] bg-gs-surface-2 px-1.5 py-1 font-mono text-[9.5px] text-gs-text-2">
                      <Link2 aria-hidden className="size-3 shrink-0" />
                      <span className="truncate">…/console/#/n/7F3A…C91E</span>
                    </span>
                  </div>
                  {status === 'sending' && <ProgressRow progress={progress} file={file} place={place} />}
                  {status === 'done' && (
                    <div className="flex items-center gap-2 rounded-md border border-gs-border bg-gs-surface p-2">
                      <span className="grid size-5 shrink-0 place-items-center rounded-full bg-gs-success text-gs-bg"><Check aria-hidden className="size-3" strokeWidth={3} /></span>
                      <span className="min-w-0">
                        <span className="block truncate text-[10.5px] font-semibold">{file}</span>
                        <span className="block text-[9.5px] text-gs-text-2">Checked it arrived safely</span>
                      </span>
                    </div>
                  )}
                  {status !== 'sending' && recent.length > 0 && (
                    <div className="rounded-md border border-gs-border bg-gs-surface p-2">
                      <p className="text-[10.5px] font-semibold">Recent</p>
                      <ul className="mt-1 grid gap-1">
                        {recent.slice(0, status === 'done' ? 1 : 2).map((r, i) => (
                          <li key={`${r.file}-${i}`} className="flex items-center gap-1.5 text-[9.5px] text-gs-text-2">
                            <FileImage aria-hidden className="size-3 shrink-0" />
                            <span className="min-w-0 flex-1 truncate text-gs-text">{r.file}</span>
                            <span className="shrink-0">{r.place}</span>
                          </li>
                        ))}
                      </ul>
                    </div>
                  )}
                </m.div>
              )}
            </AnimatePresence>
          </div>

          {/* The app's bottom bar */}
          <div className="absolute inset-x-0 bottom-0 grid h-[44px] grid-cols-5 border-t border-gs-border bg-gs-surface pb-1 text-[8.5px] text-gs-text-2">
            {[
              { label: 'Home', Icon: House, on: true },
              { label: 'Files', Icon: FolderOpen },
              { label: 'Activity', Icon: ArrowDownUp },
              { label: 'Sharing', Icon: Link2 },
              { label: 'More', Icon: Ellipsis },
            ].map(({ label, Icon, on }) => (
              <span key={label} className={`flex flex-col items-center justify-center gap-0.5 ${on ? 'text-gs-primary-text' : ''}`}>
                <Icon aria-hidden className="size-3.5" />
                {label}
              </span>
            ))}
          </div>
        </div>
      </div>
      <span className="sr-only">Enablit on a phone serving a portable SSD. {LINE[status]}.</span>
    </div>
  );
}
