/*
 * Splash Stencil Hero, integrated from the owner's reference component. Changes from the original, and only these:
 * - No Google Fonts request: Anton is self-hosted (@fontsource/anton), so the site still loads nothing from other hosts.
 * - Paper, ink and muted colours are props (the brand tokens fill them, light and dark), not constants.
 * - `topInset` keeps the wordmark clear of the site's own floating navigation bar.
 * - The Next.js "use client" directive is dropped (this is a Vite build; it is a client component anyway).
 * - Its <style> is injected raw, so the prerendered page keeps the CSS intact and hydrates cleanly.
 * Everything else (the paint, the count, the stencil, the drips, click-to-throw) is as written.
 */
import * as React from "react"
import "@fontsource/anton/latin-400.css"

/**
 * Splash Stencil Hero
 *
 * A preloader that hands off into a full-screen wordmark hero. Paint is thrown
 * at the paper while the page loads (coverage = progress), the count is a
 * paper knockout that the last throws paint out, then paper is splashed back
 * on everywhere except inside the letters of the wordmark: the paint that
 * loaded the page becomes the stencil. Wet drips run off the letters, and the
 * hero keeps playing: click to throw paint, flick to streak it.
 *
 * Canvas 2D only, no dependencies, no image assets.
 */

export type SplashLink = { label: string; href: string }

export type SplashStencilHeroProps = {
  /** Height of the hero. Give it a definite length; the default fills the viewport. */
  height?: number | string
  /** The wordmark. Short and uppercase reads best. */
  word?: string
  /** The one supporting line. */
  line?: string
  /** The one filled call to action. */
  cta?: SplashLink
  /** Thin nav, top right. */
  links?: SplashLink[]
  /** Seed for a repeatable throw. */
  seed?: number
  /** Seconds the load takes (the paint-coverage beat). */
  duration?: number
  /** Paint colours: three hues and an ink (hex, #rrggbb). */
  palette?: string[]
  /** The paper the paint lands on (hex). */
  paper?: string
  /** Text and button colour (hex). */
  ink?: string
  /** The supporting line's colour (hex). */
  muted?: string
  /** Px kept clear at the top for a navigation bar laid over the hero. */
  topInset?: number
  /** Called once the hero has built in. */
  onLoaded?: () => void
  className?: string
}

const PAPER = "#f2ece0"
const INK = "#17130e"
const MUTED = "#5b5348"
const PAINT = ["#e8432a", "#2447d8", "#ffc21a", "#17130e"]
const WEIGHTS = [0.3, 0.3, 0.27, 0.13]

const WORD_FONT = 'Anton, Impact, Haettenschweiler, "Arial Narrow Bold", sans-serif'

const DEFAULT_LINKS = [
  { label: "Work", href: "#work" },
  { label: "About", href: "#about" },
  { label: "Contact", href: "#contact" },
]

// #region helpers
/** Small seeded PRNG, so a seed always throws the same paint. */
export function sshRng(seed: number) {
  let a = seed | 0
  return () => {
    a = (a + 0x6d2b79f5) | 0
    let t = Math.imul(a ^ (a >>> 15), 1 | a)
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}

export const sshClamp = (v: number, a = 0, b = 1) => Math.min(b, Math.max(a, v))
export const sshEaseOut = (t: number) => 1 - Math.pow(1 - sshClamp(t), 3)
export const sshEaseInOut = (t: number) => {
  const x = sshClamp(t)
  return x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2
}

/** Simulated load: 0 at t=0, exactly 1 at t=1, never falls back. */
export function sshProgress(t: number) {
  const x = sshClamp(t)
  return sshClamp(x * 0.55 + sshEaseInOut(x) * 0.45)
}

/** The inner radius of a blob is at least this fraction of its size. */
export const SSH_BLOB_MIN = 0.6 * Math.cos(Math.PI / 28)

/**
 * One splat's geometry, relative to its centre: an irregular 28-point blob,
 * tapered streaks (some ending in a drop) and loose satellite drops.
 * `dir` aims the streaks and drops along a flick; `streak` scales their reach.
 */
export function sshShape(s: number, rand: () => number, opts: { streak?: number; dir?: number; spread?: number } = {}) {
  const streak = opts.streak ?? 1
  const aim = opts.dir
  const spread = opts.spread ?? 0.5
  const angle = () => (aim === undefined ? rand() * Math.PI * 2 : aim + (rand() - 0.5) * 2 * spread)
  const blob = []
  for (let k = 0; k < 28; k++) {
    const a = (k / 28) * Math.PI * 2
    const r = s * (0.6 + rand() * 0.45)
    blob.push([Math.cos(a) * r, Math.sin(a) * r])
  }
  const streaks = []
  const sc = 4 + Math.floor(rand() * 8)
  for (let k = 0; k < sc; k++) {
    const a = angle()
    const len = s * (1.2 + rand() * 1.8) * streak * (aim === undefined ? 1 : 1.5)
    const w = s * (0.08 + rand() * 0.15)
    streaks.push({ nx: -Math.sin(a) * w, ny: Math.cos(a) * w, ex: Math.cos(a) * len, ey: Math.sin(a) * len, drop: rand() < 0.6 ? w * (0.6 + rand()) : 0 })
  }
  const drops = []
  const dc = 6 + Math.floor(rand() * 14)
  for (let k = 0; k < dc; k++) {
    const a = angle()
    const d = s * (1.1 + rand() * 2.2) * Math.max(0.55, streak)
    drops.push([Math.cos(a) * d, Math.sin(a) * d, s * (0.03 + rand() * 0.12)])
  }
  return { blob, streaks, drops }
}

/**
 * When each thrown splat lands, as a fraction of the load: big throws first,
 * then mid splats, then specks (the reference's three size layers as beats).
 */
export function sshSchedule(rand: () => number, counts = { big: 14, mid: 70, speck: 320 }) {
  const out = [] as { p: number; layer: "big" | "mid" | "speck"; x: number; y: number; sz: number; seed: number; c: number }[]
  const band = (n: number, layer: "big" | "mid" | "speck", p0: number, p1: number, min: number, max: number) => {
    for (let i = 0; i < n; i++) {
      const p = p0 + ((i + rand() * 0.8) / n) * (p1 - p0)
      out.push({ p, layer, x: rand(), y: rand(), sz: min + rand() * (max - min), seed: Math.floor(rand() * 1e9), c: rand() })
    }
  }
  band(counts.big, "big", 0.12, 0.42, 0.09, 0.2)
  band(counts.mid, "mid", 0.42, 0.75, 0.02, 0.06)
  band(counts.speck, "speck", 0.75, 0.97, 0.002, 0.01)
  return out.sort((a, b) => a.p - b.p)
}

/**
 * Splats whose blobs alone are guaranteed to cover a rectangle: centres on a
 * jittered row, sized so every point of the box sits inside some blob's
 * inner radius. Used for the first throws (the letter band) and the seal
 * over the count.
 */
export function sshCoverRow(x0: number, x1: number, y0: number, y1: number, rand: () => number) {
  const h = Math.max(1, y1 - y0)
  const r = h * 0.78
  const step = 2 * Math.sqrt(r * r - (h / 2) * (h / 2)) * 0.92
  const n = Math.max(1, Math.ceil((x1 - x0) / step))
  const s = r / SSH_BLOB_MIN
  const cy = (y0 + y1) / 2
  const out = []
  for (let i = 0; i < n; i++) {
    const cx = x0 + ((i + 0.5) / n) * (x1 - x0) + (rand() - 0.5) * step * 0.04
    out.push({ x: cx, y: cy + (rand() - 0.5) * h * 0.04, s })
  }
  return out
}

/** Paper splats on a jittered grid; together their blobs cover the whole stage. */
export function sshCoverGrid(w: number, h: number, rand: () => number) {
  const c = Math.max(w, h) / 7
  const s = (c * (0.7072 + 0.1414)) / SSH_BLOB_MIN * 1.04
  const out = []
  for (let gx = 0; gx * c < w + c * 0.5; gx++) {
    for (let gy = 0; gy * c < h + c * 0.5; gy++) {
      out.push({ x: (gx + 0.5) * c + (rand() - 0.5) * c * 0.2, y: (gy + 0.5) * c + (rand() - 0.5) * c * 0.2, s, cell: c })
    }
  }
  return out
}

/** Weighted colour pick from a 0..1 roll. */
export function sshPick(roll: number, palette: string[]) {
  let acc = 0
  for (let i = 0; i < palette.length; i++) {
    acc += WEIGHTS[i] ?? 1 / palette.length
    if (roll < acc) return palette[i]
  }
  return palette[palette.length - 1]
}
// #endregion

type Shape = ReturnType<typeof sshShape>

/** Snap a sampled pixel to the nearest paint, so an anti-aliased edge never drips a third colour. */
function nearest(px: ArrayLike<number>, cols: string[]) {
  let best = cols[0], bd = Infinity
  for (const c of cols) {
    const n = parseInt(c.slice(1), 16)
    const d = (px[0] - (n >> 16)) ** 2 + (px[1] - ((n >> 8) & 255)) ** 2 + (px[2] - (n & 255)) ** 2
    if (d < bd) { bd = d; best = c }
  }
  return best
}

/** Draws a splat at impact progress k (0 = just hit, 1 = landed). */
function drawSplat(g: CanvasRenderingContext2D, x: number, y: number, sh: Shape, color: string, k: number, dropsOnly = false) {
  if (k < 0) return
  g.fillStyle = color
  const kb = k >= 1 ? 1 : 0.32 + 0.68 * sshEaseOut(k / 0.55)
  const ks = k >= 1 ? 1 : sshEaseOut((k - 0.06) / 0.62)
  const kd = k >= 1 ? 1 : sshEaseOut((k - 0.1) / 0.75)
  if (!dropsOnly) {
    g.beginPath()
    sh.blob.forEach(([px, py], i) => (i ? g.lineTo(x + px * kb, y + py * kb) : g.moveTo(x + px * kb, y + py * kb)))
    g.closePath()
    g.fill()
    if (ks > 0) {
      for (const s of sh.streaks) {
        g.beginPath()
        g.moveTo(x + s.nx, y + s.ny)
        g.lineTo(x + s.ex * ks, y + s.ey * ks)
        g.lineTo(x - s.nx, y - s.ny)
        g.fill()
        if (s.drop && ks > 0.85) {
          g.beginPath()
          g.arc(x + s.ex * ks, y + s.ey * ks, s.drop * sshClamp((ks - 0.85) / 0.15), 0, Math.PI * 2)
          g.fill()
        }
      }
    }
  }
  if (kd > 0) {
    for (const [dx, dy, r] of sh.drops) {
      g.beginPath()
      g.arc(x + dx * kd, y + dy * kd, r * Math.min(1, 0.4 + kd), 0, Math.PI * 2)
      g.fill()
    }
  }
}

type Rec = { kind: "paint"; x: number; y: number; sz: number; seed: number; color: string; dir?: number; specks?: boolean } | { kind: "count" }
type Wet = { x: number; y: number; sh: Shape; color: string; t0: number; dur: number; layer: "paint" | "paper"; rec?: Rec; specks?: boolean }
type Row = { text: string; x0: number; x1: number; top: number; base: number }
type Drip = { x: number; y: number; len: number; w: number; color: string; t0: number }

const SS_CSS = `
.ssh-root { position: relative; width: 100%; overflow: hidden; isolation: isolate; container-type: inline-size; font-family: ui-sans-serif, system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; -webkit-font-smoothing: antialiased; }
.ssh-canvas { position: absolute; inset: 0; width: 100%; height: 100%; max-width: none; display: block; cursor: crosshair; touch-action: pan-y; }
.ssh-word { position: absolute; margin: 0; font-size: 1px; line-height: 1; color: transparent; pointer-events: none; user-select: none; white-space: nowrap; overflow: visible; }
.ssh-sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
.ssh-nav { position: absolute; top: var(--ssh-g); right: var(--ssh-g); display: flex; gap: clamp(18px, 2.4cqw, 34px); align-items: center; }
.ssh-nav a { color: inherit; text-decoration: none; font-size: 14px; line-height: 20px; font-weight: 500; letter-spacing: 0.005em; padding: 6px 0; background: linear-gradient(currentColor, currentColor) 0 100% / 0 1.5px no-repeat; transition: background-size 0.45s cubic-bezier(0.2, 0.7, 0.2, 1); }
.ssh-nav a:hover, .ssh-nav a:focus-visible { background-size: 100% 1.5px; outline: none; }
.ssh-copy { position: absolute; left: var(--ssh-g); bottom: var(--ssh-g); display: flex; flex-wrap: wrap; align-items: center; gap: 16px 28px; max-width: min(760px, calc(100% - var(--ssh-g) * 2)); }
.ssh-line { margin: 0; max-width: 40ch; text-wrap: pretty; font-size: clamp(14px, 0.5cqw + 11px, 17px); line-height: 1.45; }
.ssh-cta { display: inline-flex; align-items: center; gap: 10px; height: 48px; padding: 0 22px 0 24px; border-radius: 999px; text-decoration: none; font-size: 15px; font-weight: 600; white-space: nowrap; transition: background-color 0.35s ease, transform 0.35s cubic-bezier(0.2, 0.7, 0.2, 1); }
.ssh-cta svg { transition: transform 0.35s cubic-bezier(0.2, 0.7, 0.2, 1); }
.ssh-cta:hover svg, .ssh-cta:focus-visible svg { transform: translateX(3px); }
.ssh-cta:focus-visible { outline: 2px solid currentColor; outline-offset: 3px; }
.ssh-in { opacity: 0; translate: 0 14px; transition: opacity 0.7s cubic-bezier(0.2, 0.7, 0.2, 1) var(--ssh-d, 0s), translate 0.9s cubic-bezier(0.2, 0.7, 0.2, 1) var(--ssh-d, 0s); }
.ssh-root[data-stage="hero"] .ssh-in { opacity: 1; translate: 0 0; }
@media (max-width: 520px) { .ssh-nav { gap: 18px; } .ssh-cta { height: 46px; } }
@media (prefers-reduced-motion: reduce) { .ssh-in { transition: none; } .ssh-cta, .ssh-cta svg, .ssh-nav a { transition: none; } }
`

export default function SplashStencilHero({
  height = "100svh",
  word = "KEDHAR",
  line = "Independent designer and engineer. I build interfaces with a little mess left in, for Client 1, Client 2 and Client 3.",
  cta = { label: "Start a project", href: "#contact" },
  links = DEFAULT_LINKS,
  seed = 7,
  duration = 3.8,
  palette = PAINT,
  paper = PAPER,
  ink = INK,
  muted = MUTED,
  topInset = 0,
  onLoaded,
  className,
}: SplashStencilHeroProps) {
  const rootRef = React.useRef(null as HTMLDivElement | null)
  const canvasRef = React.useRef(null as HTMLCanvasElement | null)
  const wordRef = React.useRef(null as HTMLHeadingElement | null)
  const barRef = React.useRef(null as HTMLDivElement | null)
  const navRef = React.useRef(null as HTMLElement | null)
  const copyRef = React.useRef(null as HTMLDivElement | null)
  const onLoadedRef = React.useRef(onLoaded)
  onLoadedRef.current = onLoaded
  const [stage, setStage] = React.useState("load")
  const palKey = palette.join(",")

  React.useEffect(() => {
    const root = rootRef.current, cv = canvasRef.current, h1 = wordRef.current
    const bar = barRef.current, nav = navRef.current, copy = copyRef.current
    if (!root || !cv || !h1 || !bar || !nav || !copy) return
    const g = cv.getContext("2d")
    if (!g) return
    const PAPER = paper
    const still = window.matchMedia("(prefers-reduced-motion: reduce)").matches
    const mk = () => document.createElement("canvas")
    const paint = mk(), cover = mk(), mask = mk(), specks = mk(), tmp = mk()
    const pg = paint.getContext("2d"), cg = cover.getContext("2d"), mg = mask.getContext("2d", { willReadFrequently: true })
    const sg = specks.getContext("2d"), tg = tmp.getContext("2d")
    if (!pg || !cg || !mg || !sg || !tg) return
    const pal = palKey.split(",").filter(Boolean)
    const cols = pal.length >= 4 ? pal : PAINT
    // inert by hand until the hero is in (React 18 and 19 disagree on the prop)
    nav.setAttribute("inert", "")
    copy.setAttribute("inert", "")

    let W = 0, H = 0, dpr = 1, ref = 1, gutter = 24
    let rows = [] as Row[]
    let fs = 100, copyTop = 0
    let countFs = 100
    let phase = "wait" as "wait" | "load" | "seal" | "cover" | "hero"
    let tStart = 0, tSeal = 0, tCover = 0, tHero = 0
    const recs = [] as Rec[]
    let wet = [] as Wet[]
    let drips = [] as Drip[]
    let coverPlan = [] as { x: number; y: number; s: number; at: number; seed: number }[]
    let coverNext = 0
    const sched = sshSchedule(sshRng(seed))
    let schedNext = 0
    let baseNext = 0
    let dirty = true
    let raf = 0
    let alive = true
    let lastP = -1
    // the stencil must be cut from the real face before the paper closes in
    let fontDone = false, cutWithFont = false

    const setCtx = (c: CanvasRenderingContext2D) => c.setTransform(dpr, 0, 0, dpr, 0, 0)

    // Measure the wordmark at 100px and fit it between the nav and the copy.
    const layout = () => {
      cutWithFont = fontDone
      W = root.clientWidth
      H = root.clientHeight
      dpr = Math.min(2, window.devicePixelRatio || 1)
      ref = Math.sqrt(W * H)
      gutter = Math.round(sshClamp(W * 0.025, 16, 40))
      root.style.setProperty("--ssh-g", gutter + "px")
      for (const c of [cv, paint, cover, mask, specks, tmp]) {
        c.width = Math.max(1, Math.round(W * dpr))
        c.height = Math.max(1, Math.round(H * dpr))
      }
      // layout boxes, not painted ones: the build-in translate must not move the word
      const navB = Math.max(nav.offsetTop + nav.offsetHeight, topInset)
      copyTop = copy.offsetTop
      const split = W / H < 0.8 && word.length > 3
      const texts = split ? [word.slice(0, Math.ceil(word.length / 2)), word.slice(Math.ceil(word.length / 2))] : [word]
      mg.font = "400 100px " + WORD_FONT
      const track = 1.5
      const metrics = texts.map((t) => {
        const ch = [...t]
        const adv = ch.map((c) => mg.measureText(c).width)
        const first = mg.measureText(ch[0]), last = mg.measureText(ch[ch.length - 1])
        const xs = [] as number[]
        let x = 0
        ch.forEach((_, i) => { xs.push(x); x += adv[i] + track })
        const inkL = -first.actualBoundingBoxLeft
        const inkR = xs[xs.length - 1] + last.actualBoundingBoxRight
        const m = mg.measureText(t)
        return { ch, xs, inkL, inkW: inkR - inkL, asc: m.actualBoundingBoxAscent, desc: Math.max(0, m.actualBoundingBoxDescent) }
      })
      const widest = Math.max(...metrics.map((m) => m.inkW))
      const fsW = ((W - gutter * 2) / widest) * 100
      const gapIn = Math.max(14, H * 0.03)
      const top = navB + gapIn, bottom = copyTop - gapIn * 1.4
      const lineGap = 0.1
      const unitH = metrics.reduce((a, m) => a + m.asc / 100, 0) + (metrics.length - 1) * lineGap * (metrics[0].asc / 100)
      const fsH = (bottom - top) / (unitH * 1.04)
      fs = Math.max(24, Math.min(fsW, fsH))
      const blockH = unitH * fs
      let y = top + Math.max(0, (bottom - top - blockH) / 2)
      const rand = sshRng(seed + 11)
      rows = []
      setCtx(mg)
      mg.clearRect(0, 0, W, H)
      mg.fillStyle = "#000"
      mg.font = "400 " + fs + "px " + WORD_FONT
      mg.textBaseline = "alphabetic"
      for (const m of metrics) {
        const k = fs / 100
        const inkW = m.inkW * k
        const x0 = (W - inkW) / 2
        const base = y + m.asc * k
        m.ch.forEach((c, i) => {
          const cw = mg.measureText(c).width
          const gx = x0 - m.inkL * k + m.xs[i] * k
          mg.save()
          mg.translate(gx + cw / 2, base - m.asc * k * 0.5 + (rand() - 0.5) * fs * 0.018)
          mg.rotate(((rand() - 0.5) * 3.2 * Math.PI) / 180)
          mg.fillText(c, -cw / 2, m.asc * k * 0.5)
          mg.restore()
        })
        rows.push({ text: m.ch.join(""), x0, x1: x0 + inkW, top: y, base })
        y += m.asc * k * (1 + lineGap)
      }
      const t0 = rows[0].top, b1 = rows[rows.length - 1].base
      Object.assign(h1.style, { left: rows[0].x0 + "px", top: t0 + "px", width: Math.max(...rows.map((r) => r.x1 - r.x0)) + "px", height: b1 - t0 + "px" })
      countFs = Math.min(H * 0.26, W * 0.24)
    }

    const splatAt = (r: Extract<Rec, { kind: "paint" }>) => {
      const rand = sshRng(r.seed)
      const s = r.sz * ref
      return { x: r.x * W, y: r.y * H, sh: sshShape(s, rand, r.dir === undefined ? {} : { dir: r.dir, spread: 0.35 }) }
    }

    // First throws: big splats along each letter row, guaranteed to fill the letters.
    const baseCoat = () => {
      const rand = sshRng(seed + 23)
      const out = [] as { x: number; y: number; sh: Shape; color: string }[]
      let i = 0
      for (const r of rows) {
        const pad = fs * 0.06
        for (const p of sshCoverRow(r.x0 - pad, r.x1 + pad, r.top - pad, r.base + pad, rand)) {
          out.push({ x: p.x, y: p.y, sh: sshShape(p.s, rand, { streak: 0.55 }), color: cols[i++ % 3] })
        }
      }
      return out
    }
    let base = [] as ReturnType<typeof baseCoat>

    const countBox = () => {
      g.font = "400 " + countFs + "px " + WORD_FONT
      const m = g.measureText("100")
      return { w: m.width, asc: m.actualBoundingBoxAscent }
    }
    const drawCount = (c: CanvasRenderingContext2D, n: number) => {
      c.save()
      c.fillStyle = PAPER
      c.font = "400 " + countFs + "px " + WORD_FONT
      c.textAlign = "center"
      c.textBaseline = "alphabetic"
      const { asc } = countBox()
      c.fillText(String(n).padStart(3, "0"), W / 2, H / 2 + asc / 2)
      c.restore()
    }
    const sealPlan = () => {
      const { w, asc } = countBox()
      const rand = sshRng(seed + 41)
      return sshCoverRow(W / 2 - w / 2 - 6, W / 2 + w / 2 + 6, H / 2 - asc / 2 - 6, H / 2 + asc / 2 + 6, rand)
    }

    // the seal: the last throws paint the count out
    const sealSplats = () => {
      const rand = sshRng(seed + 43)
      const off = Math.floor(rand() * 3)
      return sealPlan().map((p, i) => ({ x: p.x, y: p.y, sh: sshShape(p.s, rand, { streak: 0.7 }), color: cols[(off + i) % 3] }))
    }
    const drawSeal = (c: CanvasRenderingContext2D) => {
      for (const p of sealSplats()) drawSplat(c, p.x, p.y, p.sh, p.color, 1)
    }
    // ...then a flurry over the seal, so those letters get the same texture as the rest
    const flurry = () => {
      const rand = sshRng(seed + 47)
      const { w, asc } = countBox()
      const out = [] as Extract<Rec, { kind: "paint" }>[]
      for (let i = 0; i < 56; i++) {
        const mid = i < 14
        out.push({
          kind: "paint",
          x: (W / 2 + (rand() - 0.5) * w * 2.2) / W,
          y: (H / 2 + (rand() - 0.5) * asc * 2.4) / H,
          sz: mid ? 0.018 + rand() * 0.03 : 0.003 + rand() * 0.008,
          seed: Math.floor(rand() * 1e9),
          color: sshPick(rand(), cols),
        })
      }
      return out
    }

    const commit = (w: Wet) => {
      if (w.layer === "paper") {
        setCtx(cg)
        drawSplat(cg, w.x, w.y, w.sh, PAPER, 1)
      } else {
        setCtx(pg)
        drawSplat(pg, w.x, w.y, w.sh, w.color, 1)
        if (w.rec) recs.push(w.rec)
        if (w.specks) { setCtx(sg); drawSplat(sg, w.x, w.y, w.sh, w.color, 1, true) }
      }
    }

    const rebuildPaint = () => {
      setCtx(pg)
      pg.clearRect(0, 0, W, H)
      setCtx(sg)
      sg.clearRect(0, 0, W, H)
      base = baseCoat()
      const upto = phase === "load" ? baseNext : base.length
      for (let i = 0; i < upto; i++) drawSplat(pg, base[i].x, base[i].y, base[i].sh, base[i].color, 1)
      for (const r of recs) {
        if (r.kind === "count") { drawCount(pg, 100); drawSeal(pg); continue }
        const s = splatAt(r)
        drawSplat(pg, s.x, s.y, s.sh, r.color, 1)
        if (r.specks) drawSplat(sg, s.x, s.y, s.sh, r.color, 1, true)
      }
    }

    // Wet drips run off the flat bottoms of the last row's letters.
    const planDrips = (t: number) => {
      drips = []
      const r = rows[rows.length - 1]
      if (!r) return
      const y0 = Math.floor((r.base - fs * 0.25) * dpr), y1 = Math.min(mask.height - 1, Math.ceil((r.base + fs * 0.05) * dpr))
      const x0 = Math.max(0, Math.floor(r.x0 * dpr)), x1 = Math.min(mask.width - 1, Math.ceil(r.x1 * dpr))
      if (y1 <= y0 || x1 <= x0) return
      const data = mg.getImageData(x0, y0, x1 - x0, y1 - y0).data
      const ww = x1 - x0, hh = y1 - y0
      const alpha = (x: number, y: number) => data[(y * ww + x) * 4 + 3]
      const edges = [] as { x: number; y: number }[]
      const step = Math.max(1, Math.round(dpr * 2))
      for (let x = 0; x < ww; x += step) {
        for (let y = hh - 6; y > 0; y--) {
          if (alpha(x, y) > 128) {
            // skip the anti-aliased rows under a tilted edge, then require clear paper
            let clear = true
            for (let k = 3; k <= 7 && y + k < hh; k++) if (alpha(x, y + k) > 16) clear = false
            if (clear) edges.push({ x: (x + x0) / dpr, y: (y + y0) / dpr })
            break
          }
        }
      }
      // group into flat runs (stem bottoms)
      const runs = [] as { x: number; y: number }[][]
      let cur = [] as { x: number; y: number }[]
      for (const e of edges) {
        const p = cur[cur.length - 1]
        if (p && e.x - p.x <= (step / dpr) * 3.2 && Math.abs(e.y - p.y) <= 2.2) cur.push(e)
        else { if (cur.length) runs.push(cur); cur = [e] }
      }
      if (cur.length) runs.push(cur)
      const minRun = fs * 0.07
      const good = runs.filter((rn) => rn[rn.length - 1].x - rn[0].x >= minRun && rn[0].y > r.base - fs * 0.12)
      const rand = sshRng(seed + 57)
      for (let i = good.length - 1; i > 0; i--) { const j = Math.floor(rand() * (i + 1)); const tt = good[i]; good[i] = good[j]; good[j] = tt }
      const n = Math.max(3, Math.min(6, Math.round(W / 240)))
      // a drip may run down to the copy where the copy is, else to the bottom gutter
      const cL = copy.offsetLeft - 16, cR = copy.offsetLeft + copy.offsetWidth + 16
      const roomAt = (x: number) => (x > cL && x < cR ? copyTop - 18 : H - gutter - 8)
      const chosen = good.slice(0, n).sort((a, b) => a[0].x - b[0].x)
      chosen.forEach((rn, i) => {
        const span = rn[rn.length - 1].x - rn[0].x
        const pt = rn[Math.floor(rn.length * (0.3 + rand() * 0.4))]
        const maxLen = Math.min(roomAt(pt.x) - pt.y, H * 0.2)
        const w = Math.min(span * 0.34, fs * (0.024 + rand() * 0.022), maxLen / 3)
        if (maxLen < w * 3) return
        const sample = pg.getImageData(Math.round(pt.x * dpr), Math.round((pt.y - 4) * dpr), 1, 1).data
        drips.push({ x: pt.x, y: pt.y - 0.5, len: maxLen * (0.3 + rand() * 0.7), w, color: nearest(sample, cols), t0: t + i * 0.16 + rand() * 0.2 })
      })
    }

    const drawDrip = (d: Drip, k: number) => {
      const len = d.len * k
      if (len <= 0.5) return
      const { x, y, w } = d
      const yEnd = y + Math.max(w * 0.4, len)
      g.fillStyle = d.color
      g.beginPath()
      g.moveTo(x - w * 1.5, y - 0.5)
      g.quadraticCurveTo(x - w / 2, y - 0.5, x - w / 2, y + Math.min(w * 1.2, len))
      g.lineTo(x - w / 2, yEnd)
      g.arc(x, yEnd, w * 0.62 * Math.min(1, 0.5 + k), Math.PI, 0, true)
      g.lineTo(x + w / 2, y + Math.min(w * 1.2, len))
      g.quadraticCurveTo(x + w / 2, y - 0.5, x + w * 1.5, y - 0.5)
      g.closePath()
      g.fill()
      if (len > w * 2) {
        g.strokeStyle = "rgba(255,255,255,0.3)"
        g.lineWidth = Math.max(1, w * 0.16)
        g.lineCap = "round"
        g.beginPath()
        g.moveTo(x - w * 0.2, y + w * 1.3)
        g.lineTo(x - w * 0.2, yEnd - w * 0.2)
        g.stroke()
      }
    }

    const compose = (now: number) => {
      g.setTransform(1, 0, 0, 1, 0, 0)
      g.fillStyle = PAPER
      g.fillRect(0, 0, cv.width, cv.height)
      g.drawImage(paint, 0, 0)
      setCtx(g)
      for (const w of wet) if (w.layer === "paint") drawSplat(g, w.x, w.y, w.sh, w.color, (now - w.t0) / w.dur)
      if (phase === "load") drawCount(g, Math.round(sshClamp(lastP) * 100))
      if (phase === "cover" || phase === "hero") {
        tg.setTransform(1, 0, 0, 1, 0, 0)
        tg.globalCompositeOperation = "source-over"
        tg.clearRect(0, 0, tmp.width, tmp.height)
        tg.drawImage(cover, 0, 0)
        setCtx(tg)
        for (const w of wet) if (w.layer === "paper") drawSplat(tg, w.x, w.y, w.sh, PAPER, (now - w.t0) / w.dur)
        tg.setTransform(1, 0, 0, 1, 0, 0)
        tg.globalCompositeOperation = "destination-out"
        tg.drawImage(mask, 0, 0)
        // thick-paint shadow: the letters' shadow falls only on the paper around them
        tg.globalCompositeOperation = "source-atop"
        tg.shadowColor = "rgba(60, 36, 12, 0.22)"
        tg.shadowBlur = 6 * dpr
        tg.shadowOffsetX = 100000
        tg.shadowOffsetY = 2.5 * dpr
        tg.drawImage(mask, -100000, 0)
        tg.shadowColor = "transparent"
        tg.globalCompositeOperation = "source-over"
        g.setTransform(1, 0, 0, 1, 0, 0)
        g.drawImage(tmp, 0, 0)
        setCtx(g)
        for (const d of drips) drawDrip(d, still ? 1 : sshEaseInOut((now - d.t0) / 1.7))
      }
      g.setTransform(1, 0, 0, 1, 0, 0)
      g.drawImage(specks, 0, 0)
      setCtx(g)
      for (const w of wet) if (w.layer === "paint" && w.specks) drawSplat(g, w.x, w.y, w.sh, w.color, (now - w.t0) / w.dur, true)
    }

    const throwRec = (rec: Extract<Rec, { kind: "paint" }>, now: number, dur: number, specksToo = false) => {
      const s = splatAt(rec)
      const w = { x: s.x, y: s.y, sh: s.sh, color: rec.color, t0: now, dur, layer: "paint" as const, rec, specks: specksToo }
      if (still) commit(w)
      else wet.push(w)
    }

    const startCover = (now: number) => {
      phase = "cover"
      tCover = now
      setCtx(cg)
      cg.clearRect(0, 0, W, H)
      const rand = sshRng(seed + 71)
      const cx = W / 2, cy = (rows[0].top + rows[rows.length - 1].base) / 2
      const grid = sshCoverGrid(W, H, rand)
      const far = Math.hypot(W, H) / 2
      coverPlan = grid
        .map((p) => ({ ...p, seed: Math.floor(rand() * 1e9), at: (1 - Math.hypot(p.x - cx, (p.y - cy) * 1.4) / (far * 1.4)) * 0.85 + rand() * 0.2 }))
        .sort((a, b) => a.at - b.at)
      coverNext = 0
    }

    const toHero = (now: number) => {
      phase = "hero"
      tHero = now
      setCtx(cg)
      cg.fillStyle = PAPER
      cg.fillRect(0, 0, W, H)
      wet = wet.filter((w) => w.layer !== "paper")
      planDrips(still ? -10 : now - 0.15)
      root.dataset.stage = "hero"
      setStage("hero")
      nav.removeAttribute("inert")
      copy.removeAttribute("inert")
      bar.setAttribute("aria-valuenow", "100")
      onLoadedRef.current?.()
    }

    const finishInstantly = () => {
      // reduced motion (or a resize mid-handoff): the complete hero, no motion
      while (schedNext < sched.length) {
        const sp = sched[schedNext++]
        recs.push({ kind: "paint", x: sp.x, y: sp.y, sz: sp.sz, seed: sp.seed, color: sshPick(sp.c, cols) })
      }
      for (const w of wet) if (w.layer === "paint" && w.rec) recs.push(w.rec)
      wet = []
      if (!recs.some((r) => r.kind === "count")) recs.push({ kind: "count" }, ...flurry())
      phase = "hero"
      rebuildPaint()
      toHero(performance.now() / 1000)
    }

    const tick = () => {
      if (!alive) return
      raf = requestAnimationFrame(tick)
      const now = performance.now() / 1000
      if (phase === "wait") return
      if (phase === "load") {
        const u = (now - tStart - 0.2) / duration
        const p = u < 0 ? 0 : sshProgress(u)
        if (u >= 0) {
          // the first throws fill the letter band over the first 12%
          while (baseNext < base.length && p >= (baseNext / base.length) * 0.12) {
            const b = base[baseNext++]
            wet.push({ x: b.x, y: b.y, sh: b.sh, color: b.color, t0: now, dur: 0.62, layer: "paint" })
          }
          while (schedNext < sched.length && sched[schedNext].p <= p) {
            const sp = sched[schedNext++]
            const dur = sp.layer === "big" ? 0.55 : sp.layer === "mid" ? 0.42 : 0.3
            throwRec({ kind: "paint", x: sp.x, y: sp.y, sz: sp.sz, seed: sp.seed, color: sshPick(sp.c, cols) }, now, dur)
          }
        }
        if (Math.round(p * 100) !== Math.round(lastP * 100)) bar.setAttribute("aria-valuenow", String(Math.round(p * 100)))
        lastP = p
        dirty = true
        if (u >= 1) {
          phase = "seal"
          tSeal = now
          recs.push({ kind: "count" })
          setCtx(pg)
          drawCount(pg, 100)
          sealSplats().forEach((sp, i) => {
            wet.push({ ...sp, t0: now + 0.12 + i * 0.11, dur: 0.48, layer: "paint" })
          })
          flurry().forEach((r, i) => {
            const s = splatAt(r)
            wet.push({ x: s.x, y: s.y, sh: s.sh, color: r.color, t0: now + 0.5 + i * 0.009, dur: i < 14 ? 0.4 : 0.28, layer: "paint", rec: r })
          })
        }
      }
      // hold the paper back (capped) until the stencil is cut from the real face
      if (phase === "seal" && now - tSeal > 1.25 && (cutWithFont || now - tSeal > 3.75)) startCover(now)
      if (phase === "cover") {
        const el = now - tCover
        while (coverNext < coverPlan.length && coverPlan[coverNext].at * 1.05 <= el) {
          const c = coverPlan[coverNext++]
          wet.push({ x: c.x, y: c.y, sh: sshShape(c.s, sshRng(c.seed), { streak: 0.5 }), color: PAPER, t0: now, dur: 0.5, layer: "paper" })
        }
        if (coverNext >= coverPlan.length && !wet.some((w) => w.layer === "paper")) toHero(now)
      }
      // land splats whose impact has finished
      if (wet.length) {
        const keep = [] as Wet[]
        for (const w of wet) {
          if (now - w.t0 >= w.dur) commit(w)
          else keep.push(w)
        }
        wet = keep
        dirty = true
      }
      if (phase === "hero" && now - tHero < 4.5) dirty = true
      if (dirty) {
        dirty = false
        compose(now)
      }
    }

    // Play: click throws a splat, a fast drag flicks a streak.
    let last = { x: 0, y: 0, t: 0 }
    let lastFlick = 0
    const local = (e: PointerEvent) => {
      const r = root.getBoundingClientRect()
      return { x: (e.clientX - r.left) / W, y: (e.clientY - r.top) / H }
    }
    const onDown = (e: PointerEvent) => {
      if (phase === "wait" || (e.target as Element).closest("a,button")) return
      const p = local(e)
      const rr = Math.random
      last = { x: e.clientX, y: e.clientY, t: performance.now() }
      throwRec({ kind: "paint", x: p.x, y: p.y, sz: 0.035 + rr() * 0.035, seed: Math.floor(rr() * 1e9), color: sshPick(rr(), cols), specks: true }, performance.now() / 1000, 0.45, true)
    }
    const onMove = (e: PointerEvent) => {
      if (phase === "wait" || !(e.buttons & 1)) return
      const t = performance.now()
      const dx = e.clientX - last.x, dy = e.clientY - last.y, dt = Math.max(1, t - last.t)
      last = { x: e.clientX, y: e.clientY, t }
      const speed = Math.hypot(dx, dy) / dt
      if (speed < 0.9 || t - lastFlick < 80) return
      lastFlick = t
      const p = local(e)
      const rr = Math.random
      throwRec({ kind: "paint", x: p.x, y: p.y, sz: sshClamp(0.012 + speed * 0.008, 0.012, 0.04), seed: Math.floor(rr() * 1e9), color: sshPick(rr(), cols), dir: Math.atan2(dy, dx), specks: true }, t / 1000, 0.36, true)
    }
    cv.addEventListener("pointerdown", onDown)
    cv.addEventListener("pointermove", onMove)

    let started = false
    const begin = () => {
      if (!alive || started) return
      started = true
      layout()
      base = baseCoat()
      if (still) { finishInstantly(); compose(performance.now() / 1000); return }
      phase = "load"
      tStart = performance.now() / 1000
      dirty = true
    }

    const ro = new ResizeObserver(() => {
      if (!started) return
      const w = root.clientWidth, h = root.clientHeight
      if (Math.abs(w - W) < 1 && Math.abs(h - H) < 1) return
      layout()
      if (phase === "seal" || phase === "cover") { finishInstantly() }
      else {
        // landed paint is replayed from its records at the new size
        for (const w of wet) if (w.layer === "paint" && w.rec) recs.push(w.rec)
        wet = []
        rebuildPaint()
        if (phase === "hero") {
          setCtx(cg)
          cg.fillStyle = PAPER
          cg.fillRect(0, 0, W, H)
          planDrips(-10)
        }
      }
      compose(performance.now() / 1000)
    })
    ro.observe(root)

    // Wait (briefly) for the display face, so the stencil is cut from the real letters. Anton is self-hosted.
    const fontReady = document.fonts.load("400 100px Anton").then(() => null, () => null)
    fontReady.then(() => { fontDone = true })
    // the still has no motion to protect, so it waits longer for the face
    Promise.race([fontReady, new Promise((r) => setTimeout(r, still ? 2500 : 300))]).then(begin)
    // a late face: recut the stencil while the paint still covers the whole stage
    fontReady.then(() => {
      if (!alive || !started || cutWithFont || (phase !== "load" && phase !== "seal")) return
      for (const w of wet) if (w.layer === "paint" && w.rec) recs.push(w.rec)
      wet = []
      layout()
      rebuildPaint()
      dirty = true
    })
    raf = requestAnimationFrame(tick)

    return () => {
      alive = false
      cancelAnimationFrame(raf)
      ro.disconnect()
      cv.removeEventListener("pointerdown", onDown)
      cv.removeEventListener("pointermove", onMove)
    }
  }, [word, seed, duration, palKey, paper, topInset])

  return (
    <div
      ref={rootRef}
      className={"ssh-root" + (className ? " " + className : "")}
      data-stage={stage}
      data-audit-noscroll=""
      style={{ height, background: paper, color: ink, ["--ssh-g" as string]: "24px" } as React.CSSProperties}
    >
      {/* Raw, not as a text child: prerendered text is escaped ("Segoe UI" became &quot;), which broke the CSS and hydration. */}
      <style dangerouslySetInnerHTML={{ __html: SS_CSS }} />
      <canvas ref={canvasRef} className="ssh-canvas" aria-hidden="true" />
      <h1 ref={wordRef} className="ssh-word">{word}</h1>
      <div ref={barRef} className="ssh-sr" role="progressbar" aria-label="Loading" aria-valuemin={0} aria-valuemax={100} aria-valuenow={0} />
      <nav ref={navRef} className="ssh-nav ssh-in" aria-label="Hero" data-audit-gutter="right" style={{ ["--ssh-d" as string]: "0.35s" } as React.CSSProperties}>
        {links.map((l) => (
          <a key={l.label} href={l.href}>{l.label}</a>
        ))}
      </nav>
      <div ref={copyRef} className="ssh-copy" data-audit-gutter="">
        <p className="ssh-line ssh-in" style={{ color: muted, ["--ssh-d" as string]: "0.7s" } as React.CSSProperties}>{line}</p>
        <a className="ssh-cta ssh-in" href={cta.href} style={{ background: ink, color: paper, ["--ssh-d" as string]: "1.05s" } as React.CSSProperties}>
          {cta.label}
          <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true" fill="none">
            <path d="M3 8h10M9 4l4 4-4 4" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
        </a>
      </div>
    </div>
  )
}
