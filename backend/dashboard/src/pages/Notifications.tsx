import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { api, ApiError, useApi } from '../api';
import { IconAlert, IconBell, IconCheck, IconX } from '../components/icons';
import { Dialog, Empty, ErrorNotice, LoadingRows, PageHead, Panel, Segmented, Status, type Tone } from '../components/ui';
import { fmtAgo, fmtDayTime, fmtInt } from '../format';

type Channel = 'announcements' | 'cloud_status';
type Priority = 'normal' | 'high';
type AudienceMode = 'all' | 'filter' | 'nodes';

interface Campaign {
  id: string;
  createdAt: number;
  createdBy: string;
  title: string;
  body: string;
  channel: Channel;
  priority: Priority;
  audienceLabel: string;
  status: 'scheduled' | 'sending' | 'sent' | 'cancelled';
  scheduledFor: number | null;
  startedAt: number | null;
  finishedAt: number | null;
  total: number;
  sent: number;
  failed: number;
  removed: number;
  pending: number;
}

interface Overview {
  fcmConfigured: boolean;
  fcmProblem: string | null;
  fcmProject: string | null;
  reachablePhones: number;
  sentLast7Days: number;
  limits: { title: number; body: number; batch: number };
  campaigns: Campaign[];
}

interface Phone {
  node_id: string;
  app_version_name: string | null;
  android_sdk: number | null;
  manufacturer: string | null;
  model: string | null;
  last_seen_at: number;
}

interface Template {
  id: string;
  name: string;
  title: string;
  body: string;
  channel: Channel;
}

interface Filter {
  minVersionCode: string;
  maxVersionCode: string;
  minAndroidSdk: string;
  activeWithinDays: string;
}

const STATUS: Record<Campaign['status'], { tone: Tone; label: string }> = {
  scheduled: { tone: 'info', label: 'Scheduled' },
  sending: { tone: 'info', label: 'Sending' },
  sent: { tone: 'good', label: 'Sent' },
  cancelled: { tone: 'neutral', label: 'Cancelled' },
};

function phoneLabel(p: Pick<Phone, 'manufacturer' | 'model' | 'node_id'>): string {
  const device = [p.manufacturer, p.model].filter(Boolean).join(' ');
  return device ? `${device} · ${p.node_id.slice(0, 8)}` : `Phone ${p.node_id.slice(0, 12)}`;
}

function toNumber(value: string): number | undefined {
  if (value.trim() === '') return undefined;
  const n = Number(value);
  return Number.isFinite(n) ? Math.floor(n) : undefined;
}

function buildAudience(mode: AudienceMode, filter: Filter, chosen: Set<string>) {
  if (mode === 'all') return { type: 'all' as const };
  if (mode === 'nodes') return { type: 'nodes' as const, nodeIds: [...chosen] };
  return {
    type: 'filter' as const,
    minVersionCode: toNumber(filter.minVersionCode),
    maxVersionCode: toNumber(filter.maxVersionCode),
    minAndroidSdk: toNumber(filter.minAndroidSdk),
    activeWithinDays: toNumber(filter.activeWithinDays),
  };
}

/** Android-style rendering of the notification as it will roughly appear on a phone. */
function PhonePreview({ title, body, channel }: { title: string; body: string; channel: Channel }) {
  const [expanded, setExpanded] = useState(true);
  return (
    <div className="phone-preview" aria-label="Notification preview">
      <div className="phone-status">
        <span>9:41</span>
        <span className="faint">{channel === 'cloud_status' ? 'Cloud status' : 'Announcements'}</span>
      </div>
      <button type="button" className="phone-notification" onClick={() => setExpanded((e) => !e)} aria-expanded={expanded}>
        <div className="phone-notification-head">
          <img src="/favicon.svg" alt="" width={18} height={18} />
          <span>Enablit</span>
          <span className="faint">· now</span>
        </div>
        <div className="phone-notification-title">{title.trim() || 'Notification title'}</div>
        <div className={`phone-notification-body ${expanded ? '' : 'clamp'}`}>{body.trim() || 'Your message appears here.'}</div>
      </button>
      <p className="faint" style={{ fontSize: 11, marginTop: 10 }}>
        Tap the notification to {expanded ? 'collapse' : 'expand'} it. The exact look depends on the phone and Android version.
      </p>
    </div>
  );
}

function Progress({ campaign }: { campaign: Campaign }) {
  const done = campaign.sent + campaign.failed + campaign.removed;
  const pct = campaign.total ? Math.round((done / campaign.total) * 100) : 0;
  return (
    <div className="progress" role="progressbar" aria-valuemin={0} aria-valuemax={100} aria-valuenow={pct} aria-label="Delivery progress">
      <div className="progress-fill" style={{ width: `${pct}%` }} />
    </div>
  );
}

function CampaignDetail({ id }: { id: string }) {
  const detail = useApi<{ deliveries: { node_id: string; status: string; error: string | null; at: number | null; manufacturer: string | null; model: string | null; app_version_name: string | null }[] }>(
    `/notifications/${id}`,
  );
  if (!detail.data) return <LoadingRows rows={2} />;
  return (
    <div className="table-wrap" style={{ maxHeight: 260, overflowY: 'auto', borderTop: '1px solid var(--border)' }}>
      <table>
        <thead>
          <tr>
            <th>Phone</th>
            <th>App</th>
            <th>Delivery</th>
            <th className="num">When</th>
          </tr>
        </thead>
        <tbody>
          {detail.data.deliveries.map((d) => (
            <tr key={d.node_id}>
              <td>{phoneLabel(d)}</td>
              <td className="muted">{d.app_version_name ?? '—'}</td>
              <td>
                {d.status === 'sent' ? (
                  <Status tone="good">Delivered to FCM</Status>
                ) : d.status === 'pending' ? (
                  <Status tone="info">Waiting</Status>
                ) : d.status === 'token_removed' ? (
                  <Status tone="warn">App removed (token deleted)</Status>
                ) : (
                  <Status tone={d.error === 'cancelled' ? 'neutral' : 'crit'}>{d.error === 'cancelled' ? 'Cancelled' : `Failed${d.error ? `: ${d.error}` : ''}`}</Status>
                )}
              </td>
              <td className="num">{d.at ? fmtAgo(d.at) : '—'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

export function Notifications() {
  const overview = useApi<Overview>('/notifications', 30_000);
  const templates = useApi<{ templates: Template[] }>('/notification-templates');
  const phones = useApi<{ phones: Phone[] }>('/notifications/recipients');
  const limits = overview.data?.limits ?? { title: 65, body: 240, batch: 20 };

  const [title, setTitle] = useState('');
  const [body, setBody] = useState('');
  const [channel, setChannel] = useState<Channel>('announcements');
  const [priority, setPriority] = useState<Priority>('normal');
  const [mode, setMode] = useState<AudienceMode>('all');
  const [filter, setFilter] = useState<Filter>({ minVersionCode: '', maxVersionCode: '', minAndroidSdk: '', activeWithinDays: '' });
  const [chosen, setChosen] = useState<Set<string>>(new Set());
  const [phoneQuery, setPhoneQuery] = useState('');
  const [timing, setTiming] = useState<'now' | 'later'>('now');
  const [scheduleAt, setScheduleAt] = useState('');
  const [testPhone, setTestPhone] = useState('');
  const [count, setCount] = useState<{ value: number | null; error: string | null }>({ value: null, error: null });
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ tone: 'good' | 'error'; text: string } | null>(null);
  const [openId, setOpenId] = useState<string | null>(null);
  const [live, setLive] = useState<Record<string, Campaign>>({});
  const [templateName, setTemplateName] = useState('');
  const [savingTemplate, setSavingTemplate] = useState(false);
  const driving = useRef(new Set<string>());

  const audience = useMemo(() => buildAudience(mode, filter, chosen), [mode, filter, chosen]);

  // Live recipient count.
  useEffect(() => {
    if (mode === 'nodes' && chosen.size === 0) {
      setCount({ value: 0, error: null });
      return;
    }
    const id = window.setTimeout(() => {
      api<{ count: number }>('/notifications/audience', { body: { audience } })
        .then((r) => setCount({ value: r.count, error: null }))
        .catch((e: unknown) => setCount({ value: null, error: e instanceof ApiError ? e.message : 'Could not count recipients.' }));
    }, 300);
    return () => window.clearTimeout(id);
  }, [audience, mode, chosen.size]);

  useEffect(() => {
    if (!testPhone && phones.data?.phones[0]) setTestPhone(phones.data.phones[0].node_id);
  }, [phones.data, testPhone]);

  /** Sends batches until the campaign is done. The cron continues if this page is closed. */
  const drive = useCallback(
    async (id: string) => {
      if (driving.current.has(id)) return;
      driving.current.add(id);
      try {
        for (let i = 0; i < 500; i++) {
          const { campaign } = await api<{ campaign: Campaign }>(`/notifications/${id}/process`, { body: {} });
          setLive((m) => ({ ...m, [id]: campaign }));
          if (campaign.status !== 'sending') break;
          await new Promise((r) => setTimeout(r, 250));
        }
      } catch (e) {
        setNotice({ tone: 'error', text: e instanceof ApiError ? e.message : 'Sending paused. It continues automatically within 5 minutes.' });
      } finally {
        driving.current.delete(id);
        overview.reload();
      }
    },
    [overview],
  );

  const titleLen = title.trim().length;
  const bodyLen = body.trim().length;
  const scheduledFor = timing === 'later' && scheduleAt ? new Date(scheduleAt).getTime() : null;
  const scheduleError =
    timing === 'later' && (!scheduledFor || scheduledFor < Date.now() + 60_000) ? 'Pick a time at least a minute from now.' : null;
  const contentError = !titleLen ? 'Write a title.' : !bodyLen ? 'Write a message.' : titleLen > limits.title || bodyLen > limits.body ? 'Shorten the text.' : null;
  const canSend = !contentError && !scheduleError && (count.value ?? 0) > 0 && overview.data?.fcmConfigured;

  const sendTest = async () => {
    setBusy('test');
    setNotice(null);
    try {
      await api('/notifications/test', { body: { title, body, channel, priority, nodeId: testPhone } });
      setNotice({ tone: 'good', text: 'Test sent. It shows on the phone with a [Test] prefix.' });
    } catch (e) {
      setNotice({ tone: 'error', text: e instanceof ApiError ? e.message : 'Test failed.' });
    } finally {
      setBusy(null);
    }
  };

  const send = async () => {
    setConfirm(false);
    setBusy('send');
    setNotice(null);
    try {
      const { campaign } = await api<{ campaign: Campaign }>('/notifications', {
        body: { title, body, channel, priority, audience, scheduledFor },
      });
      setLive((m) => ({ ...m, [campaign.id]: campaign }));
      setNotice({
        tone: 'good',
        text: campaign.status === 'scheduled' ? `Scheduled for ${fmtDayTime(campaign.scheduledFor!)}.` : `Sending to ${fmtInt(campaign.total)} phone${campaign.total === 1 ? '' : 's'}…`,
      });
      setTitle('');
      setBody('');
      overview.reload();
      if (campaign.status === 'sending') void drive(campaign.id);
    } catch (e) {
      setNotice({ tone: 'error', text: e instanceof ApiError ? e.message : 'Could not send.' });
    } finally {
      setBusy(null);
    }
  };

  const cancel = async (id: string) => {
    try {
      const { campaign } = await api<{ campaign: Campaign }>(`/notifications/${id}/cancel`, { body: {} });
      setLive((m) => ({ ...m, [id]: campaign }));
      overview.reload();
    } catch (e) {
      setNotice({ tone: 'error', text: e instanceof ApiError ? e.message : 'Could not cancel.' });
    }
  };

  const saveTemplate = async () => {
    setSavingTemplate(true);
    try {
      await api('/notification-templates', { body: { name: templateName, title, body, channel } });
      setTemplateName('');
      templates.reload();
      setNotice({ tone: 'good', text: 'Template saved.' });
    } catch (e) {
      setNotice({ tone: 'error', text: e instanceof ApiError ? e.message : 'Could not save the template.' });
    } finally {
      setSavingTemplate(false);
    }
  };

  const applyTemplate = (id: string) => {
    const t = templates.data?.templates.find((x) => x.id === id);
    if (!t) return;
    setTitle(t.title);
    setBody(t.body);
    setChannel(t.channel);
  };

  const deleteTemplate = async (id: string) => {
    await api(`/notification-templates/${id}`, { method: 'DELETE' }).catch(() => undefined);
    templates.reload();
  };

  const reuse = (c: Campaign) => {
    setTitle(c.title);
    setBody(c.body);
    setChannel(c.channel);
    setPriority(c.priority);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  const campaigns = (overview.data?.campaigns ?? []).map((c) => live[c.id] ?? c);
  const visiblePhones = (phones.data?.phones ?? []).filter((p) => {
    const q = phoneQuery.trim().toLowerCase();
    return !q || p.node_id.toLowerCase().includes(q) || `${p.manufacturer ?? ''} ${p.model ?? ''}`.toLowerCase().includes(q);
  });

  return (
    <div className="page">
      <PageHead
        title="Notifications"
        description="Write, target and send push notifications to phones running the app. Every send is recorded in the audit log."
        actions={
          overview.data && (
            <div className="inline">
              <span className="env-pill">
                <IconBell size={12} /> {fmtInt(overview.data.reachablePhones)} phones reachable
              </span>
              <span className="env-pill">{fmtInt(overview.data.sentLast7Days)} delivered · 7 d</span>
            </div>
          )
        }
      />
      <ErrorNotice error={overview.error} onRetry={overview.reload} />
      {overview.data && !overview.data.fcmConfigured && (
        <div className="notice warn" role="alert">
          <IconAlert size={14} />
          <span>
            {overview.data.fcmProblem === 'not set' ? (
              <>
                Push isn’t configured. Add <span className="mono">FCM_SERVICE_ACCOUNT</span> to the admin Worker (docs/production/FCM_SETUP.md) to send notifications.
              </>
            ) : (
              <>
                <span className="mono">FCM_SERVICE_ACCOUNT</span> is set but can’t be used: {overview.data.fcmProblem}
              </>
            )}
          </span>
        </div>
      )}
      {notice && (
        <div className={`notice ${notice.tone === 'error' ? 'error' : ''}`} role={notice.tone === 'error' ? 'alert' : 'status'}>
          {notice.tone === 'error' ? <IconX size={14} /> : <IconCheck size={14} />}
          {notice.text}
        </div>
      )}

      <div className="compose-grid">
        <Panel
          title="Compose"
          actions={
            templates.data && templates.data.templates.length > 0 ? (
              <select aria-label="Start from a template" value="" onChange={(e) => applyTemplate(e.target.value)} style={{ width: 200, height: 30 }}>
                <option value="">Start from a template…</option>
                {templates.data.templates.map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.name}
                  </option>
                ))}
              </select>
            ) : undefined
          }
        >
          <div className="stack" style={{ gap: 16 }}>
            <div className="field">
              <div className="inline" style={{ justifyContent: 'space-between' }}>
                <label htmlFor="n-title">Title</label>
                <span className={`num ${titleLen > limits.title ? 'status crit' : 'faint'}`} style={{ fontSize: 12 }}>
                  {titleLen}/{limits.title}
                </span>
              </div>
              <input id="n-title" type="text" value={title} onChange={(e) => setTitle(e.target.value)} placeholder="e.g. Version 1.19 is out" maxLength={limits.title + 20} />
            </div>
            <div className="field">
              <div className="inline" style={{ justifyContent: 'space-between' }}>
                <label htmlFor="n-body">Message</label>
                <span className={`num ${bodyLen > limits.body ? 'status crit' : 'faint'}`} style={{ fontSize: 12 }}>
                  {bodyLen}/{limits.body}
                </span>
              </div>
              <textarea id="n-body" value={body} onChange={(e) => setBody(e.target.value)} rows={4} placeholder="Plain text. Line breaks are kept." maxLength={limits.body + 50} />
            </div>

            <div className="field-row">
              <div className="field">
                <span className="label">Type</span>
                <Segmented<Channel>
                  label="Notification type"
                  value={channel}
                  onChange={setChannel}
                  options={[
                    { value: 'announcements', label: 'Announcement' },
                    { value: 'cloud_status', label: 'Service alert' },
                  ]}
                />
                <span className="hint">
                  {channel === 'announcements'
                    ? 'Posted to the “Announcements” channel, which people can mute separately.'
                    : 'Posted to “Cloud status”, the high-importance channel. Use for outages and urgent fixes only.'}
                </span>
              </div>
              <div className="field">
                <span className="label">Delivery priority</span>
                <Segmented<Priority>
                  label="Delivery priority"
                  value={priority}
                  onChange={setPriority}
                  options={[
                    { value: 'normal', label: 'Normal' },
                    { value: 'high', label: 'High' },
                  ]}
                />
                <span className="hint">
                  {priority === 'high' ? 'Wakes the phone right away. Google lowers priority for apps that overuse it.' : 'Delivered promptly, may wait while the phone dozes.'}
                </span>
              </div>
            </div>

            <div className="field">
              <span className="label">Audience</span>
              <Segmented<AudienceMode>
                label="Audience"
                value={mode}
                onChange={setMode}
                options={[
                  { value: 'all', label: 'Everyone' },
                  { value: 'filter', label: 'Filter' },
                  { value: 'nodes', label: 'Choose phones' },
                ]}
              />
              {mode === 'filter' && (
                <div className="filter-grid">
                  {(
                    [
                      ['minVersionCode', 'App version code from'],
                      ['maxVersionCode', 'App version code up to'],
                      ['minAndroidSdk', 'Android API level from'],
                      ['activeWithinDays', 'Active in the last (days)'],
                    ] as const
                  ).map(([key, label]) => (
                    <div className="field" key={key}>
                      <label htmlFor={`f-${key}`}>{label}</label>
                      <input
                        id={`f-${key}`}
                        type="number"
                        min={0}
                        value={filter[key]}
                        onChange={(e) => setFilter((f) => ({ ...f, [key]: e.target.value }))}
                        placeholder="Any"
                      />
                    </div>
                  ))}
                </div>
              )}
              {mode === 'nodes' && (
                <div className="checklist">
                  <input type="search" placeholder="Search by model or node ID" aria-label="Search phones" value={phoneQuery} onChange={(e) => setPhoneQuery(e.target.value)} />
                  <div className="checklist-items">
                    {!phones.data ? (
                      <LoadingRows rows={2} />
                    ) : visiblePhones.length === 0 ? (
                      <span className="muted" style={{ padding: 8 }}>
                        No phones with push notifications.
                      </span>
                    ) : (
                      visiblePhones.map((p) => (
                        <label key={p.node_id} className="check-row">
                          <input
                            type="checkbox"
                            aria-label={phoneLabel(p)}
                            checked={chosen.has(p.node_id)}
                            onChange={(e) =>
                              setChosen((s) => {
                                const next = new Set(s);
                                if (e.target.checked) next.add(p.node_id);
                                else next.delete(p.node_id);
                                return next;
                              })
                            }
                          />
                          <span>{phoneLabel(p)}</span>
                          <span className="faint">
                            {p.app_version_name ?? '—'} · seen {fmtAgo(p.last_seen_at)}
                          </span>
                        </label>
                      ))
                    )}
                  </div>
                </div>
              )}
              <span className="hint" aria-live="polite">
                {count.error ? (
                  <span className="status crit">{count.error}</span>
                ) : count.value === null ? (
                  'Counting…'
                ) : (
                  <>
                    Reaches <strong className="num">{fmtInt(count.value)}</strong> phone{count.value === 1 ? '' : 's'} with notifications on.
                  </>
                )}
              </span>
            </div>

            <div className="field">
              <span className="label">When</span>
              <div className="inline" style={{ flexWrap: 'wrap' }}>
                <Segmented<'now' | 'later'>
                  label="When to send"
                  value={timing}
                  onChange={setTiming}
                  options={[
                    { value: 'now', label: 'Send now' },
                    { value: 'later', label: 'Schedule' },
                  ]}
                />
                {timing === 'later' && (
                  <input type="datetime-local" aria-label="Send at" value={scheduleAt} onChange={(e) => setScheduleAt(e.target.value)} style={{ width: 230 }} />
                )}
              </div>
              {timing === 'later' && <span className="hint">{scheduleError ?? 'Sent by the scheduler within 5 minutes of this time.'}</span>}
            </div>

            <div className="compose-actions">
              <div className="inline" style={{ flexWrap: 'wrap' }}>
                <select aria-label="Phone for the test" value={testPhone} onChange={(e) => setTestPhone(e.target.value)} style={{ width: 220 }} disabled={!phones.data?.phones.length}>
                  {(phones.data?.phones ?? []).map((p) => (
                    <option key={p.node_id} value={p.node_id}>
                      {phoneLabel(p)}
                    </option>
                  ))}
                  {!phones.data?.phones.length && <option value="">No phones with push</option>}
                </select>
                <button type="button" className="btn" disabled={Boolean(contentError) || !testPhone || busy !== null || !overview.data?.fcmConfigured} onClick={() => void sendTest()}>
                  {busy === 'test' ? 'Sending test…' : 'Send test'}
                </button>
              </div>
              <button type="button" className="btn primary" disabled={!canSend || busy !== null} onClick={() => setConfirm(true)} title={contentError ?? scheduleError ?? undefined}>
                <IconBell />
                {timing === 'later' ? 'Schedule' : 'Send'} to {fmtInt(count.value ?? 0)} phone{count.value === 1 ? '' : 's'}
              </button>
            </div>

            <div className="inline template-save">
              <input type="text" aria-label="Template name" placeholder="Template name" value={templateName} onChange={(e) => setTemplateName(e.target.value)} maxLength={40} style={{ maxWidth: 220 }} />
              <button type="button" className="btn small" disabled={!templateName.trim() || Boolean(contentError) || savingTemplate} onClick={() => void saveTemplate()}>
                Save as template
              </button>
              {templates.data?.templates.map((t) => (
                <span key={t.id} className="tag">
                  {t.name}
                  <button type="button" className="tag-x" aria-label={`Delete template ${t.name}`} onClick={() => void deleteTemplate(t.id)}>
                    ×
                  </button>
                </span>
              ))}
            </div>
          </div>
        </Panel>

        <Panel title="Preview" description="How it should look on Android">
          <PhonePreview title={title} body={body} channel={channel} />
        </Panel>
      </div>

      <Panel title="History" description="Newest first. Delivery means FCM accepted the message; a phone that's switched off gets it when it comes back online (within 1 day for normal priority)." flush>
        {!overview.data ? (
          <LoadingRows />
        ) : campaigns.length === 0 ? (
          <Empty title="No notifications sent yet">Write one above. Send a test to a single phone first.</Empty>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Notification</th>
                  <th>Audience</th>
                  <th>Status</th>
                  <th>Delivery</th>
                  <th className="num">Created</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {campaigns.map((c) => (
                  <FragmentRow key={c.id} campaign={c} open={openId === c.id} onToggle={() => setOpenId(openId === c.id ? null : c.id)} onCancel={() => void cancel(c.id)} onResume={() => void drive(c.id)} onReuse={() => reuse(c)} />
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Panel>

      <Dialog open={confirm} onClose={() => setConfirm(false)} labelledBy="confirm-send">
        <div className="dialog-body">
          <h2 id="confirm-send">{timing === 'later' ? 'Schedule this notification?' : 'Send this notification now?'}</h2>
          <dl className="kv" style={{ border: '1px solid var(--border)', borderRadius: 6 }}>
            <dt>Title</dt>
            <dd>{title.trim()}</dd>
            <dt>Recipients</dt>
            <dd className="num">{fmtInt(count.value ?? 0)}</dd>
            <dt>Type</dt>
            <dd>{channel === 'announcements' ? 'Announcement' : 'Service alert'} · {priority} priority</dd>
            <dt>When</dt>
            <dd>{scheduledFor ? fmtDayTime(scheduledFor) : 'Now'}</dd>
          </dl>
          <p className="muted">Sent notifications can’t be recalled. You’ll be asked to confirm with your passkey.</p>
          <div className="dialog-actions">
            <button type="button" className="btn" onClick={() => setConfirm(false)}>
              Back
            </button>
            <button type="button" className="btn primary" onClick={() => void send()} autoFocus>
              {timing === 'later' ? 'Schedule' : 'Send now'}
            </button>
          </div>
        </div>
      </Dialog>
    </div>
  );
}

function FragmentRow({ campaign: c, open, onToggle, onCancel, onResume, onReuse }: { campaign: Campaign; open: boolean; onToggle: () => void; onCancel: () => void; onResume: () => void; onReuse: () => void }) {
  const status = STATUS[c.status];
  return (
    <>
      <tr>
        <td style={{ maxWidth: 380 }}>
          <strong style={{ fontWeight: 600 }}>{c.title}</strong>
          <span className="sub" style={{ whiteSpace: 'pre-line' }}>
            {c.body.length > 140 ? `${c.body.slice(0, 140)}…` : c.body}
          </span>
        </td>
        <td>
          {c.audienceLabel}
          <span className="sub">{c.channel === 'announcements' ? 'Announcement' : 'Service alert'} · {c.priority}</span>
        </td>
        <td>
          <Status tone={status.tone}>{status.label}</Status>
          {c.status === 'scheduled' && c.scheduledFor && <span className="sub">for {fmtDayTime(c.scheduledFor)}</span>}
        </td>
        <td style={{ minWidth: 160 }}>
          <span className="num">
            {fmtInt(c.sent)}/{fmtInt(c.total)}
          </span>
          {(c.failed > 0 || c.removed > 0) && (
            <span className="sub">
              {c.failed ? `${fmtInt(c.failed)} failed` : ''}
              {c.failed && c.removed ? ' · ' : ''}
              {c.removed ? `${fmtInt(c.removed)} uninstalled` : ''}
            </span>
          )}
          {(c.status === 'sending' || c.status === 'sent') && <Progress campaign={c} />}
        </td>
        <td className="num" title={fmtDayTime(c.createdAt)}>
          {fmtAgo(c.createdAt)}
          <span className="sub">{c.createdBy.replace(/^passkey:/, '')}</span>
        </td>
        <td className="row-actions">
          {c.status === 'sending' && (
            <button type="button" className="btn small" onClick={onResume}>
              Resume
            </button>
          )}
          {(c.status === 'scheduled' || c.status === 'sending') && (
            <button type="button" className="btn small danger" onClick={onCancel}>
              Cancel
            </button>
          )}
          <button type="button" className="btn small" onClick={onReuse}>
            Reuse
          </button>
          <button type="button" className="btn small" aria-expanded={open} onClick={onToggle}>
            {open ? 'Hide' : 'Details'}
          </button>
        </td>
      </tr>
      {open && (
        <tr>
          <td colSpan={6} style={{ padding: 0 }}>
            <CampaignDetail id={c.id} />
          </td>
        </tr>
      )}
    </>
  );
}
