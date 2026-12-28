import { useEffect, useRef } from 'react';
import { SIGNUP } from '../config';

interface Turnstile {
  render: (el: HTMLElement, options: Record<string, unknown>) => string;
  remove: (id: string) => void;
}
const turnstile = () => (window as unknown as { turnstile?: Turnstile }).turnstile;

let loading: Promise<void> | null = null;
/** The only script this website takes from another address, and only once somebody starts to fill in the form. */
const load = () => (loading ??= new Promise<void>((done, failed) => {
  const s = document.createElement('script'); s.src = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit'; s.async = true;
  s.onload = () => done(); s.onerror = () => { loading = null; s.remove(); failed(new Error('robot check')); }; document.head.append(s);
}));

/** Cloudflare's check that a person is signing up. An answer works once and for five minutes; a new `round` asks again. */
export function RobotCheck({ round, onAnswer, onBroken }: { round: number; onAnswer: (answer: string) => void; onBroken: () => void }) {
  const box = useRef<HTMLDivElement>(null); const tell = useRef({ onAnswer, onBroken }); tell.current = { onAnswer, onBroken };
  useEffect(() => {
    let id = ''; let gone = false;
    load().then(() => {
      const el = box.current; const t = turnstile(); if (gone || !el || !t) return;
      id = t.render(el, { sitekey: SIGNUP.robotCheck, language: 'en', theme: document.documentElement.dataset.theme ?? 'auto', size: el.clientWidth < 300 ? 'compact' : 'flexible',
        callback: (answer: string) => tell.current.onAnswer(answer), 'expired-callback': () => tell.current.onAnswer(''), 'error-callback': () => { tell.current.onAnswer(''); tell.current.onBroken(); return true; } });
    }).catch(() => { if (!gone) tell.current.onBroken(); });
    return () => { gone = true; tell.current.onAnswer(''); if (id) turnstile()?.remove(id); };
  }, [round]);
  return <div ref={box} className="min-h-[71px] max-w-[26rem] max-[331px]:min-h-[146px]" />;
}
