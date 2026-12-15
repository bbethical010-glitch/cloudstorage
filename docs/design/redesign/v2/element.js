/* Enablit core element — four candidate designs, every real cloud state.
   Only shapes, transforms, opacity and dash offsets are used, so each one maps 1:1 to Compose Canvas.
   Every animation's 0% frame is the resting pose, so pausing (reduced motion) shows a sensible still. */
(function () {
  const C = { ink: '#1A1A1A', y: '#FFCC00', yc: '#FFF1B8', r: '#E63B2E', rc: '#FFDAD6', b: '#0055FF', bc: '#D6E3FF', paper: '#F5F0E8', p4: '#E2DDD4', dim: '#D6D1C9', w: '#FFFFFF', g: '#8A8A8A' };
  const SW = 3;

  const STATES = [
    { id: 'off', name: 'Off', line: 'Your cloud is resting' },
    { id: 'starting', name: 'Starting', line: 'Waking up…' },
    { id: 'on', name: 'On', line: 'Your cloud is on' },
    { id: 'busy', name: 'Moving files', line: 'Sending 3 files' },
    { id: 'waiting', name: 'Reconnecting', line: 'Getting back online…' },
    { id: 'local', name: 'Home Wi-Fi only', line: 'Only on your Wi-Fi' },
    { id: 'nofolder', name: 'Folder missing', line: 'Can’t find your folder' },
    { id: 'offline', name: 'No internet', line: 'Waiting for internet' },
    { id: 'needs', name: 'Needs you', line: 'Needs your help' }
  ];

  const KINDS = {
    fire: { name: 'The Fire, improved', short: 'Fire' },
    weather: { name: 'The Weather', short: 'Weather' },
    puff: { name: 'The Puff', short: 'Puff' },
    balloon: { name: 'The Balloon', short: 'Balloon' },
    cloudphone: { name: 'The Cloud Phone', short: 'Cloud Phone' },
    trio: { name: 'The Trio', short: 'Trio' },
    house: { name: 'The House', short: 'House' },
    sun: { name: 'The Sunrise', short: 'Sunrise' },
    orbit: { name: 'The Orbit', short: 'Orbit' },
    clay: { name: 'Living Clay', short: 'Clay' }
  };

  const css = `
  .el svg{width:100%;height:100%;display:block;overflow:visible}
  .el svg *{transform-box:view-box}
  @keyframes e-bob{0%,100%{transform:translateY(0)}50%{transform:translateY(-5px)}}
  @keyframes e-sway{0%,100%{transform:rotate(0)}25%{transform:rotate(5deg)}75%{transform:rotate(-5deg)}}
  @keyframes e-spin{to{transform:rotate(360deg)}}
  @keyframes e-dash{to{stroke-dashoffset:-36}}
  @keyframes e-blink{0%,100%{opacity:1}50%{opacity:.25}}
  @keyframes e-glow{0%,100%{opacity:.25}50%{opacity:.6}}
  @keyframes e-hop{0%,100%{transform:translateY(0)}40%{transform:translateY(-8px)}60%{transform:translateY(0)}}
  @keyframes e-in1{0%{transform:translateY(26px);opacity:.25}25%,100%{transform:translateY(0);opacity:1}}
  @keyframes e-in2{0%,20%{transform:translateY(-30px);opacity:0}50%,100%{transform:translateY(0);opacity:1}}
  @keyframes e-in3{0%,45%{transform:translateY(-30px);opacity:0}75%,100%{transform:translateY(0);opacity:1}}
  @keyframes e-flick{0%,12%{opacity:0}18%{opacity:1}24%{opacity:.2}34%,100%{opacity:1}}
  @keyframes e-rise{0%{transform:translateY(60px)}70%,100%{transform:translateY(0)}}
  @keyframes e-fly{0%{transform:translate(0,0) scale(.5);opacity:0}15%{opacity:1}100%{transform:translate(var(--dx),var(--dy)) scale(1);opacity:0}}
  .e-bob{animation:e-bob 5s ease-in-out infinite}
  .e-bob.fast{animation-duration:2.4s}
  .e-sway{animation:e-sway 6s ease-in-out infinite;transform-origin:100px 56px}
  .e-spin{animation:e-spin 40s linear infinite;transform-origin:100px 100px}
  .e-spin.fast{animation-duration:10s}.e-spin.orbit{animation-duration:18s}.e-spin.orbit.fast{animation-duration:5s}.e-spin.quick{animation-duration:1.6s}
  .e-dash{animation:e-dash 1.4s linear infinite}
  .e-blink{animation:e-blink 1.6s ease-in-out infinite}
  .e-glow{animation:e-glow 4s ease-in-out infinite}
  .e-hop{animation:e-hop 2.2s ease-in-out infinite}
  .e-in1{animation:e-in1 2.6s ease-out infinite}.e-in2{animation:e-in2 2.6s ease-out infinite}.e-in3{animation:e-in3 2.6s ease-out infinite}
  .e-flick{animation:e-flick 2.4s linear infinite}
  .e-rise{animation:e-rise 2.6s cubic-bezier(.2,.7,.2,1) infinite}
  .e-fly{animation:e-fly 1.8s ease-out infinite}
  @keyframes c-breathe{0%,100%{transform:translateY(0) scale(1)}50%{transform:translateY(-4px) scale(1.04)}}
  @keyframes c-shad{0%,100%{transform:scaleX(1);opacity:1}50%{transform:scaleX(.86);opacity:.7}}
  @keyframes c-out{0%{transform:translate(0,0) scale(.2);opacity:0}18%{transform:translate(calc(var(--dx)*.15),calc(var(--dy)*.15)) scale(1);opacity:1}100%{transform:translate(var(--dx),var(--dy)) scale(.5);opacity:0}}
  @keyframes c-in{0%{transform:translate(var(--dx),var(--dy)) scale(.5);opacity:0}20%{opacity:1}80%{transform:translate(0,0) scale(1);opacity:1}100%{transform:translate(0,0) scale(.2);opacity:0}}
  @keyframes f-sway{0%,100%{transform:rotate(0)}30%{transform:rotate(2.5deg)}70%{transform:rotate(-2.5deg)}}
  @keyframes f-lick{0%,100%{transform:scale(1,1)}50%{transform:scale(.97,1.05)}}
  @keyframes f-grow{0%{transform:scale(.12);opacity:.6}60%,100%{transform:scale(1);opacity:1}}
  @keyframes f-spark{0%{transform:translateY(0) rotate(0);opacity:0}15%{opacity:1}100%{transform:translateY(var(--rise)) rotate(120deg);opacity:0}}
  @keyframes f-smoke{0%{transform:translateY(0) scale(.6);opacity:0}25%{opacity:1}100%{transform:translateY(-56px) scale(1.3);opacity:0}}
  .f-sway{animation:f-sway 3.2s ease-in-out infinite;transform-origin:100px 154px}.f-sway.fast{animation-duration:1.6s}
  .f-lick{animation:f-lick 1.9s ease-in-out infinite;transform-origin:100px 154px}.f-lick.fast{animation-duration:.9s}
  .f-grow{animation:f-grow 2.8s cubic-bezier(.2,.7,.2,1) infinite;transform-origin:100px 156px}
  .f-spark{animation:f-spark 3.2s ease-out infinite both}
  .f-smoke{animation:f-smoke 2.6s ease-out infinite both}
  @keyframes w-drift{0%,100%{transform:translateX(0)}25%{transform:translateX(6px)}75%{transform:translateX(-6px)}}
  @keyframes w-pulse{0%,100%{transform:scale(1)}50%{transform:scale(1.15)}}
  @keyframes w-rain{0%{transform:translateY(0);opacity:.9}100%{transform:translateY(44px);opacity:0}}
  @keyframes w-snow-l{0%{transform:translate(0,0);opacity:.9}50%{transform:translate(8px,24px)}100%{transform:translate(0,48px);opacity:0}}
  @keyframes w-snow-r{0%{transform:translate(0,0);opacity:.9}50%{transform:translate(-8px,24px)}100%{transform:translate(0,48px);opacity:0}}
  @keyframes w-flash{0%,20%{opacity:1}22%,56%{opacity:.15}58%,66%{opacity:1}68%,96%{opacity:.15}100%{opacity:1}}
  @keyframes w-wind{0%{stroke-dashoffset:0}35%{stroke-dashoffset:-1}35.1%{stroke-dashoffset:1}100%{stroke-dashoffset:0}}
  @keyframes w-fog{0%,100%{transform:translateX(0);opacity:.9}50%{transform:translateX(12px);opacity:.35}}
  @keyframes w-twinkle{0%,100%{transform:scale(1);opacity:1}50%{transform:scale(.6);opacity:.3}}
  @keyframes w-rise{0%{transform:translateY(30px)}100%{transform:translateY(0)}}
  @keyframes w-arrow{0%,100%{transform:translateY(0)}50%{transform:translateY(-8px)}}
  .w-drift{animation:w-drift 6s ease-in-out infinite}
  .w-turn{animation:e-spin 48s linear infinite}
  .w-pulse{animation:w-pulse 3s ease-in-out infinite}
  .w-rain{animation:w-rain .8s ease-in infinite both}
  .w-snow.l{animation:w-snow-l 2.2s ease-in infinite both}.w-snow.r{animation:w-snow-r 2.2s ease-in infinite both}
  .w-flash{animation:w-flash 3s linear infinite}
  .w-wind{animation:w-wind 2.4s ease-in-out infinite}
  .w-fog{animation:w-fog 3.4s ease-in-out infinite}
  .w-twinkle{animation:w-twinkle 2s ease-in-out infinite}
  .w-rise{animation:w-rise 3s ease-in-out infinite alternate}
  .w-arrow{animation:w-arrow 2s ease-in-out infinite}
  @keyframes p-pop{0%{transform:scale(0)}22%{transform:scale(1.12)}32%,100%{transform:scale(1)}}
  @keyframes p-bob{0%,100%{transform:scale(1)}50%{transform:scale(1.06)}}
  @keyframes p-str{0%,55%{opacity:0}75%,100%{opacity:1}}
  .p-pop{animation:p-pop 3s cubic-bezier(.3,.7,.3,1) infinite both}
  .p-bob{animation:p-bob 4.5s ease-in-out infinite both}.p-bob.fast{animation-duration:1.8s}.p-bob.slow{animation-duration:7s}
  .p-str{animation:p-str 2.6s linear infinite}
  .c-breathe{animation:c-breathe 5s ease-in-out infinite;transform-origin:100px 150px}
  .c-breathe.fast{animation-duration:2.4s}.c-breathe.slow{animation-duration:8s}
  .c-shad{animation:c-shad 5s ease-in-out infinite;transform-origin:103px 176px}
  .c-shad.fast{animation-duration:2.4s}.c-shad.slow{animation-duration:8s}
  .c-out{animation:c-out 1.8s ease-out infinite}.c-in{animation:c-in 1.8s ease-in infinite}
  `;

  const st = (fill, extra = '') => `fill="${fill}" stroke="${C.ink}" stroke-width="${SW}" stroke-linejoin="round" ${extra}`;
  const badge = () => `<g class="e-hop"><polygon points="166,10 194,58 138,58" ${st(C.r)}/><rect x="163.5" y="27" width="5" height="17" rx="2" fill="${C.w}"/><circle cx="166" cy="50" r="3" fill="${C.w}"/></g>`;
  const flyers = (x, y, dx, dy) => [0, 0.6, 1.2].map(d => `<rect class="e-fly" style="--dx:${dx}px;--dy:${dy}px;animation-delay:${d}s;transform-origin:${x + 6}px ${y + 7}px" x="${x}" y="${y}" width="12" height="14" rx="2" ${st(C.w, 'stroke-width="2.5"')}/>`).join('');

  /* ---------- 1 · The Trio: square = your files, circle = your link to the world, triangle = you ---------- */
  function trio(s) {
    const floor = `<line x1="34" y1="170" x2="166" y2="170" stroke="${C.ink}" stroke-width="${SW}" stroke-linecap="round"/>`;
    const sq = (fill = C.b, extra = '') => `<rect x="72" y="111" width="56" height="57" rx="7" ${st(fill, extra)}/>`;
    const ci = (fill = C.y, extra = '') => `<circle cx="100" cy="83" r="28" ${st(fill, extra)}/>`;
    const triTop = (fill = C.r) => `<polygon points="100,55 77,18 123,18" ${st(fill)}/>`;
    const triFloor = `<g class="e-hop"><polygon points="138,168 182,168 160,128" ${st(C.r)}/><rect x="157.5" y="141" width="5" height="14" rx="2" fill="${C.w}"/><circle cx="160" cy="161" r="2.8" fill="${C.w}"/></g>`;
    switch (s) {
      case 'off':
        return floor + `<rect x="30" y="120" width="48" height="48" rx="7" ${st(C.bc)}/><circle cx="108" cy="147" r="21" ${st(C.yc)}/><polygon points="136,168 176,168 156,134" ${st(C.rc)}/>`;
      case 'starting':
        return floor + `<g class="e-in1">${sq()}</g><g class="e-in2">${ci()}</g><g class="e-in3">${triTop()}</g>`;
      case 'on':
        return floor + sq() + `<g class="e-bob">${ci()}<g class="e-sway">${triTop()}</g></g>`;
      case 'busy':
        return floor + sq() + `<g class="e-bob fast">${ci()}${triTop()}</g>` + flyers(94, 104, 74, -78);
      case 'waiting':
        return floor + sq() + `<circle class="e-dash" cx="100" cy="83" r="28" fill="${C.paper}" stroke="${C.ink}" stroke-width="${SW}" stroke-dasharray="10 8"/>` + `<g class="e-blink">${triTop(C.rc)}</g>`;
      case 'local':
        return floor + sq() + `<circle cx="100" cy="83" r="28" fill="${C.paper}"/><path d="M72 83 A28 28 0 0 0 128 83 Z" fill="${C.y}"/><circle cx="100" cy="83" r="28" fill="none" stroke="${C.ink}" stroke-width="${SW}"/><line x1="72" y1="83" x2="128" y2="83" stroke="${C.ink}" stroke-width="2"/>` + triTop();
      case 'nofolder':
        return floor + sq('none', `stroke-dasharray="9 7" stroke="${C.g}"`) + ci() + triFloor;
      case 'offline':
        return floor + sq() + `<circle cx="100" cy="83" r="28" fill="${C.p4}" stroke="${C.g}" stroke-width="${SW}" stroke-dasharray="9 7"/>` + triTop(C.rc);
      case 'needs':
        return floor + sq() + ci() + triFloor;
    }
  }

  /* ---------- 2 · The House: lit windows = on, the path out of the door = your link ---------- */
  function house(s) {
    const lit = !['off', 'needs'].includes(s);
    const ground = `<line x1="20" y1="170" x2="128" y2="170" stroke="${C.ink}" stroke-width="${SW}" stroke-linecap="round"/>`;
    let path = `<line x1="128" y1="170" x2="194" y2="170" stroke="${C.ink}" stroke-width="${SW}" stroke-linecap="round"/>`;
    if (s === 'waiting') path = `<line class="e-dash" x1="128" y1="170" x2="194" y2="170" stroke="${C.ink}" stroke-width="${SW}" stroke-dasharray="10 8" stroke-linecap="round"/>`;
    if (s === 'offline') path = `<line x1="128" y1="170" x2="150" y2="170" stroke="${C.ink}" stroke-width="${SW}" stroke-linecap="round"/><line x1="174" y1="170" x2="194" y2="170" stroke="${C.g}" stroke-width="${SW}" stroke-linecap="round" stroke-dasharray="6 6"/>`;
    if (s === 'local') path = `<line x1="128" y1="170" x2="164" y2="170" stroke="${C.ink}" stroke-width="${SW}" stroke-linecap="round"/><line x1="166" y1="152" x2="166" y2="170" stroke="${C.ink}" stroke-width="${SW}" stroke-linecap="round"/><line x1="176" y1="152" x2="176" y2="170" stroke="${C.ink}" stroke-width="${SW}" stroke-linecap="round"/><line x1="163" y1="158" x2="179" y2="158" stroke="${C.ink}" stroke-width="2.5"/>`;
    const roof = `<polygon points="40,94 160,94 100,38" ${st(s === 'off' ? C.rc : C.r)}/>`;
    const body = `<rect x="52" y="92" width="96" height="78" ${st(s === 'off' ? C.p4 : C.w)}/>`;
    const door = s === 'nofolder' ? `<rect x="89" y="128" width="22" height="42" fill="${C.paper}" stroke="${C.g}" stroke-width="${SW}" stroke-dasharray="7 5"/>` : `<rect x="89" y="128" width="22" height="42" ${st(s === 'off' ? C.bc : C.b)}/><circle cx="105" cy="150" r="2.4" fill="${C.w}"/>`;
    const win = (x) => {
      const base = `<rect x="${x}" y="106" width="20" height="20" ${st(lit ? C.y : (s === 'needs' ? C.yc : C.ink))}/>`;
      if (s === 'starting') return `<rect x="${x}" y="106" width="20" height="20" ${st(C.ink)}/><rect class="e-flick" x="${x}" y="106" width="20" height="20" ${st(C.y)}/>`;
      return base + `<line x1="${x + 10}" y1="106" x2="${x + 10}" y2="126" stroke="${C.ink}" stroke-width="2"/>`;
    };
    const glow = ['on', 'busy', 'local'].includes(s) ? `<rect class="e-glow" x="54" y="97" width="38" height="38" rx="10" fill="${C.y}"/><rect class="e-glow" x="108" y="97" width="38" height="38" rx="10" fill="${C.y}" style="animation-delay:.6s"/>` : '';
    let out = ground + path + body + glow + roof + win(62) + win(118) + door;
    if (s === 'busy') out += flyers(108, 152, 76, 0);
    if (s === 'nofolder' || s === 'needs') out += badge();
    return out;
  }

  /* ---------- 3 · The Sunrise: the sun comes up when your cloud is on ---------- */
  function sun(s) {
    const rays = (cls = '', alt = false) => `<g class="${cls}">${Array.from({ length: 12 }, (_, i) => `<rect x="97" y="${alt && i % 2 ? 46 : 42}" width="6" height="${alt && i % 2 ? 10 : 14}" rx="3" fill="${C.ink}" transform="rotate(${i * 30} 100 100)" ${alt && i % 2 ? 'class="e-blink"' : ''}/>`).join('')}</g>`;
    const disc = (fill = C.y, extra = '') => `<circle cx="100" cy="100" r="34" ${st(fill, extra)}/>`;
    const horizon = `<line x1="14" y1="150" x2="186" y2="150" stroke="${C.ink}" stroke-width="${SW}" stroke-linecap="round"/><line x1="44" y1="164" x2="84" y2="164" stroke="${C.ink}" stroke-width="2.5" stroke-linecap="round"/><line x1="112" y1="164" x2="160" y2="164" stroke="${C.ink}" stroke-width="2.5" stroke-linecap="round"/>`;
    const clip = `<defs><clipPath id="sky-${s}"><rect x="0" y="0" width="200" height="148.5"/></clipPath></defs>`;
    let sky;
    switch (s) {
      case 'off': sky = `<g transform="translate(0 64)">${disc(C.yc)}</g>`; break;
      case 'starting': sky = `<g class="e-rise">${rays()}${disc()}</g>`; break;
      case 'on': sky = rays('e-spin') + disc(); break;
      case 'busy': sky = rays('e-spin fast') + disc() + flyers(96, 92, 80, -40); break;
      case 'waiting': sky = rays('', true) + disc(); break;
      case 'local': sky = `<g transform="translate(0 30)">${rays('e-spin')}${disc()}</g>`; break;
      case 'nofolder': sky = rays('e-spin') + disc(); break;
      case 'offline': sky = disc(C.p4, `stroke="${C.g}" stroke-dasharray="9 7"`); break;
      case 'needs': sky = disc(C.yc); break;
    }
    let out = clip + `<g clip-path="url(#sky-${s})">${sky}</g>` + horizon;
    if (s === 'nofolder' || s === 'needs') out += badge();
    return out;
  }

  /* ---------- 4 · The Orbit: your phone at the centre, a little moon (your link) circling it ---------- */
  function orbit(s) {
    const r = s === 'local' ? 50 : 68;
    let ring = `<circle cx="100" cy="100" r="${r}" fill="none" stroke="${C.ink}" stroke-width="2.5"/>`;
    if (s === 'off') ring = `<circle cx="100" cy="100" r="68" fill="none" stroke="${C.dim}" stroke-width="2.5" stroke-dasharray="4 8"/>`;
    if (s === 'waiting') ring = `<circle class="e-dash" cx="100" cy="100" r="68" fill="none" stroke="${C.ink}" stroke-width="2.5" stroke-dasharray="10 8"/>`;
    if (s === 'offline') ring = `<circle cx="100" cy="100" r="68" fill="none" stroke="${C.g}" stroke-width="2.5" stroke-dasharray="300 128" transform="rotate(-62 100 100)"/>`;
    const planetFill = s === 'off' || s === 'needs' ? C.bc : s === 'nofolder' ? C.paper : C.b;
    const planet = `<circle cx="100" cy="100" r="34" ${st(planetFill, s === 'nofolder' ? `stroke-dasharray="9 7" stroke="${C.g}"` : '')}/><rect x="89" y="83" width="22" height="34" rx="5" ${st(C.w, 'stroke-width="2.5"')}/><line x1="96" y1="111" x2="104" y2="111" stroke="${C.ink}" stroke-width="2.5" stroke-linecap="round"/>`;
    const moon = (fill = C.y) => `<circle cx="100" cy="${100 - r}" r="12" ${st(fill)}/>`;
    let m;
    switch (s) {
      case 'off': m = `<circle cx="100" cy="168" r="12" ${st(C.yc)}/>`; break;
      case 'starting': m = `<g class="e-spin quick">${moon()}</g>`; break;
      case 'on': case 'local': case 'nofolder': m = `<g class="e-spin orbit">${moon()}</g>`; break;
      case 'busy': m = `<g class="e-spin orbit fast">${moon()}<rect x="62" y="44" width="10" height="12" rx="2" ${st(C.w, 'stroke-width="2.5"')} transform="rotate(-40 67 50)"/><rect x="40" y="74" width="9" height="11" rx="2" ${st(C.w, 'stroke-width="2.5"')}/></g>`; break;
      case 'waiting': m = `<g class="e-blink">${moon()}</g>`; break;
      case 'offline': m = `<circle cx="160" cy="68" r="12" ${st(C.p4, `stroke="${C.g}"`)}/>`; break;
      case 'needs': m = moon(C.yc); break;
    }
    let out = ring + planet + m;
    if (s === 'nofolder' || s === 'needs') out += badge();
    return out;
  }

  /* ---------- 5 · Living Clay: one soft pebble that rests, lifts, breathes and drips droplets ----------
     The outline morphs between hand-tuned shapes with the same 12 points, so Compose can blend them point by point. */
  const r1 = n => Math.round(n * 10) / 10;
  function blob(cx, cy, rx, ry, a, rot = -Math.PI / 2) {
    const n = a.length;
    const p = a.map((k, i) => { const t = rot + i * 2 * Math.PI / n; return [cx + Math.cos(t) * rx * (1 + k), cy + Math.sin(t) * ry * (1 + k)]; });
    let d = `M${r1(p[0][0])} ${r1(p[0][1])}`;
    for (let i = 0; i < n; i++) {
      const p0 = p[(i - 1 + n) % n], q1 = p[i], q2 = p[(i + 1) % n], p3 = p[(i + 2) % n];
      d += `C${r1(q1[0] + (q2[0] - p0[0]) / 6)} ${r1(q1[1] + (q2[1] - p0[1]) / 6)} ${r1(q2[0] - (p3[0] - q1[0]) / 6)} ${r1(q2[1] - (p3[1] - q1[1]) / 6)} ${r1(q2[0])} ${r1(q2[1])}`;
    }
    return d + 'Z';
  }
  // Smooth, low-frequency wobble (sum of a few slow waves) so the outline stays a soft pebble, never a polygon.
  const waves = (terms, n = 12) => Array.from({ length: n }, (_, i) => { const t = i * 2 * Math.PI / n; return terms.reduce((sum, [f, a, ph]) => sum + a * Math.cos(f * t + ph), 0); });
  const PEB = [
    waves([[1, 0.02, 0.3], [2, 0.07, 0.4], [3, 0.03, 1.0]]),
    waves([[1, 0.03, 1.2], [2, 0.05, 1.1], [3, 0.04, 2.2]]),
    waves([[1, 0.02, 2.4], [2, 0.08, 0.0], [3, 0.025, 3.4]])
  ];
  const WOB = [
    waves([[2, 0.06, 0.4], [3, 0.03, 1.0], [4, 0.045, 0.0]]),
    waves([[2, 0.08, 1.4], [3, 0.04, 2.0], [4, 0.045, 0.8]]),
    waves([[2, 0.05, 2.6], [3, 0.03, 0.2], [4, 0.045, 1.6]])
  ];
  const CLAY = { y: '#FFCC00', hi: '#FFF1B8', grain: '#B98C00', off: '#D9CFBF', offHi: '#ECE5DA', grey: '#D6D1C9' };
  function morph(shapes, dur, times) {
    const vals = shapes.concat([shapes[0]]);
    const kt = times || vals.map((_, i) => r1(i / (vals.length - 1) * 1000) / 1000).join(';');
    return `<animate attributeName="d" dur="${dur}s" repeatCount="indefinite" values="${vals.join(';')}" keyTimes="${kt}" calcMode="spline" keySplines="${Array(vals.length - 1).fill('.45 0 .55 1').join(';')}"/>`;
  }
  // A full pebble: hard ink shadow, clay body, soft highlight, a few grains of texture.
  function pebble(o) {
    const { shapes, dur = 0, fill = CLAY.y, hi = CLAY.hi, sh = 6, stroke = `stroke="${C.ink}"`, dash = '', grain = true, hiAt = [86, 78], times, fillAnim = '' } = o;
    const anim = dur ? morph(shapes, dur, times) : '';
    const shadow = sh ? `<path d="${shapes[0]}" fill="${C.ink}" transform="translate(${sh} ${sh})">${anim}</path>` : '';
    const body = `<path d="${shapes[0]}" fill="${fill}" ${stroke} stroke-width="${SW}" stroke-linejoin="round" ${dash}>${anim}${fillAnim}</path>`;
    const h = hi ? `<path d="${blob(hiAt[0], hiAt[1], 17, 11, [0.1, -0.05, 0.08, 0, -0.08, 0.04, 0.06, -0.04], -0.5)}" fill="${hi}" opacity=".85"/>` : '';
    const g = grain ? [[118, 112], [94, 126], [127, 90], [108, 134], [80, 108], [114, 72]].map(([x, y], i) => `<circle cx="${x}" cy="${y}" r="${i % 2 ? 1.1 : 1.5}" fill="${CLAY.grain}" opacity=".28"/>`).join('') : '';
    return shadow + body + h + g;
  }
  const floorShadow = (rx, cls = '') => `<ellipse class="${cls}" cx="103" cy="176" rx="${rx}" ry="6.5" fill="${C.p4}"/>`;
  const drop = (cx, cy, r = 7, fill = CLAY.y) => `<circle cx="${cx}" cy="${cy}" r="${r}" fill="${fill}" stroke="${C.ink}" stroke-width="2.5"/>`;
  const tear = () => `<g class="e-hop"><path d="M166 8C172 18 186 33 186 46A20 20 0 0 1 146 46C146 33 160 18 166 8Z" fill="${C.r}" stroke="${C.ink}" stroke-width="${SW}" stroke-linejoin="round"/><rect x="163.5" y="28" width="5" height="16" rx="2" fill="${C.w}"/><circle cx="166" cy="51" r="2.8" fill="${C.w}"/></g>`;

  function clay(s) {
    const lifted = (a, cy = 100, r = 54) => a.map(x => blob(100, cy, r * 1.1, r * 0.88, x));
    switch (s) {
      case 'off': {
        const flat = [blob(100, 146, 70, 26, PEB[0])];
        return floorShadow(76) + pebble({ shapes: flat, fill: CLAY.off, hi: CLAY.offHi, sh: 3, hiAt: [82, 136], grain: false });
      }
      case 'starting': {
        const flat = blob(100, 146, 70, 26, PEB[0]);
        const tall = blob(100, 92, 48, 60, PEB[1]);
        const round = blob(100, 100, 59, 48, PEB[0]);
        const times = '0;.2;.62;.8;1';
        const fillAnim = `<animate attributeName="fill" dur="3.2s" repeatCount="indefinite" values="${CLAY.off};${CLAY.off};${CLAY.y};${CLAY.y};${CLAY.off}" keyTimes="${times}"/>`;
        return `<ellipse cx="103" cy="176" rx="76" ry="6.5" fill="${C.p4}"><animate attributeName="rx" dur="3.2s" repeatCount="indefinite" values="76;76;40;46;76" keyTimes="${times}"/></ellipse>`
          + pebble({ shapes: [flat, flat, tall, round], dur: 3.2, times, sh: 5, hi: '', grain: false, fillAnim });
      }
      case 'on':
        return floorShadow(46, 'c-shad') + `<g class="c-breathe">${pebble({ shapes: lifted(PEB), dur: 9 })}</g>`;
      case 'busy': {
        const out = [[0, -40, -28], [0.6, -34, 24], [1.2, -46, -4]].map(([d, dx, dy]) => `<g class="c-out" style="--dx:${-dx}px;--dy:${dy}px;animation-delay:${d}s;transform-origin:150px 98px">${drop(150, 98)}</g>`).join('');
        const inn = [[0.3, 60, 18], [1.2, 56, -22]].map(([d, dx, dy]) => `<g class="c-in" style="--dx:${-dx}px;--dy:${dy}px;animation-delay:${d}s;transform-origin:52px 104px">${drop(52, 104, 6)}</g>`).join('');
        return floorShadow(46, 'c-shad fast') + out + inn + `<g class="c-breathe fast">${pebble({ shapes: lifted(WOB), dur: 2.4 })}</g>`;
      }
      case 'waiting':
        return floorShadow(50, 'c-shad slow') + `<g class="c-breathe slow">${pebble({ shapes: lifted(PEB, 102, 52), dur: 14, fill: CLAY.hi, hi: C.w, sh: 4, stroke: `stroke="${C.ink}" class="e-dash"`, dash: 'stroke-dasharray="10 8"' })}</g>`;
      case 'local':
        return `<circle cx="100" cy="100" r="86" fill="${C.bc}" stroke="${C.ink}" stroke-width="2" stroke-dasharray="3 7" stroke-linecap="round"/>` + floorShadow(44, 'c-shad') + `<g class="c-breathe">${pebble({ shapes: lifted(PEB, 100, 48).map(d => d), dur: 9 })}</g>`;
      case 'nofolder': {
        const bite = (a) => a.map((k, i) => (i === 3 ? -0.4 : (i === 2 || i === 4) ? k - 0.12 : k));
        return floorShadow(48) + pebble({ shapes: [blob(96, 104, 54, 52, bite(PEB[0]))], sh: 5, hiAt: [80, 84] })
          + `<path d="${blob(170, 112, 13, 12, PEB[2])}" fill="none" stroke="${C.g}" stroke-width="2.5" stroke-dasharray="6 5"/>` + tear();
      }
      case 'offline':
        return floorShadow(60) + pebble({ shapes: [blob(100, 128, 62, 40, PEB[2])], fill: CLAY.grey, hi: C.p4, sh: 0, stroke: `stroke="${C.g}"`, dash: 'stroke-dasharray="9 7"', grain: false, hiAt: [82, 114] })
          + `<polyline points="96,90 104,104 95,116 103,128" fill="none" stroke="${C.g}" stroke-width="2.5" stroke-linejoin="round" stroke-linecap="round"/>`;
      case 'needs':
        return floorShadow(56, 'c-shad slow') + `<g class="c-breathe slow">${pebble({ shapes: [blob(98, 120, 60, 46, PEB[1]), blob(98, 118, 58, 48, PEB[0])], dur: 7, sh: 5, hiAt: [80, 102] })}</g>` + tear();
    }
  }

  /* ---------- Phone-to-cloud family: the app's own story, "your phone becomes your cloud" ----------
     Clouds are unions of circles and rounded rectangles: every ink outline is drawn first, then every fill on top,
     so overlapping puffs read as one outlined cloud. Compose does the same with drawCircle/drawRoundRect in two passes. */
  const pf = (cx, cy, r, cls = '', d = 0) => ({ c: [cx, cy, r], cls, o: [cx, cy + r * 0.6], d });
  const rr = (x, y, w, h, rx, cls = '', d = 0) => ({ r: [x, y, w, h, rx], cls, o: [x + w / 2, y + h], d });
  function union(parts, o = {}) {
    const fill = o.fill || C.w, line = o.line || C.ink, pad = SW, sh = o.sh === undefined ? 5 : o.sh;
    const attr = (p, dx, dy) => p.cls ? ` class="${p.cls}" style="transform-origin:${p.o[0] + dx}px ${p.o[1] + dy}px;animation-delay:${p.d}s"` : '';
    const shape = (p, grow, f, dx = 0, dy = 0) => p.c
      ? `<circle${attr(p, dx, dy)} cx="${p.c[0] + dx}" cy="${p.c[1] + dy}" r="${p.c[2] + grow}" fill="${f}"/>`
      : `<rect${attr(p, dx, dy)} x="${p.r[0] - grow + dx}" y="${p.r[1] - grow + dy}" width="${p.r[2] + 2 * grow}" height="${p.r[3] + 2 * grow}" rx="${p.r[4] + grow}" fill="${f}"/>`;
    return (sh ? parts.map(p => shape(p, pad, C.ink, sh, sh)).join('') : '') + parts.map(p => shape(p, pad, line)).join('') + parts.map(p => shape(p, 0, fill)).join('');
  }
  function screen(x, y, w, h, kind, rx = 4) {
    const box = (f, extra = '') => `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${rx}" fill="${f}" stroke="${C.ink}" stroke-width="2" ${extra}/>`;
    const cx = x + w / 2, cy = y + h / 2;
    switch (kind) {
      case 'dark': return box(C.ink);
      case 'lit': return box(C.y);
      case 'dim': return box(C.yc);
      case 'grey': return box(C.p4, `stroke="${C.g}"`);
      case 'blink': return box(C.yc) + `<rect class="e-blink" x="${x}" y="${y}" width="${w}" height="${h}" rx="${rx}" fill="${C.y}" stroke="${C.ink}" stroke-width="2"/>`;
      case 'flick': return box(C.ink) + `<rect class="e-flick" x="${x}" y="${y}" width="${w}" height="${h}" rx="${rx}" fill="${C.y}" stroke="${C.ink}" stroke-width="2"/>`;
      case 'folder': return box(C.paper) + `<path d="M${cx - 11} ${cy - 7}h8l3 3h11v13h-22z" fill="none" stroke="${C.g}" stroke-width="2.5" stroke-dasharray="4 3" stroke-linejoin="round"/>`;
    }
  }
  function handset(x, y, w, h, scr, o = {}) {
    const body = o.body || C.w, line = o.line || C.ink;
    return `<rect x="${x + 4}" y="${y + 4}" width="${w}" height="${h}" rx="9" fill="${C.ink}"/>`
      + `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="9" fill="${body}" stroke="${line}" stroke-width="${SW}"/>`
      + screen(x + 5, y + 9, w - 10, h - 21, scr)
      + `<line x1="${x + w / 2 - 5}" y1="${y + h - 6}" x2="${x + w / 2 + 5}" y2="${y + h - 6}" stroke="${line}" stroke-width="2.5" stroke-linecap="round"/>`;
  }

  /* ---------- 6 · The Puff: your phone puffs up into a cloud ---------- */
  function puff(s) {
    const P = (cls = '', step = 0) => [pf(58, 118, 22, cls, 0), pf(76, 92, 26, cls, step), pf(102, 74, 30, cls, step * 2), pf(130, 90, 26, cls, step * 3), pf(148, 118, 20, cls, step * 4), rr(44, 110, 116, 30, 15, cls, step * 1.5)];
    const ph = (scr, o) => handset(76, 70, 48, 86, scr, o);
    const cloud = (cls, step, o = {}) => union(P(cls, step), o);
    switch (s) {
      case 'off': return ph('dark');
      case 'starting': return cloud('p-pop', 0.18) + ph('flick');
      case 'on': return cloud('p-bob', 0.5) + ph('lit');
      case 'busy': return cloud('p-bob fast', 0.25) + ph('lit') + flyers(94, 84, 0, -78);
      case 'waiting': return cloud('p-bob slow', 0.9, { fill: C.paper }) + ph('blink');
      case 'local': return `<g transform="translate(100 112) scale(.62) translate(-100 -112)">${cloud('', 0)}</g>` + ph('lit');
      case 'nofolder': return cloud('p-bob', 0.5) + ph('folder') + badge();
      case 'offline': return `<g transform="translate(0 10)">${cloud('', 0, { fill: C.p4, line: C.g, sh: 0 })}</g>` + ph('grey', { line: C.ink });
      case 'needs': return cloud('p-bob slow', 0.9) + ph('dim') + badge();
    }
  }

  /* ---------- 7 · The Balloon: your phone holds its cloud on a string (the string is your link) ---------- */
  function balloon(s) {
    const parts = [pf(72, 60, 16), pf(92, 44, 22), pf(116, 48, 19), pf(134, 62, 14), rr(58, 56, 86, 22, 11)];
    const ph = (scr, o) => handset(82, 118, 36, 58, scr, o);
    const str = (cls = '', extra = '') => `<path class="${cls}" d="M100 118 Q90 96 100 70" fill="none" stroke="${C.ink}" stroke-width="2.5" stroke-linecap="round" ${extra}/>`;
    const low = (inner) => `<g transform="translate(0 104)">${inner}</g>`;
    switch (s) {
      case 'off': return `<g transform="translate(100 114) scale(.42) translate(-100 -78)">${union(parts, { fill: C.p4, sh: 0 })}</g>` + ph('dark');
      case 'starting': return str('p-str') + `<g class="e-rise">${union(parts)}</g>` + ph('flick');
      case 'on': return str() + `<g class="e-bob">${union(parts)}</g>` + ph('lit');
      case 'busy': return str() + `<g class="e-bob fast">${union(parts)}</g>` + ph('lit') + flyers(94, 104, 0, -36) + `<rect class="e-fly" style="--dx:0px;--dy:34px;animation-delay:.9s;transform-origin:100px 85px" x="94" y="78" width="12" height="14" rx="2" ${st(C.y, 'stroke-width="2.5"')}/>`;
      case 'waiting': return str('e-dash', 'stroke-dasharray="6 6"') + `<g class="e-bob">${union(parts, { fill: C.paper })}</g>` + ph('blink');
      case 'local': return `<path d="M100 118 Q95 110 100 100" fill="none" stroke="${C.ink}" stroke-width="2.5" stroke-linecap="round"/><g transform="translate(0 32)"><g class="e-bob">${union(parts)}</g></g>` + ph('lit');
      case 'nofolder': return str() + `<g class="e-bob">${union(parts)}</g>` + ph('folder') + low(badge());
      case 'offline': return `<path d="M100 118 Q94 106 96 98" fill="none" stroke="${C.g}" stroke-width="2.5" stroke-linecap="round"/><path d="M108 86 Q112 80 110 74" fill="none" stroke="${C.g}" stroke-width="2.5" stroke-linecap="round" stroke-dasharray="4 5"/><g transform="translate(14 -10)">${union(parts, { fill: C.p4, line: C.g, sh: 0 })}</g>` + ph('grey');
      case 'needs': return str() + union(parts, { fill: C.yc }) + ph('dim') + low(badge());
    }
  }

  /* ---------- 8 · The Cloud Phone: one fused mark, a phone whose top is a cloud ---------- */
  function cloudphone(s) {
    const body = rr(64, 80, 72, 92, 16);
    const tops = (cls = '', step = 0) => [pf(77, 88, 21, cls, 0), pf(101, 66, 28, cls, step), pf(127, 86, 20, cls, step * 2)];
    const mark = (cls, step, o = {}) => union([body].concat(tops(cls, step)), o);
    const scr = (k) => screen(76, 96, 48, 60, k, 6) + `<line x1="95" y1="165" x2="105" y2="165" stroke="${C.ink}" stroke-width="2.5" stroke-linecap="round"/>`;
    switch (s) {
      case 'off': return union([body], { fill: C.p4 }) + scr('dark');
      case 'starting': return mark('p-pop', 0.22) + scr('flick');
      case 'on': return mark('p-bob', 0.6) + scr('lit');
      case 'busy': return mark('p-bob fast', 0.3) + scr('lit') + flyers(94, 112, 0, -96);
      case 'waiting': return mark('p-bob slow', 1, { fill: C.paper }) + scr('blink');
      case 'local': return union([body, pf(84, 84, 12), pf(100, 76, 16), pf(117, 84, 12)]) + scr('lit');
      case 'nofolder': return mark('p-bob', 0.6) + scr('folder') + badge();
      case 'offline': return union([body].concat(tops()), { fill: C.p4, line: C.g, sh: 0 }) + scr('grey');
      case 'needs': return mark('p-bob slow', 1) + scr('dim') + badge();
    }
  }

  /* ---------- 9 · The Fire, improved: today's Bauhaus bonfire, calmer, with all nine states ---------- */
  function fire(s) {
    const LOG_A = '#E9CDA4', LOG_B = '#D8B385';
    const log = (rot, fill, y, dashed) => `<g transform="rotate(${rot} 100 166)"><rect x="44" y="${y}" width="112" height="17" rx="8.5" fill="${dashed ? 'none' : fill}" stroke="${dashed ? C.g : C.ink}" stroke-width="${SW}" ${dashed ? 'stroke-dasharray="8 6"' : ''}/>${dashed ? '' : `<circle cx="${rot < 0 ? 52.5 : 147.5}" cy="${y + 8.5}" r="4.5" fill="none" stroke="${C.ink}" stroke-width="2"/>`}</g>`;
    const logs = (o = {}) => log(-13, o.grey ? C.p4 : LOG_B, 156, o.dashed) + log(13, o.grey ? C.dim : LOG_A, 156, o.dashed);
    const stones = (grey) => [[58, 176, 20], [90, 179, 22], [124, 176, 18]].map(([x, y, w]) => `<rect x="${x}" y="${y}" width="${w}" height="11" rx="5" fill="${grey ? C.g : C.ink}"/>`).join('');
    const outer = 'M100 36C114 60 138 80 136 114C134 142 118 154 100 154C82 154 64 142 64 114C64 96 74 86 80 70C86 82 90 90 94 92C94 72 92 54 100 36Z';
    const mid = 'M101 66C110 84 124 96 122 120C120 140 112 148 100 148C88 148 80 140 79 122C78 106 90 96 92 84C96 92 98 96 100 98C102 88 100 78 101 66Z';
    const inner = 'M100 102C106 112 112 119 111 131C110 141 106 145 100 145C94 145 90 141 89 131C88 121 96 112 100 102Z';
    const flame = (speed = '', paleOuter) => `<g class="f-sway ${speed}"><g class="f-lick ${speed}"><path d="${outer}" fill="${paleOuter || C.r}" stroke="${C.ink}" stroke-width="${SW}" stroke-linejoin="round"/></g>
      <g class="f-lick ${speed}" style="animation-delay:-.7s"><path d="${mid}" fill="${C.y}" stroke="${C.ink}" stroke-width="${SW}" stroke-linejoin="round"/></g>
      <g class="f-lick ${speed}" style="animation-delay:-1.3s"><path d="${inner}" fill="${C.w}" stroke="${C.ink}" stroke-width="2.5" stroke-linejoin="round"/></g></g>`;
    const sized = (k, inner_) => `<g transform="translate(100 156) scale(${k}) translate(-100 -156)">${inner_}</g>`;
    const glow = (r = 66) => `<circle class="e-glow" cx="100" cy="116" r="${r}" fill="${C.y}"/>`;
    const sparks = (rise = 70, n = 4) => [[84, 70, 0, C.y], [114, 62, 0.8, C.r], [96, 52, 1.6, C.y], [120, 78, 2.4, C.r]].slice(0, n).map(([x, y, d, f]) => `<rect class="f-spark" style="--rise:-${rise}px;animation-delay:${d}s;transform-origin:${x + 4}px ${y + 4}px" x="${x}" y="${y}" width="8" height="8" fill="${f}" stroke="${C.ink}" stroke-width="2"/>`).join('');
    const smoke = (grey) => [[94, 92, 9, 0], [104, 78, 7, 1.3]].map(([x, y, r, d]) => `<circle class="f-smoke" style="animation-delay:${d}s;transform-origin:${x}px ${y}px" cx="${x}" cy="${y}" r="${r}" fill="${C.paper}" stroke="${grey ? C.g : C.ink}" stroke-width="2.5" stroke-dasharray="5 4"/>`).join('');
    switch (s) {
      case 'off':
        return logs() + stones() + `<path d="M78 158 A22 12 0 0 1 122 158 Z" fill="${C.dim}" stroke="${C.ink}" stroke-width="2.5"/><circle class="e-blink" cx="100" cy="150" r="5" fill="${C.r}" stroke="${C.ink}" stroke-width="2"/>`;
      case 'starting':
        return logs() + stones() + `<g class="f-grow">${glow(54)}${flame()}</g>`;
      case 'on':
        return glow() + logs() + stones() + flame() + sparks();
      case 'busy':
        return glow(72) + logs() + stones() + sized(1.08, flame('fast')) + flyers(94, 40, 0, -60);
      case 'waiting':
        return logs() + stones() + smoke() + sized(0.6, flame('fast'));
      case 'local':
        return `<path d="M38 172 V104 A62 62 0 0 1 162 104 V172" fill="${C.bc}" stroke="${C.ink}" stroke-width="2.5" stroke-dasharray="6 6" opacity=".9"/>` + logs() + stones() + sized(0.86, flame()) + sparks(26, 2);
      case 'nofolder':
        return logs({ dashed: true }) + stones() + sized(0.7, `<g class="e-bob">${flame()}</g>`) + badge();
      case 'offline':
        return logs({ grey: true }) + stones(true) + smoke(true);
      case 'needs':
        return logs() + stones() + sized(0.5, flame()) + badge();
    }
  }

  /* ---------- 10 · The Weather: your cloud's weather is its status (from the animated weather icon set) ---------- */
  function weather(s) {
    // Shapes are the pasted 48 px icon paths scaled ×4 into the 200 box, then given brand fills and ink outlines.
    const CLOUD = 'M144 120H56a32 32 0 0 1-2-64A40 40 0 0 1 136 64a28 28 0 0 1 8 56z';
    const cloud = (o = {}) => `<g class="${o.cls || 'w-drift'}" transform="translate(${o.x || 0} ${o.y || 0})">${o.sh === 0 ? '' : `<path d="${CLOUD}" fill="${C.ink}" transform="translate(5 5)"/>`}<path d="${CLOUD}" fill="${o.fill || C.w}" stroke="${o.line || C.ink}" stroke-width="${SW}" stroke-linejoin="round"/></g>`;
    const rays = (cx, cy, r1, r2, n, cls) => `<g class="${cls}" style="transform-origin:${cx}px ${cy}px">${Array.from({ length: n }, (_, i) => `<line x1="${cx}" y1="${cy - r1}" x2="${cx}" y2="${cy - r2}" stroke="${C.ink}" stroke-width="5" stroke-linecap="round" transform="rotate(${i * 360 / n} ${cx} ${cy})"/>`).join('')}</g>`;
    const sunAt = (cx, cy, r, cls = 'w-turn') => rays(cx, cy, r + 9, r + 19, 8, cls) + `<circle class="w-pulse" style="transform-origin:${cx}px ${cy}px" cx="${cx}" cy="${cy}" r="${r + 6}" fill="${C.y}" opacity=".35"/><circle cx="${cx}" cy="${cy}" r="${r}" fill="${C.y}" stroke="${C.ink}" stroke-width="${SW}"/>`;
    const drops = (xs, cls, colour = C.b, slant = 0) => xs.map(([x, d]) => `<line class="${cls}" style="animation-delay:${d}s" x1="${x}" y1="${136}" x2="${x - slant}" y2="${152}" stroke="${colour}" stroke-width="6" stroke-linecap="round"/>`).join('');
    const flakes = [[64, 0], [88, 0.5], [112, 0.2], [136, 0.7], [76, 1.0], [124, 0.4]].map(([x, d], i) => `<circle class="w-snow ${i % 2 ? 'r' : 'l'}" style="animation-delay:${d}s" cx="${x}" cy="140" r="5.5" fill="${C.w}" stroke="${C.ink}" stroke-width="2.5"/>`).join('');
    const BOLT = 'M108 108l-18 38h28l-16 44';
    switch (s) {
      case 'off': {
        const stars = [[150, 46, 0], [166, 74, 0.5], [134, 26, 1], [174, 50, 1.5]].map(([x, y, d]) => `<path class="w-twinkle" style="animation-delay:${d}s;transform-origin:${x}px ${y}px" d="M${x} ${y - 7}L${x + 3} ${y}L${x} ${y + 7}L${x - 3} ${y}Z" fill="${C.y}" stroke="${C.ink}" stroke-width="2"/>`).join('');
        return `<path d="M112 36a56 56 0 1 0 0 112a70 70 0 0 1 0-112z" fill="${C.ink}" transform="translate(-24 14) translate(5 5)"/><path d="M112 36a56 56 0 1 0 0 112a70 70 0 0 1 0-112z" fill="${C.y}" stroke="${C.ink}" stroke-width="${SW}" stroke-linejoin="round" transform="translate(-24 14)"/>` + stars;
      }
      case 'starting':
        return `<line x1="24" y1="136" x2="176" y2="136" stroke="${C.ink}" stroke-width="${SW}" stroke-linecap="round"/><defs><clipPath id="w-hz"><rect x="0" y="0" width="200" height="134"/></clipPath></defs>
          <g clip-path="url(#w-hz)"><g class="w-rise">${rays(100, 136, 58, 70, 7, '')}<path d="M52 136a48 48 0 0 1 96 0z" fill="${C.y}" stroke="${C.ink}" stroke-width="${SW}"/></g></g>
          <g class="w-arrow"><path d="M100 184V150M84 164l16-16 16 16" fill="none" stroke="${C.ink}" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"/></g>`;
      case 'on':
        return sunAt(66, 62, 24) + cloud({ x: 14, y: 40 });
      case 'busy':
        return cloud({ y: -10 }) + drops([[64, 0], [88, 0.3], [112, 0.6], [136, 0.15]], 'w-rain', C.b, 0);
      case 'waiting': {
        const wind = ['M24 138h104a16 16 0 0 0 0-32', 'M24 162h128a12 12 0 0 1 0 24', 'M40 186h72'].map((d, i) => `<path class="w-wind" style="animation-delay:${i * 0.3}s" d="${d}" pathLength="1" fill="none" stroke="${C.ink}" stroke-width="5" stroke-linecap="round" stroke-dasharray="1 1"/>`).join('');
        return cloud({ y: -26, fill: C.paper }) + wind;
      }
      case 'local':
        return sunAt(116, 44, 18, 'w-turn') + cloud({ y: 40 });
      case 'nofolder':
        return cloud({ y: -16 }) + `<path class="w-flash" d="${BOLT}" fill="${C.y}" stroke="${C.ink}" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"/>` + badge();
      case 'offline': {
        const fog = [[52, 28, 0], [76, 32, 0.5], [100, 24, 1], [124, 30, 1.5], [148, 20, 0.8]].map(([y, w, d]) => `<line class="w-fog" style="animation-delay:${d}s" x1="${100 - w * 2}" y1="${y}" x2="${100 + w * 2}" y2="${y}" stroke="${C.g}" stroke-width="9" stroke-linecap="round"/>`).join('');
        return fog;
      }
      case 'needs':
        return cloud({ y: -18, fill: C.bc }) + flakes + badge();
    }
  }

  const DRAW = { trio, house, sun, orbit, clay, puff, balloon, cloudphone, fire, weather };
  const stateName = (id) => (STATES.find(x => x.id === id) || {}).name || id;

  function svg(kind, state) {
    return `<svg viewBox="0 0 200 200" role="img" aria-label="${KINDS[kind].name}: ${stateName(state)}">${DRAW[kind](state)}</svg>`;
  }

  function current() {
    try { return localStorage.getItem('enablit-el') || 'puff'; } catch (e) { return 'puff'; }
  }

  function renderAll(root = document) {
    const kind = current();
    root.querySelectorAll('.el').forEach(n => {
      const k = n.dataset.kind || kind;
      const s = n.dataset.state || 'on';
      n.innerHTML = svg(k, s);
    });
    document.querySelectorAll('[data-el-name]').forEach(n => { n.textContent = KINDS[kind].name; });
    document.querySelectorAll('.picker [data-pick]').forEach(b => b.classList.toggle('on', b.dataset.pick === kind));
    syncMotion();
  }

  function syncMotion(root = document) {
    const reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    const stillPage = document.body && document.body.classList.contains('still');
    root.querySelectorAll('.el svg').forEach(sv => {
      if (!sv.pauseAnimations) return;
      if (reduce || stillPage || sv.closest('.noanim')) { sv.pauseAnimations(); sv.setCurrentTime(0); } else sv.unpauseAnimations();
    });
  }

  function setKind(k) {
    try { localStorage.setItem('enablit-el', k); } catch (e) { /* file:// or private mode */ }
    renderAll();
  }

  function mountPicker() {
    const host = document.querySelector('.picker');
    if (!host) return;
    host.innerHTML = `<span>Core element</span><div class="seg" role="group" aria-label="Core element">${Object.entries(KINDS).map(([k, v]) => `<button type="button" data-pick="${k}">${v.short}</button>`).join('')}</div>
      <div class="seg" role="group" aria-label="Motion"><button type="button" data-motion="on" class="on">Motion</button><button type="button" data-motion="off">Still</button></div>`;
    host.addEventListener('click', e => {
      const b = e.target.closest('button'); if (!b) return;
      if (b.dataset.pick) setKind(b.dataset.pick);
      if (b.dataset.motion) {
        document.body.classList.toggle('still', b.dataset.motion === 'off');
        host.querySelectorAll('[data-motion]').forEach(x => x.classList.toggle('on', x === b));
        syncMotion();
      }
    });
  }

  const style = document.createElement('style');
  style.textContent = css;
  document.head.appendChild(style);
  window.EnablitElement = { STATES, KINDS, svg, renderAll, setKind, current, syncMotion };
  document.addEventListener('DOMContentLoaded', () => { mountPicker(); renderAll(); });
})();
