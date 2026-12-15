/* Colour kits for the v2 mockups. Same strategy everywhere: warm paper, one ink for text,
   2px outlines and hard shadows; three primaries in fixed roles (highlight / alert / action)
   plus success and warning. A kit only swaps the values behind the existing CSS variables,
   so every page can be previewed in any kit. The choice is kept in localStorage. */
(function () {
  const KITS = {
    original: { name: 'Bauhaus (today)', note: 'The current kit: primary yellow, red and blue on warm paper.',
      paper: '#F5F0E8', ink: '#1A1A1A', yellow: '#FFCC00', red: '#E63B2E', blue: '#0055FF', mint: '#10B981', amber: '#F2A541' },
    riso: { name: 'Riso print', note: 'Like risograph print inks: fluoro pink highlight, orange alert, a deep navy ink. Loud and friendly.',
      paper: '#F7F1E3', ink: '#1B1F3B', yellow: '#FF6FB5', red: '#FF6430', blue: '#0078BF', mint: '#00A95C', amber: '#FFB511' },
    earth: { name: 'Terracotta', note: 'Ochre, terracotta and deep teal on sand, with brown ink. Calm and warm, and it suits "my phone, my files".',
      paper: '#F1E9DA', ink: '#2B2118', yellow: '#F2B134', red: '#C8553D', blue: '#24706B', mint: '#5E8C3A', amber: '#E08A2E' },
    signal: { name: 'Signal', note: 'A lime highlight, cobalt actions and a cool grey-green paper. The most "tech" of the set.',
      paper: '#EEF2EC', ink: '#0F1A14', yellow: '#C6F432', red: '#FF4F2E', blue: '#3355FF', mint: '#13A865', amber: '#FFA62B' },
    sorbet: { name: 'Sorbet', note: 'Peach, coral and violet with a plum ink. Softer and more playful, and still strong outlines.',
      paper: '#FFF3EA', ink: '#2A1A3D', yellow: '#FFB38A', red: '#F0476A', blue: '#6C4DFF', mint: '#2BB673', amber: '#F7A440' },
    harbor: { name: 'Harbor', note: 'Sunflower, tomato and a navy-blue world. The closest to the original, but cooler and calmer.',
      paper: '#ECF1F6', ink: '#0B1B3A', yellow: '#FFD23F', red: '#EE5A47', blue: '#1F5BD8', mint: '#1A9E74', amber: '#F59E2B' },
  };
  const ORDER = Object.keys(KITS);
  const KEY = 'enablit-kit';

  const hex = (h) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16));
  const toHex = (a) => '#' + a.map((v) => Math.round(v).toString(16).padStart(2, '0')).join('').toUpperCase();
  const mix = (a, b, t) => { const x = hex(a), y = hex(b); return toHex(x.map((v, i) => v + (y[i] - v) * t)); };

  /* Every variable shared.css defines, derived from the seven seed colours. */
  function vars(k) {
    const W = '#FFFFFF', P = k.paper, I = k.ink;
    return {
      '--paper': P, '--paper-low': mix(P, I, 0.012), '--paper-2': mix(P, I, 0.03), '--paper-3': mix(P, I, 0.055),
      '--paper-4': mix(P, I, 0.08), '--dim': mix(P, I, 0.13), '--bright': mix(P, W, 0.45), '--white': W,
      '--ink': I, '--ink-2': mix(I, P, 0.28), '--ink-3': mix(I, P, 0.42), '--line': mix(I, P, 0.78),
      '--yellow': k.yellow, '--yellow-d': mix(k.yellow, I, 0.12), '--yellow-c': mix(k.yellow, W, 0.72),
      '--red': k.red, '--red-c': mix(k.red, W, 0.8), '--red-ink': mix(k.red, I, 0.45),
      '--blue': k.blue, '--blue-c': mix(k.blue, W, 0.83), '--blue-ink': mix(k.blue, I, 0.3),
      '--mint': k.mint, '--mint-c': mix(k.mint, W, 0.82), '--mint-ink': mix(k.mint, I, 0.45),
      '--amber': k.amber, '--amber-c': mix(k.amber, W, 0.75),
    };
  }
  function applyTo(el, id) {
    const v = vars(KITS[id] || KITS.original);
    for (const n in v) el.style.setProperty(n, v[n]);
  }
  function current() {
    const q = new URLSearchParams(location.search).get('kit');
    if (q && KITS[q]) { try { localStorage.setItem(KEY, q); } catch (e) {} return q; }
    try { return KITS[localStorage.getItem(KEY)] ? localStorage.getItem(KEY) : 'original'; } catch (e) { return 'original'; }
  }
  function set(id) {
    try { localStorage.setItem(KEY, id); } catch (e) {}
    applyTo(document.documentElement, id);
    document.querySelectorAll('[data-kit-pick]').forEach((s) => { s.value = id; });
    document.dispatchEvent(new CustomEvent('kitchange', { detail: id }));
  }

  applyTo(document.documentElement, current());

  /* A small switcher pinned to the corner of every page. */
  document.addEventListener('DOMContentLoaded', () => {
    const box = document.createElement('label');
    box.className = 'kitpick';
    box.innerHTML = '<span>Colour kit</span><select data-kit-pick>' +
      ORDER.map((id) => `<option value="${id}">${KITS[id].name}</option>`).join('') + '</select>' +
      '<a href="colors.html">Compare</a>';
    const css = document.createElement('style');
    css.textContent = '.kitpick{position:fixed;right:16px;bottom:16px;z-index:90;display:flex;align-items:center;gap:8px;' +
      'background:var(--white);border:2px solid var(--ink);border-radius:999px;box-shadow:3px 3px 0 var(--ink);' +
      'padding:6px 8px 6px 14px;font:600 13px var(--body);color:var(--ink)}' +
      '.kitpick select{font:600 13px var(--body);border:2px solid var(--ink);border-radius:999px;padding:4px 8px;background:var(--yellow-c);color:var(--ink)}' +
      '.kitpick a{font-size:12.5px;padding:0 6px}';
    document.head.appendChild(css);
    document.body.appendChild(box);
    const sel = box.querySelector('select');
    sel.value = current();
    sel.addEventListener('change', () => set(sel.value));
  });

  window.EnablitKits = { KITS, ORDER, vars, applyTo, current, set };
})();
