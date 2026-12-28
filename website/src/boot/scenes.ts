import { mix, shadowOn } from '../sky/skies';

/**
 * The loading scene of every page but the home page: its colour, its words and its drawing as it looks before anything
 * moves. vite.config.ts puts them in the page's HTML, so they are there with the first paint; src/boot/moves.ts moves them.
 * Drawings are 240 by 200, with the outline and colours of the weather symbols. Each scene is about its own page.
 */
export interface Scene { /** Under the drawing: the page's own colour, or a shade of it when the scene opens onto the page. */ field: string; fg: string; /** Before and after half-way. */ says: [string, string]; art: string }

const INK = '#222629'; const PAPER = '#F0F0ED'; const SUN = '#E9BE4C'; const RED = '#C9362B'; const BLUE = '#315F9E';
const CLOUD = 'M144 120H56a32 32 0 0 1-2-64A40 40 0 0 1 136 64a28 28 0 0 1 8 56z';
const line = (width = 4, colour = INK) => `stroke="${colour}" stroke-width="${width}" stroke-linejoin="round" stroke-linecap="round"`;
const paper = (name: string, tint: string, at: string) => `<g data-b="${name}" style="${at}"><path d="M-19-24H7L19-12V24H-19z" fill="${tint}" ${line(2.4)}/><path d="M7-24V-12H19M-11-2H11M-11 6H11M-11 14H2" ${line(1.8)}/></g>`;
const times = (n: number, make: (i: number) => string) => Array.from({ length: n }, (_, i) => make(i)).join('');
const TINTS = ['#F8E9BD', '#D9E5F4', '#F6DEDB', '#D5EBDD', '#E6DDF1'];

export const SCENES: Record<string, Scene> = {
  // Files drop into the drive, which then takes its place in the page's own sky.
  download: { field: BLUE, fg: '#FFFFFF', says: ['Making room', 'Ready to catch'], art:
    times(3, (i) => paper(`file${i}`, TINTS[i], 'opacity:0'))
    + `<g data-b="drive" style="transform:translate(120px,112px)"><path d="M-32 4h72a10 10 0 0 1 10 10v44a10 10 0 0 1-10 10h-72a10 10 0 0 1-10-10V14a10 10 0 0 1 10-10z" fill="${shadowOn(BLUE)}"/><path d="M-24-22H24V2H-24z" fill="${PAPER}" ${line(3)}/><path d="M-14-14h9v8h-9zM5-14h9v8H5z" fill="${INK}"/><rect x="-46" width="92" height="64" rx="10" fill="${RED}" ${line(3)}/><circle data-b="light" cx="28" cy="18" r="6" fill="${SUN}" ${line(3)}/></g>` },

  // The screws come out, the lid of a drive swings open on the last one, and the whole screen does the same.
  'how-it-works': { field: '#116B3C', fg: '#FFFFFF', says: ['Taking the lid off', 'Have a look inside'], art:
    `<rect x="42" y="28" width="156" height="144" rx="14" fill="#2B3033" ${line()}/><g data-b="disc" style="transform-origin:106px 100px"><circle cx="106" cy="100" r="50" fill="${SUN}" ${line()}/><path d="M106 62a38 38 0 0 1 33 19M106 138a38 38 0 0 1-33-19" fill="none" ${line(3.4)}/><circle cx="106" cy="100" r="13" fill="${PAPER}" ${line()}/></g><g data-b="arm" style="transform-origin:176px 148px"><path d="M176 148L130 116" ${line(15)}/><path d="M176 148L130 116" ${line(7, RED)}/><circle cx="176" cy="148" r="10" fill="${RED}" ${line()}/></g>`
    + `<g data-b="lid" style="transform-origin:62px 48px"><rect x="42" y="28" width="156" height="144" rx="14" fill="${PAPER}" ${line()}/><rect x="78" y="72" width="84" height="56" rx="6" fill="${TINTS[1]}" ${line(3)}/><path d="M92 90h40M92 104h56" ${line(4)}/>`
    + times(4, (i) => `<g data-b="screw${i}" style="transform:translate(${[62, 178, 178, 62][i]}px,${[48, 48, 152, 152][i]}px)"><circle r="8.5" fill="#B8BCB8" ${line(3)}/><path d="M-4.5-2.5L4.5 2.5" ${line(2.8)}/></g>`) + '</g>' },

  // The drive is plugged into the laptop you have with you; a file goes out to a phone, whose screen becomes the page.
  about: { field: '#AA2D24', fg: '#FFFFFF', says: ['Your drive comes along', 'Its files go further'], art:
    `<path d="M-8 178H248" ${line(4)}/>`
    + `<path d="M56 84h84a8 8 0 0 1 8 8v66H48V92a8 8 0 0 1 8-8z" fill="${INK}" ${line()}/><path data-b="lamp" d="M58 94h80v56H58z" fill="#2B3033"/><path d="M40 160h116v8a10 10 0 0 1-10 10H50a10 10 0 0 1-10-10z" fill="#B8BCB8" ${line()}/>`
    + `<g ${line(3)}><path d="M28 161h12v12H28z" fill="#FFFFFF"/><rect x="-14" y="152" width="44" height="30" rx="5" fill="${BLUE}"/></g><circle data-b="light" cx="-4" cy="167" r="3.4" fill="${INK}"/>`
    + times(8, (i) => { const t = (i + 1) / 9; const u = 1 - t; const x = u * u * u * 98 + 3 * u * u * t * 104 + 3 * u * t * t * 190 + t * t * t * 204; const y = u * u * u * 78 + 3 * u * u * t * -2 + 3 * u * t * t * -2 + t * t * t * 62; return `<circle data-b="dot${i}" cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="3.6" fill="${PAPER}" style="opacity:0"/>`; })
    + `<g data-b="phone"><path fill-rule="evenodd" d="M185 74h38a9 9 0 0 1 9 9v86a9 9 0 0 1-9 9h-38a9 9 0 0 1-9-9V83a9 9 0 0 1 9-9zM184 86v78h40V86z" fill="${PAPER}" ${line()}/></g><path data-b="screen" d="M184 86h40v78h-40z" fill="${INK}"/>`
    + paper('file', TINTS[0], 'opacity:0') },

  // Before sunrise: somebody is sketched, smiles, waves and ducks below the horizon as the sun comes up.
  founder: { field: mix(INK, '#D7A928', .25), fg: PAPER, says: ['Nearly morning', 'Oh, hello'], art:
    `<g data-b="arm" style="transform:translate(178px,166px) scale(0)"><path d="M0 0L20-46" ${line(27)}/><path d="M0 0L20-46" ${line(19, RED)}/><circle cx="24" cy="-58" r="13" fill="#FFFFFF" ${line()}/></g>`
    + `<g data-b="fill" style="opacity:0"><path d="M48 192a72 66 0 0 1 144 0z" fill="${RED}"/><circle cx="120" cy="84" r="46" fill="#FFFFFF"/></g>`
    + `<g fill="none" stroke-dasharray="1 1.1" ${line(4, PAPER)}><path data-b="draw0" d="M120 38a46 46 0 1 0 .1 0" pathLength="1" stroke-dashoffset="1"/><path data-b="draw1" d="M48 192a72 66 0 0 1 144 0z" pathLength="1" stroke-dashoffset="1"/></g>`
    + `<g data-b="ink" style="opacity:0" fill="none" ${line()}><path d="M48 192a72 66 0 0 1 144 0z"/><circle cx="120" cy="84" r="46"/></g>`
    + `<g data-b="eyes" style="transform:translate(120px,80px) scaleY(0)" fill="${INK}"><circle cx="-14" r="4.4"/><circle cx="14" r="4.4"/></g><path data-b="smile" d="M102 100q18 17 36 0" fill="none" pathLength="1" stroke-dasharray="1 1.1" stroke-dashoffset="1" style="opacity:0" ${line()}/>` },

  // A question drawn on a foggy window. The wiper takes the fog and the question away.
  support: { field: '#E8E9E6', fg: INK, says: ['A bit foggy in here', 'Wiping the window'], art:
    `<g fill="none" stroke-dasharray="1 1.1" ${line(19, '#8E9490')}><path data-b="hook" d="M84 62C84 14 160 12 160 62C160 98 121 92 121 128" pathLength="1" stroke-dashoffset="1" style="opacity:0"/></g><circle data-b="point" cx="121" cy="166" r="12" fill="#8E9490" style="transform-origin:121px 166px;transform:scale(0)"/>` },

  // Pressure builds in a cloud until one bolt lets it out, and the sky cracks open along it.
  report: { field: '#151719', fg: PAPER, says: ['Something’s brewing', 'Let it out'], art:
    `<g data-b="puff0" style="opacity:0"><circle r="11" fill="#2B3033" ${line(4, PAPER)}/></g><g data-b="puff1" style="opacity:0"><circle r="9" fill="#2B3033" ${line(4, PAPER)}/></g>`
    + `<g data-b="cloud" style="transform-origin:120px 100px"><path d="${CLOUD}" transform="translate(20 12)" fill="#41474A" ${line(4, PAPER)}/><g fill="none" ${line(4.5, PAPER)}><path data-b="brow0" d="M94 88L112 94"/><path data-b="brow1" d="M146 88L128 94"/><path data-b="mouth" d="M108 114h24"/></g><circle cx="105" cy="101" r="3.6" fill="${PAPER}"/><circle cx="135" cy="101" r="3.6" fill="${PAPER}"/></g>` },

  // An umbrella opens over your file and then walks to its place in the page's own rain.
  privacy: { field: '#7552A3', fg: '#FFFFFF', says: ['Looks like rain', 'Keeping it dry'], art:
    `<path data-b="rain" d="" fill="none" stroke="#FFFFFF" stroke-width="3" stroke-linecap="round" opacity=".45"/>`
    + paper('file', '#FFFFFF', 'transform:translate(120px,158px) scale(1.35)')
    + `<g data-b="umbrella" style="transform:translate(120px,104px) scale(.72)"><path d="M0-112V70a14 14 0 0 1-28 0" fill="none" ${line(7)}/><g data-b="canopy" style="transform:scaleX(.12)"><path d="M0-112Q-117.6-110.4-120 0Q-81.6-20-43.2 0Q-42.3-110.4 0-112z" fill="${SUN}" ${line()}/><path d="M0-112Q-42.3-110.4-43.2 0Q0-20 43.2 0Q42.3-110.4 0-112z" fill="${PAPER}" ${line()}/><path d="M0-112Q42.3-110.4 43.2 0Q81.6-20 120 0Q117.6-110.4 0-112z" fill="${SUN}" ${line()}/></g></g>` },

  // Loose sheets blow in and settle into a neat pile, with the part that matters marked. The wind turns the page.
  terms: { field: PAPER, fg: INK, says: ['Sorting the papers', 'Marking what matters'], art:
    times(4, (i) => `<g data-b="sheet${i}" style="opacity:0"><path d="M-52-68H26L52-42V68H-52z" fill="${[TINTS[1], TINTS[2], TINTS[3], '#FFFFFF'][i]}" ${line()}/>${i === 3 ? `<path data-b="marker" d="M-37 3H37" stroke="${SUN}" stroke-width="19" pathLength="1" stroke-dasharray="1 1.1" stroke-dashoffset="1" style="opacity:0"/>` : ''}<path d="M26-68V-42H52M-32-30H8M-32-14H30M-32 3H30M-32 20H30M-32 37H6" fill="none" ${line(3.4)}/></g>`) },

  // The cloud is pulled off the sun, and the sun fills the page.
  conditions: { field: '#EDD48A', fg: INK, says: ['A little cloudy', 'There it is'], art:
    `<g data-b="rays" style="transform-origin:120px 96px;transform:scale(.6)" ${line(7)}>${times(10, (i) => `<path d="M120 40V22" transform="rotate(${i * 36} 120 96)"/>`)}</g><circle data-b="sun" cx="120" cy="96" r="42" fill="#D7A928" ${line()}/>`
    + `<g data-b="cloud"><path d="${CLOUD}" transform="translate(20 14)" fill="#FFFFFF" ${line()}/></g>` },

  // A sheet goes into the shredder and comes out as snow, which melts away.
  deletion: { field: '#A9C3E3', fg: INK, says: ['Making some snow', 'Letting it melt'], art:
    `<clipPath id="b-in"><path d="M0-80H240V88H0z"/></clipPath>${times(12, (i) => `<circle data-b="flake${i}" r="6.5" fill="#FFFFFF" ${line(3)} style="opacity:0"/>`)}`
    + `<g clip-path="url(#b-in)"><g data-b="sheet" style="transform:translate(120px,24px)"><path d="M-42-56H20L42-34V56H-42z" fill="#FFFFFF" ${line()}/><path d="M20-56V-34H42M-26-22H8M-26-6H24M-26 10H24M-26 26H4" fill="none" ${line(3.4)}/></g></g>`
    + `<g data-b="machine"><rect x="52" y="82" width="136" height="30" rx="8" fill="${BLUE}" ${line()}/><path d="M68 90H172" ${line(5)}/><circle cx="174" cy="102" r="3.6" fill="${SUN}"/></g>` },

  // The invitation comes out of its envelope.
  join: { field: '#AA2D24', fg: '#FFFFFF', says: ['Opening your invite', 'Come on in'], art:
    `<path d="M36 80H204V176H36z" fill="#D8D9D5" ${line()}/><path data-b="back" d="M36 80L120 4L204 80z" fill="#D8D9D5" style="transform-origin:120px 80px;transform:scaleY(0)" ${line()}/>`
    + `<g data-b="card"><rect x="56" y="88" width="128" height="80" rx="6" fill="${SUN}" ${line()}/><path d="M104 128a16 16 0 0 1 32 0z" fill="${RED}" ${line(3)}/><path d="M94 128H146" ${line(4)}/></g>`
    + `<path d="M36 80L120 138L204 80V176H36z" fill="${PAPER}" ${line()}/><path d="M36 176L98 124M204 176L142 124" ${line()}/><path data-b="flap" d="M36 80L120 146L204 80z" fill="#FFFFFF" style="transform-origin:120px 80px" ${line()}/>` },

  // The drawer of the teaser: it rattles, opens, and the drive comes up out of the light.
  get: { field: '#352E49', fg: PAPER, says: ['What’s in the drawer?', 'Here it comes'], art:
    `<path d="M52 150V196M188 150V196" ${line(10)}/><rect x="36" y="74" width="168" height="84" fill="#5B3A43" ${line()}/><path data-b="light" d="M50 86H190V122H50z" fill="${SUN}" style="opacity:0" ${line()}/>`
    + `<clipPath id="b-up"><path d="M0-80H240V120H0z"/></clipPath><g clip-path="url(#b-up)"><g data-b="drive" style="transform:translate(120px,176px)"><rect x="-22" y="-48" width="44" height="86" rx="8" fill="${RED}" ${line()}/><circle cy="-32" r="6" fill="${SUN}" ${line(3)}/><path d="M-6-12V12M6-4V12" ${line(3.4, PAPER)}/></g></g>`
    + `<rect x="28" y="62" width="184" height="14" rx="3" fill="#6E4850" ${line()}/><g data-b="front"><rect x="44" y="84" width="152" height="68" fill="#8F6A3E" ${line()}/><rect x="100" y="110" width="40" height="12" rx="6" fill="#B7B2C4" ${line()}/></g>` },

  // The moon is asleep, hears somebody and opens one eye. Then the night opens like an eye.
  404: { field: '#2B3033', fg: PAPER, says: ['Shh', 'Who’s there?'], art:
    times(3, (i) => `<path data-b="z${i}" d="M-7-7H7L-7 7H7" fill="none" style="opacity:0" ${line(4, PAPER)}/>`)
    + `<g data-b="moon" style="transform-origin:120px 150px"><circle cx="120" cy="108" r="58" fill="${SUN}" ${line()}/><circle cx="92" cy="140" r="7" fill="#D7A928"/><circle cx="154" cy="84" r="5" fill="#D7A928"/>`
    + `<path d="M66 84C72 34 118 14 178 30L172 76C140 56 100 58 66 84z" fill="${BLUE}" ${line()}/><circle cx="184" cy="30" r="10" fill="${PAPER}" ${line()}/>`
    + `<path d="M134 108q9 9 18 0" fill="none" ${line()}/><path data-b="lid" d="M88 108q9 9 18 0" fill="none" ${line()}/><g data-b="eye" style="transform-origin:97px 108px;transform:scaleY(0)"><circle cx="97" cy="108" r="12" fill="#FFFFFF" ${line()}/><circle data-b="pupil" cx="97" cy="108" r="4.6" fill="${INK}"/></g><path data-b="snore" d="M114 134h12" ${line()}/></g>` },
};

/** Decides whether the scene plays, before the first paint. Same rules as the home page's, except that these also play, shorter, when coming from another page of this site.
 *  If the page's script hasn't taken over after 6 s, the page opens without it. */
const GATE = `(function(){var n=performance.getEntriesByType('navigation')[0],t=n?n.type:'navigate';if(location.hash||matchMedia('(prefers-reduced-motion: reduce)').matches||t==='back_forward')return;var h=document.documentElement;if(t!=='reload'&&document.referrer.indexOf(location.origin+'/')===0)h.dataset.quick='';h.classList.add('booting');setTimeout(function(){if('scene' in h.dataset||!h.classList.contains('booting'))return;h.classList.remove('booting');var b=document.getElementById('en-boot');if(b)b.remove()},6000)})()`;

const CSS = (s: Scene) => `#en-boot{display:none;position:fixed;inset:0;z-index:40;overflow:hidden;color:${s.fg};--w:min(74vw,480px,64svh)}.booting #en-boot,#en-boot[data-on]{display:block}#en-boot[data-on]{pointer-events:none}.booting #root{visibility:hidden}.booting .en-nav{visibility:visible}`
  + `#en-boot [data-b=page]{position:absolute;inset:0;background:${s.field}}#en-boot [data-b=page][data-cut]{background:none}#en-boot [data-b=field],#en-boot [data-b=over]{position:absolute;inset:0;width:100%;height:100%;overflow:visible}`
  + `#en-boot [data-b=art]{position:absolute;left:0;right:0;top:0;bottom:4svh;margin:auto;width:var(--w);height:auto;aspect-ratio:240/200;overflow:visible;transform-origin:0 0}`
  + `#en-boot p{position:absolute;left:16px;right:16px;top:calc(48% + var(--w)*.4167 + 30px);margin:0;text-align:center;font:700 clamp(18px,1rem + .5vw,23px) "Space Grotesk",system-ui,sans-serif;letter-spacing:-.01em}`;

/** What vite.config.ts writes into a page: [end of the head, start of the body]. */
export function sceneHtml(page: string, title: string): [string, string] | null {
  const s = SCENES[page]; if (!s) return null;
  return [`<script>${GATE}</script>\n    <style>${CSS(s)}</style>`,
    `<div id="en-boot" role="status" aria-label="${title} is loading"><div data-b="page"><svg data-b="field" aria-hidden="true"><path data-b="a" fill="${s.field}" fill-rule="evenodd"/><path data-b="b" fill="${s.field}"/></svg><svg data-b="art" viewBox="0 0 240 200" fill="none" aria-hidden="true">${s.art}</svg><p data-b="words">${s.says[0]}</p></div><svg data-b="over" aria-hidden="true"></svg></div>`];
}
