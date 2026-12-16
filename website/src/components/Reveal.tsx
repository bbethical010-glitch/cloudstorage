import { m } from 'motion/react';
import type { ReactNode } from 'react';
import { EASE_OUT } from '../lib/hooks';

/**
 * Rises into place the first time it scrolls into view; reduced motion keeps only the fade (MotionConfig "user").
 * The prerendered HTML holds the text (for search and link previews) at a near-zero opacity until the script runs,
 * so it is used on the home page only. Legal pages never use it: they must read fully without JavaScript.
 */
export function Reveal({ children, delay = 0, y = 24, className, as = 'div' }: {
  children: ReactNode; delay?: number; y?: number; className?: string; as?: 'div' | 'li' | 'section' | 'article';
}) {
  const Tag = m[as];
  return (
    <Tag
      className={className}
      initial={{ opacity: 0.01, transform: `translateY(${y}px)` }}
      whileInView={{ opacity: 1, transform: 'translateY(0px)' }}
      viewport={{ once: true, margin: '0px 0px -12% 0px' }}
      transition={{ duration: 0.8, delay, ease: EASE_OUT }}
    >
      {children}
    </Tag>
  );
}
