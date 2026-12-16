import { useEffect, useState } from 'react';
import SplashStencilHero from '@/components/ui/splash-stencil-hero';

type Brand = { paper: string; ink: string; muted: string; palette: string[] };

/** Light tokens (graphite-tokens.css), used for the server render and the first paint. */
const LIGHT: Brand = { paper: '#F0F0ED', ink: '#222629', muted: '#626A6C', palette: ['#C9362B', '#315F9E', '#D7A928', '#222629'] };

/** The live Graphite tokens: signal red, info blue and mustard paint, the text colour as the fourth, on the page background. */
function readBrand(): Brand {
  const cs = getComputedStyle(document.documentElement);
  const v = (name: string, fallback: string) => {
    const value = cs.getPropertyValue(name).trim();
    return /^#[0-9a-f]{6}$/i.test(value) ? value : fallback;
  };
  return {
    paper: v('--gs-bg', LIGHT.paper),
    ink: v('--gs-text', LIGHT.ink),
    muted: v('--gs-text-2', LIGHT.muted),
    palette: [v('--gs-primary', LIGHT.palette[0]), v('--gs-info', LIGHT.palette[1]), v('--gs-secondary', LIGHT.palette[2]), v('--gs-text', LIGHT.palette[3])],
  };
}

/** Follows light/dark: the theme switch (data-theme) and the system setting. */
function useBrand() {
  const [brand, setBrand] = useState<Brand>(LIGHT);
  useEffect(() => {
    const update = () => setBrand((prev) => {
      const next = readBrand();
      return JSON.stringify(prev) === JSON.stringify(next) ? prev : next;
    });
    update();
    const mo = new MutationObserver(update);
    mo.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] });
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    mq.addEventListener('change', update);
    return () => { mo.disconnect(); mq.removeEventListener('change', update); };
  }, []);
  return brand;
}

/**
 * The stencil hero with Enablit's words and colours: the paint that loads the page becomes the wordmark. The site's own
 * navigation floats over it, so its links stay empty and the top is kept clear.
 */
export function StencilHero() {
  const brand = useBrand();
  return (
    <SplashStencilHero
      height="100svh"
      word="ENABLIT"
      line="Plug an SSD, hard drive, pen drive or SD card into a spare Android phone, and open it from any browser, anywhere. No NAS, no subscription."
      cta={{ label: 'Get the app', href: '#download' }}
      links={[]}
      topInset={88}
      seed={11}
      duration={3.2}
      paper={brand.paper}
      ink={brand.ink}
      muted={brand.muted}
      palette={brand.palette}
    />
  );
}
