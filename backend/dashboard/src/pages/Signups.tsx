import { useEffect, useState } from 'react';
import { api, ApiError, useApi } from '../api';
import { Dialog, Empty, ErrorNotice, LoadingRows, PageHead, Panel, Segmented, Status } from '../components/ui';
import { fmtAgo, fmtDayTime, fmtInt } from '../format';

type Mode = 'collecting' | 'early' | 'launched';
interface Signup {
  id: string;
  created_at: number;
  device: 'android' | 'windows' | 'macos';
  channel: 'email' | 'whatsapp';
  contact: string;
  status: 'waiting' | 'sending' | 'sent' | 'failed';
  sent_at: number | null;
  sends: number;
  whatsapp: string | null;
}
interface Answer {
  mode: Mode;
  groupLink: string;
  testLink: string;
  mailerReady: boolean;
  counts: { total: number; sent: number; failed: number; android: number };
  signups: Signup[];
}
type Filter = 'waiting' | 'sent';

const DEVICE = { android: 'Android phone', windows: 'Windows laptop', macos: 'Mac' };
const MODES: { value: Mode; label: string; what: string }[] = [
  { value: 'collecting', label: 'Collecting', what: 'People can sign up and are told that their link comes as soon as it’s ready. Nothing goes out.' },
  { value: 'early', label: 'Early', what: 'Android phones get the group link and the test link. Laptops get the download page.' },
  { value: 'launched', label: 'Launched', what: 'Android phones get the Google Play link. Laptops get the download page.' },
];
const messageOf = (e: unknown) => (e instanceof ApiError ? e.message : 'Could not save.');
const setting = (key: string, value: string) => api(`/config/signup_${key}`, { method: 'PUT', body: { value } });

function LinkRow({ label, hint, name, value, onSaved }: { label: string; hint: string; name: string; value: string; onSaved: () => void }) {
  const [draft, setDraft] = useState(value);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => setDraft(value), [value]);
  const save = async () => {
    setBusy(true);
    setError(null);
    try {
      await setting(name, draft);
      onSaved();
    } catch (e) {
      setError(messageOf(e));
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="settings-row">
      <div>
        <h3>{label}</h3>
        <p className="muted" style={{ marginTop: 4 }}>{hint}</p>
      </div>
      <div className="settings-control">
        <div className="inline">
          <input type="url" aria-label={label} placeholder="https://…" maxLength={300} value={draft} onChange={(e) => setDraft(e.target.value)} />
          <button type="button" className="btn primary" disabled={busy || draft.trim() === value} onClick={() => void save()}>
            Save
          </button>
        </div>
        {error && <div className="notice error" role="alert">{error}</div>}
      </div>
    </div>
  );
}

function Links({ data, reload }: { data: Answer; reload: () => void }) {
  const [asked, setAsked] = useState<Mode | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const now = MODES.find((m) => m.value === data.mode)!;
  const next = MODES.find((m) => m.value === asked);
  const change = async () => {
    setBusy(true);
    setError(null);
    try {
      await setting('mode', asked!);
      setAsked(null);
      reload();
    } catch (e) {
      setError(messageOf(e));
    } finally {
      setBusy(false);
    }
  };
  const start = (mode: Mode) => {
    if (mode === data.mode) return;
    setError(null);
    setAsked(mode);
  };
  return (
    <Panel title="What people get" description={now.what} actions={<Segmented label="What people get" value={data.mode} onChange={start} options={MODES} />}>
      {!data.mailerReady && <div className="notice">Emails can’t be sent yet: the Gmail script isn’t set up. Until then this has to stay on “Collecting”.</div>}
      <LinkRow name="group_link" label="Google Group link" hint="People join here first. Starts with https://groups.google.com/" value={data.groupLink} onSaved={reload} />
      <LinkRow name="test_link" label="Google Play test link" hint="Play Console, Closed testing, Testers. It is there once the test is published." value={data.testLink} onSaved={reload} />
      <Dialog open={asked !== null} onClose={() => setAsked(null)} labelledBy="signup-mode-title">
        <div className="dialog-body">
          <h2 id="signup-mode-title">Switch to “{next?.label}”?</h2>
          <p>{next?.what}</p>
          {asked !== 'collecting' && <p><strong>Emails start going out to everyone who is waiting, within five minutes.</strong> Sent emails can’t be taken back. Open the links yourself first.</p>}
          {error && <div className="notice error" role="alert">{error}</div>}
          <div className="dialog-actions">
            <button type="button" className="btn" onClick={() => setAsked(null)}>Cancel</button>
            <button type="button" className="btn primary" disabled={busy} onClick={() => void change()}>Switch</button>
          </div>
        </div>
      </Dialog>
    </Panel>
  );
}

function State({ s }: { s: Signup }) {
  if (s.status === 'sent') return <><Status tone="good">Sent</Status><span className="sub" title={fmtDayTime(s.sent_at!)}>{fmtAgo(s.sent_at!)}{s.sends > 1 ? ` · ${s.sends} times` : ''}</span></>;
  if (s.status === 'failed') return <><Status tone="crit">Not delivered</Status><span className="sub">Check the address</span></>;
  return <Status tone="warn">{s.status === 'sending' ? 'Sending' : 'Waiting'}</Status>;
}

export function Signups() {
  const [filter, setFilter] = useState<Filter>('waiting');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [opened, setOpened] = useState<string | null>(null);
  const [removing, setRemoving] = useState<Signup | null>(null);
  const list = useApi<Answer>(`/signups?status=${filter}`, 60_000);
  const data = list.data;

  const act = async (run: () => Promise<unknown>) => {
    setBusy(true);
    setError(null);
    try {
      await run();
      setRemoving(null);
      list.reload();
    } catch (e) {
      setError(messageOf(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="page">
      <PageHead
        title="Sign-ups"
        description={data ? `${fmtInt(data.counts.total)} people asked for their link, ${fmtInt(data.counts.android)} of them for an Android phone. ${fmtInt(data.counts.sent)} have it. Deleted by itself 90 days after sending.` : 'People who asked for their link on the website.'}
      />
      {data && <Links data={data} reload={list.reload} />}
      <Panel
        title="People"
        description="Emails go out by themselves. For WhatsApp, open the chat, press Send there, then mark it as sent."
        actions={<Segmented label="Which people" value={filter} onChange={setFilter} options={[{ value: 'waiting', label: 'Waiting' }, { value: 'sent', label: 'Sent' }]} />}
        flush
      >
        <ErrorNotice error={list.error} onRetry={list.reload} />
        {error && <div className="notice error" role="alert">{error}</div>}
        {!data ? (
          !list.error && <LoadingRows />
        ) : data.signups.length === 0 ? (
          <Empty title={filter === 'waiting' ? 'Nobody is waiting' : 'Nobody has a link yet'}>{filter === 'waiting' ? 'People show up here when they sign up on the website.' : null}</Empty>
        ) : (
          <div className="table-wrap">
            <table>
              <thead><tr><th>Person</th><th>Drive plugs into</th><th>Asked</th><th>Link</th><th></th></tr></thead>
              <tbody>
                {data.signups.map((s) => (
                  <tr key={s.id}>
                    <td style={{ wordBreak: 'break-word', minWidth: 170 }}><strong>{s.contact}</strong><span className="sub">{s.channel === 'email' ? 'Email' : 'WhatsApp'}</span></td>
                    <td>{DEVICE[s.device]}</td>
                    <td className="num" title={fmtDayTime(s.created_at)}>{fmtAgo(s.created_at)}</td>
                    <td><State s={s} /></td>
                    <td>
                      <div className="inline">
                        {s.whatsapp && s.status !== 'sent' && <a className="btn small primary" href={s.whatsapp} target="_blank" rel="noreferrer" onClick={() => setOpened(s.id)}>Open WhatsApp</a>}
                        {s.whatsapp && s.status !== 'sent' && opened === s.id && <button type="button" className="btn small" disabled={busy} onClick={() => void act(() => api(`/signups/${s.id}/sent`, { body: {} }))}>Mark as sent</button>}
                        {(s.status === 'sent' || s.status === 'failed') && <button type="button" className="btn small" disabled={busy} onClick={() => void act(() => api(`/signups/${s.id}/again`, { body: {} }))}>Send again</button>}
                        <button type="button" className="btn small" disabled={busy} onClick={() => { setError(null); setRemoving(s); }}>Delete</button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Panel>
      <Dialog open={removing !== null} onClose={() => setRemoving(null)} labelledBy="signup-delete-title">
        <div className="dialog-body">
          <h2 id="signup-delete-title">Delete this person?</h2>
          <p style={{ wordBreak: 'break-word' }}>{removing?.contact} is removed from the list and gets no link any more. This can’t be undone.</p>
          <div className="dialog-actions">
            <button type="button" className="btn" onClick={() => setRemoving(null)}>Cancel</button>
            <button type="button" className="btn danger" disabled={busy} onClick={() => void act(() => api(`/signups/${removing!.id}`, { method: 'DELETE' }))}>Delete</button>
          </div>
        </div>
      </Dialog>
    </div>
  );
}
