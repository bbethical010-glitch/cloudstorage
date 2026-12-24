import { useState, type FormEvent } from 'react';
import { CONTACT, REPORTS } from '../config';
import { link } from '../lib/paths';
import { PageSky } from './PageSky';

type Kind = 'problem' | 'complaint' | 'misuse';
const KINDS: Record<Kind, { label: string; ask: string; example: string }> = {
  problem: { label: 'Something doesn’t work', ask: 'What happened, and what did you expect?', example: 'I pressed Share and nothing happened. I have a…' },
  complaint: { label: 'A complaint or an idea', ask: 'What’s on your mind?', example: 'It would be nicer if…' },
  misuse: { label: 'Someone shares something bad', ask: 'Anything we should know? (you can leave this empty)', example: '' },
};
const REASONS = [['copyright', 'It’s my work, shared without asking'], ['phishing', 'It tries to trick people'], ['malware', 'It harms devices'], ['harassment', 'It bullies or threatens someone'], ['csam', 'It harms a child'], ['other', 'Something else']] as const;
type State = 'idle' | 'sending' | 'sent' | 'mail' | 'failed' | 'busy';

/** Sends what the person wrote, or opens it as an email. "Sent" is only said when the service has answered that it has it. */
export function ReportPage() {
  const [kind, setKind] = useState<Kind>('problem'); const [state, setState] = useState<State>('idle'); const [reference, setReference] = useState('');
  const [text, setText] = useState(''); const [contact, setContact] = useState(''); const [shared, setShared] = useState(''); const [reason, setReason] = useState('other');
  const byMail = kind !== 'misuse' && !REPORTS.problems;
  const change = (k: Kind) => { setKind(k); setState('idle'); };

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (byMail) {
      window.location.href = `mailto:${CONTACT.email}?subject=${encodeURIComponent(`Enablit: ${KINDS[kind].label}`)}&body=${encodeURIComponent(text)}`; setState('mail'); return;
    }
    setState('sending');
    const id = Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, '0')).join('');
    const [path, body] = kind === 'misuse' ? ['abuse-reports', { link: shared.trim(), category: reason, details: text, contact }]
      : ['problem-reports', { id, kind: 'manual', title: KINDS[kind].label, code: `website.${kind}`, screen: 'website', note: contact ? `${text.slice(0, 780)}\n\nReply to: ${contact.slice(0, 200)}` : text }];
    try {
      const res = await fetch(`${REPORTS.api}/v1/public/${path}`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body), signal: AbortSignal.timeout(20000) });
      if (res.status === 429) { setState('busy'); return; }
      if (res.status !== 201) throw new Error(String(res.status));
      const answer = await res.json() as { reference?: string }; setReference(answer.reference ?? id.slice(0, 8)); setState('sent');
    } catch { setState('failed'); }
  };

  return (<>
    <PageSky weather="nofolder" title="Tell us what went wrong" lede="A problem, a complaint, an idea, or a shared link that shouldn’t exist. It all lands on the same desk." hint="Let off some steam: press anywhere in the sky" />
    <section className="en-frame en-section"><div className="en-container en-cols">
      {state === 'sent' ? (
        <div className="en-card en-card-lift en-tint en-wide self-start p-8 sm:p-10" style={{ '--tint': 'var(--gs-tint-green)' } as React.CSSProperties} role="status"><h2 className="en-poster en-poster-lg">We have it</h2><p className="en-lede mt-4">Thank you. If you write to us about it, use this reference: <strong className="font-mono">{reference}</strong></p><p className="mt-7"><button type="button" className="en-btn" onClick={() => { setState('idle'); setText(''); setShared(''); }}>Write another</button></p></div>
      ) : (
        <form onSubmit={(e) => void submit(e)} className="en-wide grid max-w-[46rem] gap-7">
          <fieldset><legend className="en-h3 mb-4">What is it about?</legend>
            <div className="grid gap-3">{(Object.keys(KINDS) as Kind[]).map((k) => <label key={k} className="en-card flex min-h-14 cursor-pointer items-center gap-3 px-4 py-3 font-head text-[17px] leading-tight font-bold has-checked:!bg-[#D7A928] has-checked:!text-[#222629] has-focus-visible:outline-3 has-focus-visible:outline-offset-3 has-focus-visible:outline-gs-focus"><input type="radio" name="kind" className="size-5 flex-none accent-[#222629]" checked={kind === k} onChange={() => change(k)} />{KINDS[k].label}</label>)}</div>
          </fieldset>
          {kind === 'misuse' && <>
            <label className="grid gap-2 font-head font-bold">The shared link<input className="en-field font-sans font-normal" type="url" required maxLength={500} placeholder="https://…" value={shared} onChange={(e) => setShared(e.target.value)} /></label>
            <label className="grid gap-2 font-head font-bold">What’s wrong with it?<select className="en-field font-sans font-normal" value={reason} onChange={(e) => setReason(e.target.value)}>{REASONS.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></label>
          </>}
          <label className="grid gap-2 font-head font-bold">{KINDS[kind].ask}<textarea className="en-field min-h-40 font-sans font-normal" required={kind !== 'misuse'} maxLength={kind === 'misuse' ? 2000 : 1000} placeholder={KINDS[kind].example} value={text} onChange={(e) => setText(e.target.value)} /></label>
          {!byMail && <label className="grid gap-2 font-head font-bold">Your email, if you’d like an answer<input className="en-field font-sans font-normal" type="email" autoComplete="email" maxLength={200} value={contact} onChange={(e) => setContact(e.target.value)} /></label>}
          <div aria-live="polite" className="empty:hidden">
            {state === 'failed' && <p className="rounded-md border-2 border-gs-error bg-gs-error-bg p-4"><strong>Don’t close this page yet.</strong> We couldn’t confirm that this arrived. Your text is still here: try again, or email it to <a className="underline" href={`mailto:${CONTACT.email}`}>{CONTACT.email}</a>.</p>}
            {state === 'busy' && <p className="rounded-md border-2 border-gs-warning bg-gs-warning-bg p-4"><strong>Not sent. Please try again in an hour.</strong> A lot of messages came from your connection. Your text is still here.</p>}
            {state === 'mail' && <p className="rounded-md border-2 border-gs-info bg-gs-info-bg p-4"><strong>One more step: press Send in your email app.</strong> It should be open with this text in it, and nothing is sent before that. Nothing opened? Copy the text and email it to <strong>{CONTACT.email}</strong>.</p>}
          </div>
          <div><button type="submit" className="en-btn en-btn-red" disabled={state === 'sending'}>{state === 'sending' ? 'Sending' : byMail ? 'Write it as an email' : 'Send it'}</button></div>
        </form>
      )}
      <aside className="grid content-start gap-8 text-[17px] leading-relaxed">
        <div><h2 className="en-h3">Before you send</h2><p className="mt-2 text-gs-text-2">Never write your password. We won’t ask for it. We don’t keep your files or their names, so tell us what the screen said.</p></div>
        <div><h2 className="en-h3">In the app it’s quicker</h2><p className="mt-2 text-gs-text-2">Every error has <strong>Report this problem</strong> under it. It adds the details we need, and shows you all of them first.</p></div>
        <div><h2 className="en-h3">Just need a hand?</h2><p className="mt-2 text-gs-text-2">The <a className="underline underline-offset-4" href={link('/support/')}>help page</a> solves most things in a minute.</p></div>
        <div><h2 className="en-h3">What we keep</h2><p className="mt-2 text-gs-text-2">What you write, and your email if you give it. More in the <a className="underline underline-offset-4" href={link('/privacy/#reports')}>privacy policy</a>.</p></div>
      </aside>
    </div></section>
  </>);
}
