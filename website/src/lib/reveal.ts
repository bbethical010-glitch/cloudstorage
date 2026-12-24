/**
 * Blocks below the first screen ease in the first time they are scrolled to. Only what is still out of sight is hidden,
 * and only once this runs, so without JavaScript (or with reduced motion) everything is simply there.
 */
const BLOCKS = 'main section .en-poster, main section .en-lede, main section .en-card, main section .en-plug, main section .en-board, main section .en-prose > section, main section dl > div, main details.en-faq, footer .en-giant';

export function revealOnScroll() {
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches || !('IntersectionObserver' in window)) return;
  const io = new IntersectionObserver((entries) => {
    let i = 0; // Things that arrive together follow one another.
    entries.forEach((e) => { if (!e.isIntersecting && e.boundingClientRect.top > 0) return; const el = e.target as HTMLElement; io.unobserve(el); el.style.transitionDelay = `${Math.min(i++, 5) * 70}ms`; el.dataset.reveal = 'in'; window.setTimeout(() => { delete el.dataset.reveal; el.style.transitionDelay = ''; }, 1300); });
  }, { rootMargin: '0px 0px -8% 0px' });
  document.querySelectorAll<HTMLElement>(BLOCKS).forEach((el) => {
    if (el.closest('.hrh-root') || el.parentElement?.closest('[data-reveal]') || el.getBoundingClientRect().top < window.innerHeight) return;
    el.dataset.reveal = 'wait'; io.observe(el);
  });
}
