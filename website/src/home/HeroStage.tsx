import { AnimatePresence, m, useMotionValue } from 'motion/react';
import { FileImage, Laptop, MonitorSmartphone } from 'lucide-react';
import { useEffect, useMemo, useRef, useState, type MouseEvent as ReactMouseEvent, type PointerEvent as ReactPointerEvent } from 'react';
import { EASE_OUT } from '../lib/hooks';
import { DriveTether } from './DriveTether';
import { PhoneApp, type CloudStatus } from './PhoneApp';

/**
 * The hero's stage. The panel is a paper plan of the places you open your files; the phone stands on it with the
 * drive it serves plugged in beside it. Hold to turn the cloud on, then tap a place: a file leaves the phone and travels the streets to your laptop
 * there, while the phone shows it moving. With nothing tapped, it sends one now and then so the plan never sits still.
 */

const CITY = {
  spacing: 46,
  spacingSmall: 38,
  spacingLarge: 58,
  angle: -12,
  avenueEvery: 4,
  centerY: 0.55,
  roads: ['Archive St', 'Folder Ave', 'Upload Rd', 'Shared Ln', 'Backup Blvd', 'Photo St', 'Index Ave'],
  districts: [
    { name: 'Office', x: 0.55, y: 0.26 },
    { name: 'Studio', x: 0.87, y: 0.2 },
    { name: 'Campus', x: 0.6, y: 0.62 },
    { name: 'Home', x: 0.9, y: 0.6 },
    { name: 'Café', x: 0.46, y: 0.86 },
    { name: 'Airport', x: 0.8, y: 0.93 },
  ],
  parks: [{ x: 0.6, y: 0.4 }, { x: 0.84, y: 0.82 }, { x: 0.44, y: 0.62 }, { x: 0.74, y: 0.12 }],
  /** Laptops that already use this cloud; the quiet trips go to them. */
  devices: [{ x: 0.55, y: 0.33, label: 'Laptop' }, { x: 0.86, y: 0.28, label: 'Work PC' }, { x: 0.47, y: 0.93, label: 'Tablet' }],
};

const FILES = ['Holiday-photos.zip', 'Thesis-final.pdf', 'Invoice-March.pdf', 'Wedding-film.mp4', 'Album-cover.png', 'Budget-2026.xlsx'];
const SPEED = 3.2; // blocks per second
const QUIET_TRIP_MS = 5200;
const START_STEP_MS = 650;

type Node = { i: number; j: number };
type Point = { x: number; y: number };

function createCity(width: number, height: number, spacing: number) {
  const angle = (CITY.angle * Math.PI) / 180;
  const cos = Math.cos(angle);
  const sin = Math.sin(angle);
  const center = { x: width / 2, y: height * CITY.centerY };
  const reach = Math.ceil(Math.hypot(width, height) / spacing / 2) + 2;
  const toWorld = (i: number, j: number): Point => ({ x: center.x + i * spacing * cos - j * spacing * sin, y: center.y + i * spacing * sin + j * spacing * cos });
  const nearestNode = (x: number, y: number): Node => {
    const dx = x - center.x;
    const dy = y - center.y;
    return { i: Math.round((dx * cos + dy * sin) / spacing), j: Math.round((-dx * sin + dy * cos) / spacing) };
  };
  const districtAt = (x: number, y: number) => CITY.districts.reduce((best, d) =>
    Math.hypot(d.x * width - x, d.y * height - y) < Math.hypot(best.x * width - x, best.y * height - y) ? d : best).name;
  return { width, height, spacing, center, reach, toWorld, nearestNode, districtAt };
}
type City = ReturnType<typeof createCity>;

/** Every crossing from a to b along the grid, a excluded and b included, along i first. */
function walk(a: Node, b: Node): Node[] {
  const steps: Node[] = [];
  const c = { ...a };
  while (c.i !== b.i) { c.i += Math.sign(b.i - c.i); steps.push({ ...c }); }
  while (c.j !== b.j) { c.j += Math.sign(b.j - c.j); steps.push({ ...c }); }
  return steps;
}
const pathFrom = (points: Point[]) => points.map((p, i) => `${i ? 'L' : 'M'}${p.x.toFixed(1)} ${p.y.toFixed(1)}`).join(' ');
const riverPath = (w: number, h: number) =>
  `M ${w * 0.36} ${h * 1.04} C ${w * 0.5} ${h * 0.74}, ${w * 0.6} ${h * 0.66}, ${w * 0.74} ${h * 0.5} S ${w * 0.93} ${h * 0.12}, ${w * 1.04} ${h * 0.02}`;
const tone = (i: number, j: number) => { const n = Math.sin(i * 127.1 + j * 311.7) * 43758.5453; return n - Math.floor(n); };

/** The street plan in panel px: toned blocks, parks and a river under it, avenues wider than streets. */
function CityPlan({ city }: { city: City }) {
  const { width, height, spacing, center, reach } = city;
  const lines = Array.from({ length: reach * 2 + 1 }, (_, k) => k - reach);
  const far = reach * spacing;
  const gap = spacing * 0.09;
  const rad = (CITY.angle * Math.PI) / 180;
  const blocks = lines.flatMap((i) => lines.map((j) => ({ i, j, shade: tone(i, j) })).filter(({ i: bi, j: bj, shade }) => {
    const cx = center.x + (bi + 0.5) * spacing * Math.cos(rad) - (bj + 0.5) * spacing * Math.sin(rad);
    const cy = center.y + (bi + 0.5) * spacing * Math.sin(rad) + (bj + 0.5) * spacing * Math.cos(rad);
    return shade > 0.28 && cx > -spacing && cx < width + spacing && cy > -spacing && cy < height + spacing;
  }));
  const parks = CITY.parks.map((p) => city.nearestNode(p.x * width, p.y * height));
  const avenues = lines.filter((k) => k % CITY.avenueEvery === 0 && Math.abs(k) < reach - 1);
  return (
    <svg width={width} height={height} viewBox={`0 0 ${width} ${height}`} fill="none" aria-hidden className="absolute inset-0">
      <defs>
        <pattern id="en-dots" width="7" height="7" patternUnits="userSpaceOnUse"><circle cx="3.5" cy="3.5" r="0.9" fill="var(--gs-text)" fillOpacity="0.14" /></pattern>
      </defs>
      <g transform={`translate(${center.x} ${center.y}) rotate(${CITY.angle})`}>
        {blocks.map((b) => (
          <rect key={`${b.i}:${b.j}`} x={b.i * spacing + gap} y={b.j * spacing + gap} width={spacing - gap * 2} height={spacing - gap * 2} rx="2" fill="var(--en-block)" fillOpacity={0.35 + b.shade * 0.65} />
        ))}
        {parks.map((p) => (
          <g key={`${p.i}:${p.j}`}>
            <rect x={p.i * spacing + gap} y={p.j * spacing + gap} width={spacing * 2 - gap * 2} height={spacing - gap * 2} rx="3" fill="var(--en-park)" />
            <rect x={p.i * spacing + gap} y={p.j * spacing + gap} width={spacing * 2 - gap * 2} height={spacing - gap * 2} rx="3" fill="url(#en-dots)" />
          </g>
        ))}
      </g>
      <path d={riverPath(width, height)} strokeWidth={spacing * 0.8} strokeLinecap="round" stroke="var(--en-water)" />
      <g transform={`translate(${center.x} ${center.y}) rotate(${CITY.angle})`}>
        {lines.map((k) => {
          const avenue = k % CITY.avenueEvery === 0;
          const props = avenue
            ? { stroke: 'var(--gs-surface)', strokeWidth: spacing * 0.2, strokeOpacity: 1 }
            : { stroke: 'var(--gs-text)', strokeWidth: 1, strokeOpacity: 0.07 };
          return (
            <g key={k}>
              <line x1={k * spacing} x2={k * spacing} y1={-far} y2={far} {...props} />
              <line x1={-far} x2={far} y1={k * spacing} y2={k * spacing} {...props} />
            </g>
          );
        })}
        {avenues.map((k, idx) => (
          <g key={`road-${k}`} fill="var(--gs-text)" fillOpacity="0.3" fontFamily="IBM Plex Mono, monospace" fontSize={spacing * 0.17} fontWeight="500" letterSpacing="0.16em">
            <text x={k * spacing} y={(idx % 2 ? 1.5 : -2.5) * spacing} transform={`rotate(-90 ${k * spacing} ${(idx % 2 ? 1.5 : -2.5) * spacing})`} textAnchor="middle" dominantBaseline="central">
              {CITY.roads[idx % CITY.roads.length].toUpperCase()}
            </text>
            <text x={(idx % 2 ? -1.5 : 2.5) * spacing} y={k * spacing} textAnchor="middle" dominantBaseline="central">
              {CITY.roads[(idx + 3) % CITY.roads.length].toUpperCase()}
            </text>
          </g>
        ))}
      </g>
    </svg>
  );
}

type Trip = { target: Node; place: string; file: string; route: Node[]; leg: number; t: number; auto: boolean };

export function HeroStage({ reduceMotion, start }: { reduceMotion: boolean; start: number }) {
  const [city, setCity] = useState<City | null>(null);
  const [status, setStatus] = useState<CloudStatus>('off');
  const [stepsDone, setStepsDone] = useState(0);
  const [hover, setHover] = useState<string | null>(null);
  const [tripInfo, setTripInfo] = useState<{ place: string; file: string; at: Point } | null>(null);
  const [homeDistrict, setHomeDistrict] = useState('Home');
  const [recent, setRecent] = useState([{ file: 'Album-cover.png', place: 'Studio' }, { file: 'Budget-2026.xlsx', place: 'Office' }]);

  const stageRef = useRef<HTMLDivElement>(null);
  const phoneRef = useRef<HTMLDivElement>(null);
  const screenRef = useRef<HTMLDivElement>(null);
  const routeRef = useRef<SVGPathElement>(null);
  const previewRef = useRef<SVGPathElement>(null);
  const packetRef = useRef<HTMLDivElement>(null);
  const cursorRef = useRef<HTMLDivElement>(null);
  const tripRef = useRef<Trip | null>(null);
  const statusRef = useRef<CloudStatus>('off');
  const lastTouch = useRef(0);
  const fileIndex = useRef(0);
  const progress = useMotionValue(0);

  useEffect(() => { statusRef.current = status; }, [status]);

  // A new panel size redraws the plan.
  useEffect(() => {
    const stage = stageRef.current;
    if (!stage) return;
    let size = { width: 0, height: 0 };
    const observer = new ResizeObserver(([entry]) => {
      const { width, height } = entry.contentRect;
      // A phone's URL bar showing or hiding only nudges the height; the plan stays as it is.
      if (width === size.width && Math.abs(height - size.height) < 140) return;
      size = { width, height };
      const spacing = width >= 1800 ? CITY.spacingLarge : width >= 1024 ? CITY.spacing : CITY.spacingSmall;
      tripRef.current = null;
      setCity(createCity(width, height, spacing));
      if (statusRef.current === 'sending' || statusRef.current === 'done') setStatus('on');
    });
    observer.observe(stage);
    return () => observer.disconnect();
  }, []);

  const plan = useMemo(() => (city ? <CityPlan city={city} /> : null), [city]);

  /** Where the phone stands on the plan: trips start under it. */
  const phoneNode = (c: City): Node | null => {
    const phone = phoneRef.current;
    if (!phone) return null;
    return c.nearestNode(phone.offsetLeft + phone.offsetWidth / 2, phone.offsetTop + phone.offsetHeight * 0.62);
  };

  const turnOn = () => {
    if (statusRef.current !== 'off') return;
    lastTouch.current = performance.now();
    if (reduceMotion) { setStepsDone(3); setStatus('on'); return; }
    setStatus('starting');
    setStepsDone(0);
  };

  // Start-up steps tick by, then the cloud is on.
  useEffect(() => {
    if (status !== 'starting') return;
    if (stepsDone >= 3) { const t = setTimeout(() => setStatus('on'), 350); return () => clearTimeout(t); }
    const t = setTimeout(() => setStepsDone((n) => n + 1), START_STEP_MS);
    return () => clearTimeout(t);
  }, [status, stepsDone]);

  // If nobody turns it on, it turns itself on a few seconds after the intro, so the page shows the cloud working.
  useEffect(() => {
    if (status !== 'off') return;
    const t = setTimeout(() => { if (statusRef.current === 'off') turnOn(); }, (start + 4.5) * 1000);
    return () => clearTimeout(t);
  }, [status, start]);

  // A visitor's tap always wins: it can replace a trip the stage started on its own.
  const canSend = () => statusRef.current === 'on' || statusRef.current === 'done' || (statusRef.current === 'sending' && !!tripRef.current?.auto);

  const send = (target: Node, place: string, auto = false) => {
    if (!city || !canSend()) return;
    const from = phoneNode(city);
    if (!from) return;
    const route = [from, ...walk(from, target)];
    if (route.length < 2) return;
    const file = FILES[fileIndex.current++ % FILES.length];
    tripRef.current = { target, place, file, route, leg: 0, t: 0, auto };
    progress.set(0);
    setTripInfo({ place, file, at: city.toWorld(target.i, target.j) });
    setStatus('sending');
  };

  // After the check, back to on; the flag stays a moment longer.
  useEffect(() => {
    if (status !== 'done') return;
    const t = setTimeout(() => { setStatus('on'); setTripInfo(null); }, 2600);
    return () => clearTimeout(t);
  }, [status]);

  // Now and then, with nobody tapping, a file goes to one of the laptops already using this cloud.
  useEffect(() => {
    if (!city || reduceMotion || status !== 'on') return;
    const t = setTimeout(() => {
      if (statusRef.current !== 'on' || performance.now() - lastTouch.current < QUIET_TRIP_MS) return;
      const d = CITY.devices[fileIndex.current % CITY.devices.length];
      const node = city.nearestNode(d.x * city.width, d.y * city.height);
      const at = city.toWorld(node.i, node.j);
      send(node, city.districtAt(at.x, at.y), true);
    }, QUIET_TRIP_MS);
    return () => clearTimeout(t);
  }, [city, status, reduceMotion]);

  // One frame loop moves the packet and draws its route, only while the stage is on screen and the tab is visible.
  useEffect(() => {
    const stage = stageRef.current;
    if (!city || !stage) return;
    let frame = 0;
    let onScreen = true;
    let last = performance.now();
    const node = phoneNode(city);
    if (node) {
      const at = city.toWorld(node.i, node.j);
      setHomeDistrict(city.districtAt(at.x, at.y));
    }

    const loop = (now: number) => {
      const dt = Math.min((now - last) / 1000, 0.05);
      last = now;
      const trip = tripRef.current;
      if (trip && statusRef.current === 'sending') {
        if (reduceMotion) { trip.leg = trip.route.length - 1; trip.t = 0; }
        else {
          let move = SPEED * dt;
          while (move > 0 && trip.leg < trip.route.length - 1) {
            const left = 1 - trip.t;
            if (move < left) { trip.t += move; move = 0; } else { move -= left; trip.leg += 1; trip.t = 0; }
          }
        }
        const legs = trip.route.length - 1;
        const done = trip.leg >= legs;
        const a = city.toWorld(trip.route[Math.min(trip.leg, legs)].i, trip.route[Math.min(trip.leg, legs)].j);
        const b = city.toWorld(trip.route[Math.min(trip.leg + 1, legs)].i, trip.route[Math.min(trip.leg + 1, legs)].j);
        const pos = { x: a.x + (b.x - a.x) * trip.t, y: a.y + (b.y - a.y) * trip.t };
        progress.set(done ? 1 : (trip.leg + trip.t) / legs);
        if (packetRef.current) packetRef.current.style.transform = `translate(${pos.x}px, ${pos.y}px)`;
        const rest = trip.route.slice(trip.leg + 1).map((n) => city.toWorld(n.i, n.j));
        routeRef.current?.setAttribute('d', done ? '' : pathFrom([pos, ...rest]));
        if (done) {
          const finished = { file: trip.file, place: trip.place };
          tripRef.current = null;
          setRecent((list) => [finished, ...list].slice(0, 3));
          setStatus('done');
        }
      } else if (routeRef.current?.getAttribute('d')) {
        routeRef.current.setAttribute('d', '');
      }
      frame = requestAnimationFrame(loop);
    };
    const sync = () => {
      const run = onScreen && !document.hidden;
      if (run && !frame) { last = performance.now(); frame = requestAnimationFrame(loop); }
      else if (!run && frame) { cancelAnimationFrame(frame); frame = 0; }
    };
    const io = new IntersectionObserver(([e]) => { onScreen = e.isIntersecting; sync(); });
    frame = requestAnimationFrame(loop);
    io.observe(stage);
    document.addEventListener('visibilitychange', sync);
    return () => { cancelAnimationFrame(frame); io.disconnect(); document.removeEventListener('visibilitychange', sync); };
  }, [city, reduceMotion, progress]);

  const onPhone = (target: EventTarget | null) => target instanceof Element && !!target.closest('.en-phone-spot');
  const onCopy = (stage: HTMLElement, x: number, y: number) => {
    const copy = stage.parentElement?.querySelector('.en-copy')?.getBoundingClientRect();
    const margin = 32;
    return !!copy && x > copy.left - margin && x < copy.right + margin && y > copy.top - margin && y < copy.bottom + margin;
  };

  const handleTap = (e: ReactMouseEvent<HTMLDivElement>) => {
    if (!city || onPhone(e.target) || onCopy(e.currentTarget, e.clientX, e.clientY)) return;
    lastTouch.current = performance.now();
    if (statusRef.current === 'off') { turnOn(); return; }
    if (!canSend()) return;
    const box = e.currentTarget.getBoundingClientRect();
    const x = e.clientX - box.left;
    const y = e.clientY - box.top;
    send(city.nearestNode(x, y), city.districtAt(x, y));
  };

  const handlePointer = (e: ReactPointerEvent<HTMLDivElement>) => {
    const tag = cursorRef.current;
    if (!city || !tag) return;
    const free = e.pointerType === 'mouse' && !onPhone(e.target) && !onCopy(e.currentTarget, e.clientX, e.clientY) && canSend();
    const box = e.currentTarget.getBoundingClientRect();
    const x = e.clientX - box.left;
    const y = e.clientY - box.top;
    tag.style.transform = `translate(${x}px, ${y}px)`;
    tag.style.opacity = free ? '1' : '0';
    e.currentTarget.style.cursor = free ? 'crosshair' : '';
    const name = free ? city.districtAt(x, y) : null;
    if (name !== hover) setHover(name);
    // A dotted preview of the way the file would go.
    const from = phoneNode(city);
    if (free && from) {
      const to = city.nearestNode(x, y);
      previewRef.current?.setAttribute('d', pathFrom([from, ...walk(from, to)].map((n) => city.toWorld(n.i, n.j))));
    } else previewRef.current?.setAttribute('d', '');
  };
  const handleLeave = () => {
    if (cursorRef.current) cursorRef.current.style.opacity = '0';
    previewRef.current?.setAttribute('d', '');
    setHover(null);
  };

  const live = status !== 'off';
  const deviceDots = city ? CITY.devices.map((d) => {
    const n = city.nearestNode(d.x * city.width, d.y * city.height);
    return { ...d, at: city.toWorld(n.i, n.j) };
  }) : [];

  return (
    <div ref={stageRef} onClick={handleTap} onPointerMove={handlePointer} onPointerLeave={handleLeave} className="absolute inset-0">
      {city && (
        <>
          <m.div
            key={start}
            aria-hidden
            initial={{ '--en-reveal': reduceMotion ? '170%' : '0%' } as Record<string, string>}
            animate={{ '--en-reveal': '170%' } as Record<string, string>}
            transition={{ duration: reduceMotion ? 0 : 1.8, delay: reduceMotion ? 0 : start, ease: EASE_OUT }}
            className="en-reveal pointer-events-none absolute inset-0"
          >
            <div className="en-plan absolute inset-0">
              {plan}
              {CITY.districts.map((d) => (
                <span
                  key={d.name}
                  style={{ left: `${d.x * 100}%`, top: `${d.y * 100}%` }}
                  className={['en-district absolute -translate-x-1/2 -translate-y-1/2 font-bold whitespace-nowrap',
                    live && d.name === (tripInfo?.place ?? homeDistrict) ? 'en-district-on' : '',
                    d.name === hover ? 'en-district-hover' : ''].join(' ')}
                >
                  {d.name}
                </span>
              ))}
              <svg aria-hidden className="absolute inset-0 size-full overflow-visible">
                <path ref={previewRef} fill="none" strokeWidth={3} strokeLinecap="round" strokeLinejoin="round" strokeDasharray="1 9" stroke="var(--gs-text)" strokeOpacity={0.6} />
                <path ref={routeRef} fill="none" strokeWidth={4} strokeLinecap="round" strokeLinejoin="round" stroke="var(--gs-primary)" />
              </svg>
              {/* Laptops already using this cloud: grey while it rests, lit once it's on */}
              {deviceDots.map((d) => (
                <span key={d.label} style={{ left: d.at.x, top: d.at.y }} className={`absolute -translate-x-1/2 -translate-y-1/2 transition-opacity duration-500 ${tripInfo && Math.hypot(tripInfo.at.x - d.at.x, tripInfo.at.y - d.at.y) < 8 ? 'opacity-0' : live ? 'opacity-100' : 'opacity-40'}`}>
                  <span className="en-device flex items-center gap-1.5 rounded-md px-2 py-1 text-[11px] font-semibold whitespace-nowrap">
                    {d.label === 'Tablet' ? <MonitorSmartphone aria-hidden className="size-3.5" /> : <Laptop aria-hidden className="size-3.5" />}
                    {d.label}
                    <span className={`size-1.5 rounded-full ${live ? 'bg-gs-success' : 'bg-gs-text-3'}`} />
                  </span>
                </span>
              ))}
            </div>
          </m.div>

          {/* Where the file is going */}
          <AnimatePresence>
            {tripInfo && (
              <m.div
                key={`${tripInfo.at.x}:${tripInfo.at.y}:${tripInfo.file}`}
                initial={{ opacity: 0, transform: 'translateY(-16px) scale(0.8)' }}
                animate={{ opacity: 1, transform: 'translateY(0px) scale(1)' }}
                exit={{ opacity: 0, transform: 'translateY(0px) scale(0.8)' }}
                transition={{ type: 'spring', stiffness: 420, damping: 24 }}
                style={{ left: tripInfo.at.x, top: tripInfo.at.y }}
                className="pointer-events-none absolute z-10"
              >
                <span className="en-flag absolute bottom-[18px] left-0 flex -translate-x-1/2 items-center gap-2 rounded-full py-1.5 pr-3.5 pl-1.5 text-[12.5px] font-semibold whitespace-nowrap">
                  <span className="grid size-6 place-items-center rounded-full bg-gs-text text-gs-bg"><Laptop aria-hidden className="size-3" /></span>
                  Your laptop in {tripInfo.place}
                  <span className="font-mono text-[11px] font-medium text-gs-text-2">{status === 'done' ? 'arrived ✓' : tripInfo.file}</span>
                </span>
                <span className="en-flag-stem absolute bottom-0 left-0 h-[18px] w-[2px] -translate-x-1/2" />
                <span className="absolute top-0 left-0 size-2.5 -translate-x-1/2 -translate-y-1/2 rounded-full bg-gs-text" />
              </m.div>
            )}
          </AnimatePresence>

          {/* The file on its way */}
          <div ref={packetRef} aria-hidden className={`pointer-events-none absolute top-0 left-0 z-10 transition-opacity duration-300 ${status === 'sending' ? 'opacity-100' : 'opacity-0'}`}>
            <span className="en-packet absolute grid size-7 -translate-x-1/2 -translate-y-1/2 place-items-center rounded-md border border-gs-text bg-gs-secondary text-gs-on-secondary">
              <FileImage className="size-4" />
            </span>
          </div>

          <div ref={cursorRef} aria-hidden className="pointer-events-none absolute top-0 left-0 z-10 opacity-0 transition-opacity duration-200">
            <span className="en-cursor-ring absolute top-0 left-0 size-7 -translate-x-1/2 -translate-y-1/2 rounded-full" />
            <span className="en-cursor-tag absolute top-4 left-4 rounded-full px-3 py-1.5 text-[12px] font-semibold whitespace-nowrap">Open a file in {hover}</span>
          </div>

          <div ref={phoneRef} className="en-phone-spot">
            <span aria-hidden className="en-phone-glow pointer-events-none absolute" />
            <DriveTether live={live} moving={status === 'sending'} />
            <m.div
              initial={reduceMotion ? false : { opacity: 0, transform: 'translateY(-70px) rotate(-5deg)' }}
              animate={{ opacity: 1, transform: 'translateY(0px) rotate(0deg)' }}
              transition={{ type: 'spring', stiffness: 120, damping: 16, delay: 0.15 }}
              className="relative"
            >
              <PhoneApp
                screenRef={screenRef}
                status={status}
                stepsDone={stepsDone}
                progress={progress}
                file={tripInfo?.file ?? ''}
                place={tripInfo?.place ?? ''}
                recent={recent}
                onTurnOn={turnOn}
              />
            </m.div>
          </div>
        </>
      )}
    </div>
  );
}
