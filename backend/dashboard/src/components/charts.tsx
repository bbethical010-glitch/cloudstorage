import { useEffect, useId, useMemo, useRef, useState, type KeyboardEvent, type PointerEvent, type ReactNode } from 'react';

function useWidth<T extends HTMLElement>(): [React.RefObject<T | null>, number] {
  const ref = useRef<T>(null);
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    const ro = new ResizeObserver(([entry]) => setWidth(Math.floor(entry.contentRect.width)));
    ro.observe(el);
    setWidth(Math.floor(el.getBoundingClientRect().width));
    return () => ro.disconnect();
  }, []);
  return [ref, width];
}

/** Round tick step (1, 2, 5 × 10ⁿ) giving about four intervals. */
export function niceScale(max: number, intervals = 4, integer = false): { max: number; ticks: number[] } {
  if (!(max > 0)) return integer ? { max: 1, ticks: [0, 1] } : { max: 1, ticks: [0, 0.25, 0.5, 0.75, 1] };
  const raw = integer ? Math.max(1, max / intervals) : max / intervals;
  const exp = 10 ** Math.floor(Math.log10(raw));
  const f = raw / exp;
  let step = (f <= 1 ? 1 : f <= 2 ? 2 : f <= 2.5 ? 2.5 : f <= 5 ? 5 : 10) * exp;
  if (integer) step = Math.max(1, Math.ceil(step));
  const top = step * Math.ceil(max / step);
  const ticks: number[] = [];
  for (let v = 0; v <= top + step / 2; v += step) ticks.push(Number(v.toPrecision(12)));
  return { max: top, ticks };
}

const M = { top: 14, right: 14, bottom: 24, left: 48 };
/** Extra height above the plot for the event rail, and the closest two rail markers may be before merging. */
const RAIL_ROW = 12;
const RAIL_GAP = 10;

export interface Series {
  name: string;
  color: string;
  values: (number | null)[];
}

interface FrameProps {
  title: string;
  subtitle?: ReactNode;
  legend?: { name: string; color: string; shape?: 'line' | 'rect' }[];
  table: { columns: string[]; rows: ReactNode[][] };
  actions?: ReactNode;
  children: ReactNode;
}

/** Title, legend, the chart, and a table view so no value is reachable only by hovering. */
export function ChartFrame({ title, subtitle, legend, table, actions, children }: FrameProps) {
  const [showTable, setShowTable] = useState(false);
  const id = useId();
  return (
    <section className="panel" aria-labelledby={id}>
      <header className="panel-head">
        <div>
          <h2 id={id}>{title}</h2>
          {subtitle && <p>{subtitle}</p>}
        </div>
        <div className="toolbar">
          {legend && legend.length > 1 && (
            <div className="chart-legend">
              {legend.map((l) => (
                <span key={l.name}>
                  <i style={{ background: l.color, height: l.shape === 'rect' ? 10 : 2, width: l.shape === 'rect' ? 10 : 14 }} />
                  {l.name}
                </span>
              ))}
            </div>
          )}
          {actions}
        </div>
      </header>
      <div className="panel-body">
        {children}
        <div className="chart-foot">
          <span />
          <button type="button" className="linkish" aria-expanded={showTable} onClick={() => setShowTable((s) => !s)}>
            {showTable ? 'Hide table' : 'Show as table'}
          </button>
        </div>
        {showTable && (
          <div className="table-wrap" style={{ maxHeight: 280, overflowY: 'auto', marginTop: 8, border: '1px solid var(--border)', borderRadius: 6 }}>
            <table>
              <thead>
                <tr>
                  {table.columns.map((c, i) => (
                    <th key={c} className={i > 0 ? 'num' : undefined}>
                      {c}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {table.rows.map((r, i) => (
                  <tr key={i}>
                    {r.map((cell, j) => (
                      <td key={j} className={j > 0 ? 'num' : undefined}>
                        {cell}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </section>
  );
}

function segments(points: { x: number; y: number | null }[]): { x: number; y: number }[][] {
  const out: { x: number; y: number }[][] = [];
  let cur: { x: number; y: number }[] = [];
  for (const p of points) {
    if (p.y === null) {
      if (cur.length) out.push(cur);
      cur = [];
    } else cur.push({ x: p.x, y: p.y });
  }
  if (cur.length) out.push(cur);
  return out;
}

function linePath(points: { x: number; y: number | null }[], step = false): string {
  let d = '';
  let pen = false;
  let prevY = 0;
  for (const p of points) {
    if (p.y === null) {
      pen = false;
      continue;
    }
    if (pen && step) d += `L${p.x.toFixed(1)},${prevY.toFixed(1)}`;
    d += `${pen ? 'L' : 'M'}${p.x.toFixed(1)},${p.y.toFixed(1)}`;
    prevY = p.y;
    pen = true;
  }
  return d;
}

interface LineChartProps {
  xs: number[];
  series: Series[];
  height?: number;
  yFormat: (v: number) => string;
  xFormat: (t: number) => string;
  /** Events drawn on a rail along the top edge (e.g. cold starts, failed probes), outside the value scale. */
  rail?: { at: number; label: string; tone: 'warn' | 'crit' }[];
  area?: boolean;
  /** Whole-number counts: step lines and integer ticks. */
  counts?: boolean;
  label: string;
}

export function LineChart({ xs, series, height = 200, yFormat, xFormat, rail = [], area, counts, label }: LineChartProps) {
  const [ref, width] = useWidth<HTMLDivElement>();
  const [active, setActive] = useState<number | null>(null);
  // The rail gets its own row above the plot, so its markers never sit on the top gridline or its label.
  const top = rail.length > 0 ? M.top + RAIL_ROW : M.top;
  const innerW = Math.max(0, width - M.left - M.right);
  const innerH = height - top - M.bottom;
  const maxY = Math.max(0, ...series.flatMap((s) => s.values.filter((v): v is number => v !== null)));
  const scale = niceScale(maxY, 4, counts);
  // The time range covers the line and the rail: rail events (cold starts, failed probes) are often outside the
  // warm points the line is drawn from, and used to be placed off the left edge of the chart.
  const times = [...xs, ...rail.map((m) => m.at)];
  const x0 = times.length ? Math.min(...times) : 0;
  const x1 = times.length ? Math.max(...times) : 1;
  const sx = (t: number) => M.left + (x1 === x0 ? innerW / 2 : ((t - x0) / (x1 - x0)) * innerW);
  const sy = (v: number) => top + innerH - (v / scale.max) * innerH;

  // Markers closer together than their own width merge into one (the worst tone wins; the tooltip counts them).
  const railMarks = useMemo(() => {
    const marks: { at: number; x: number; tone: 'warn' | 'crit'; labels: string[] }[] = [];
    [...rail].sort((a, b) => a.at - b.at).forEach((m) => {
      const x = sx(m.at);
      const last = marks[marks.length - 1];
      if (last && x - last.x < RAIL_GAP) {
        last.labels.push(`${xFormat(m.at)} · ${m.label}`);
        if (m.tone === 'crit') last.tone = 'crit';
      } else marks.push({ at: m.at, x, tone: m.tone, labels: [`${xFormat(m.at)} · ${m.label}`] });
    });
    return marks;
    // sx depends only on x0, x1 and innerW.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [rail, x0, x1, innerW, xFormat]);

  const xTicks = useMemo(() => {
    if (xs.length < 2 || innerW <= 0) return [];
    const count = Math.max(2, Math.min(6, Math.floor(innerW / 110)));
    return Array.from({ length: count }, (_, i) => x0 + ((x1 - x0) * i) / (count - 1));
  }, [xs.length, innerW, x0, x1]);

  const nearest = (clientX: number, rect: DOMRect) => {
    const px = clientX - rect.left;
    let best = 0;
    let bestD = Infinity;
    xs.forEach((t, i) => {
      const d = Math.abs(sx(t) - px);
      if (d < bestD) {
        bestD = d;
        best = i;
      }
    });
    return best;
  };

  const onMove = (e: PointerEvent<SVGSVGElement>) => setActive(nearest(e.clientX, e.currentTarget.getBoundingClientRect()));
  const onKey = (e: KeyboardEvent<SVGSVGElement>) => {
    if (!xs.length) return;
    if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
      e.preventDefault();
      setActive((a) => {
        const cur = a ?? (e.key === 'ArrowRight' ? -1 : xs.length);
        return Math.max(0, Math.min(xs.length - 1, cur + (e.key === 'ArrowRight' ? 1 : -1)));
      });
    } else if (e.key === 'Escape') setActive(null);
  };

  const tooltipLeft = active !== null ? Math.min(Math.max(sx(xs[active]) + 12, 0), Math.max(0, width - 170)) : 0;

  return (
    <div className="chart" ref={ref}>
      {width > 0 && (
        <svg
          width={width}
          height={height}
          role="img"
          aria-label={label}
          tabIndex={0}
          onPointerMove={onMove}
          onPointerLeave={() => setActive(null)}
          onKeyDown={onKey}
          onBlur={() => setActive(null)}
        >
          {scale.ticks.map((t) => (
            <g key={t}>
              <line className={t === 0 ? 'baseline' : 'gridline'} x1={M.left} x2={M.left + innerW} y1={sy(t)} y2={sy(t)} />
              <text className="tick" x={M.left - 8} y={sy(t)} dy="0.32em" textAnchor="end">
                {yFormat(t)}
              </text>
            </g>
          ))}
          {xTicks.map((t, i) => (
            <text key={i} className="tick" x={sx(t)} y={height - 6} textAnchor={i === 0 ? 'start' : i === xTicks.length - 1 ? 'end' : 'middle'}>
              {xFormat(t)}
            </text>
          ))}
          {series.map((s) => {
            const pts = xs.map((t, i) => ({ x: sx(t), y: s.values[i] === null ? null : sy(s.values[i]!) }));
            const d = linePath(pts, counts);
            const valid = pts.filter((p) => p.y !== null);
            const last = valid[valid.length - 1];
            return (
              <g key={s.name}>
                {area &&
                  series.length === 1 &&
                  segments(pts).map((seg, k) =>
                    seg.length > 1 ? (
                      <path key={k} d={`${linePath(seg)}L${seg[seg.length - 1].x.toFixed(1)},${sy(0)}L${seg[0].x.toFixed(1)},${sy(0)}Z`} fill={s.color} opacity={0.1} />
                    ) : null,
                  )}
                <path d={d} fill="none" stroke={s.color} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />
                {last && <circle cx={last.x} cy={last.y!} r={4} fill={s.color} stroke="var(--surface)" strokeWidth={2} />}
              </g>
            );
          })}
          {rail.length > 0 && <line className="gridline" x1={M.left} x2={M.left + innerW} y1={M.top} y2={M.top} />}
          {railMarks.map((m) => (
            <circle key={m.at} cx={m.x} cy={M.top} r={4} fill="var(--surface)" stroke={m.tone === 'crit' ? 'var(--crit)' : 'var(--warn)'} strokeWidth={2}>
              <title>{m.labels.length === 1 ? m.labels[0] : `${m.labels.length} events\n${m.labels.join('\n')}`}</title>
            </circle>
          ))}
          {active !== null && (
            <g>
              <line className="crosshair" x1={sx(xs[active])} x2={sx(xs[active])} y1={top} y2={top + innerH} />
              {series.map((s) =>
                s.values[active] === null ? null : <circle key={s.name} cx={sx(xs[active])} cy={sy(s.values[active]!)} r={4} fill={s.color} stroke="var(--surface)" strokeWidth={2} />,
              )}
            </g>
          )}
        </svg>
      )}
      {active !== null && (
        <div className="tooltip" style={{ left: tooltipLeft, top }} role="status">
          <div className="t-time">{xFormat(xs[active])}</div>
          {series.map((s) => (
            <div className="t-row" key={s.name}>
              <span className="t-key">
                <i style={{ background: s.color }} />
                {s.name}
              </span>
              <strong>{s.values[active] === null ? 'no data' : yFormat(s.values[active]!)}</strong>
            </div>
          ))}

        </div>
      )}
      {width > 0 && xs.length === 0 && (
        <div className="empty" style={{ position: 'absolute', inset: `${M.top}px ${M.right}px ${M.bottom}px ${M.left}px`, justifyContent: 'center', alignItems: 'center' }}>
          No samples in this range yet.
        </div>
      )}
    </div>
  );
}

interface BarChartProps {
  xs: number[];
  values: number[];
  color?: string;
  height?: number;
  yFormat: (v: number) => string;
  xFormat: (t: number) => string;
  tooltipLabel: string;
  label: string;
}

export function BarChart({ xs, values, color = 'var(--series-1)', height = 200, yFormat, xFormat, tooltipLabel, label }: BarChartProps) {
  const [ref, width] = useWidth<HTMLDivElement>();
  const [active, setActive] = useState<number | null>(null);
  const innerW = Math.max(0, width - M.left - M.right);
  const innerH = height - M.top - M.bottom;
  const scale = niceScale(Math.max(0, ...values));
  const band = xs.length ? innerW / xs.length : innerW;
  const barW = Math.max(2, Math.min(24, band - 2, band * 0.7));
  const sy = (v: number) => M.top + innerH - (v / scale.max) * innerH;
  const labelEvery = Math.max(1, Math.ceil(xs.length / Math.max(2, Math.floor(innerW / 90))));

  const barPath = (x: number, v: number) => {
    const top = sy(v);
    const h = M.top + innerH - top;
    if (h <= 0) return '';
    const r = Math.min(4, h, barW / 2);
    const l = x - barW / 2;
    const rr = l + barW;
    const base = M.top + innerH;
    return `M${l},${base}L${l},${top + r}Q${l},${top} ${l + r},${top}L${rr - r},${top}Q${rr},${top} ${rr},${top + r}L${rr},${base}Z`;
  };

  return (
    <div className="chart" ref={ref}>
      {width > 0 && (
        <svg width={width} height={height} role="img" aria-label={label}>
          {scale.ticks.map((t) => (
            <g key={t}>
              <line className={t === 0 ? 'baseline' : 'gridline'} x1={M.left} x2={M.left + innerW} y1={sy(t)} y2={sy(t)} />
              <text className="tick" x={M.left - 8} y={sy(t)} dy="0.32em" textAnchor="end">
                {yFormat(t)}
              </text>
            </g>
          ))}
          {xs.map((t, i) => {
            const cx = M.left + band * i + band / 2;
            return (
              <g key={t}>
                <path className={`bar ${active !== null && active !== i ? 'dim' : ''}`} d={barPath(cx, values[i])} fill={color} />
                <rect
                  x={M.left + band * i}
                  y={M.top}
                  width={band}
                  height={innerH}
                  fill="transparent"
                  tabIndex={0}
                  aria-label={`${xFormat(t)}: ${yFormat(values[i])} ${tooltipLabel}`}
                  onPointerEnter={() => setActive(i)}
                  onPointerLeave={() => setActive(null)}
                  onFocus={() => setActive(i)}
                  onBlur={() => setActive(null)}
                />
                {i % labelEvery === 0 && (
                  <text className="tick" x={cx} y={height - 6} textAnchor="middle">
                    {xFormat(t)}
                  </text>
                )}
              </g>
            );
          })}
        </svg>
      )}
      {active !== null && (
        <div className="tooltip" style={{ left: Math.min(Math.max(M.left + band * active + band / 2 + 12, 0), Math.max(0, width - 170)), top: M.top }} role="status">
          <div className="t-time">{xFormat(xs[active])}</div>
          <div className="t-row">
            <span className="t-key">{tooltipLabel}</span>
            <strong>{yFormat(values[active])}</strong>
          </div>
        </div>
      )}
    </div>
  );
}

export function HBars({ rows, format = String }: { rows: { label: string; value: number }[]; format?: (v: number) => string }) {
  const max = Math.max(1, ...rows.map((r) => r.value));
  return (
    <div className="hbars">
      {rows.map((r) => (
        <div className="hbar-row" key={r.label}>
          <span className="muted" title={r.label} style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
            {r.label}
          </span>
          <div className="hbar-track">
            <div className="hbar-fill" style={{ width: `${(r.value / max) * 100}%` }} />
          </div>
          <span className="num" style={{ textAlign: 'right' }}>
            {format(r.value)}
          </span>
        </div>
      ))}
    </div>
  );
}
