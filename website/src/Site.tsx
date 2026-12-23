import { LazyMotion, MotionConfig, domMax } from 'motion/react';
import { Footer } from './components/Footer';
import { Nav } from './components/Nav';
import { DownloadPage } from './home/DownloadPage';
import { Hero } from './home/Hero';
import { StencilHero } from './home/StencilHero';
import { About, DownloadSection, Faq, Features, FinalCta, GetStarted, HowItWorks, PrivacySection } from './home/Sections';
import { Splash } from './home/Splash';
import { DeletionPage, JoinPage, NotFoundPage, SupportPage } from './legal/HelpPages';
import { PrivacyPage } from './legal/PrivacyPage';
import { ConditionsPage, TermsOfServicePage } from './legal/TermsPages';

export type Page = 'index' | 'stencil' | 'download' | 'privacy' | 'terms' | 'conditions' | 'deletion' | 'support' | 'join' | '404';

const PAGES: Record<Exclude<Page, 'index' | 'stencil'>, () => JSX.Element> = {
  download: DownloadPage,
  privacy: PrivacyPage,
  terms: TermsOfServicePage,
  conditions: ConditionsPage,
  deletion: DeletionPage,
  support: SupportPage,
  join: JoinPage,
  '404': NotFoundPage,
};

/** The whole site; `page` comes from <html data-page>, so every route is a real HTML file. */
export function Site({ page }: { page: Page }) {
  const home = page === 'index' || page === 'stencil';
  const Body = home ? null : PAGES[page as keyof typeof PAGES];
  return (
    <LazyMotion features={domMax} strict>
      <MotionConfig reducedMotion="user">
        <div className="flex min-h-dvh flex-col">
          {page === 'index' && <Splash />}
          <Nav home={page === 'stencil' ? '/stencil/' : '/'} />
          <main id="main" className="flex-1">
            {Body ? <Body /> : (
              <>
                {page === 'stencil' ? <StencilHero /> : <Hero />}
                <HowItWorks />
                <Features />
                <GetStarted />
                <PrivacySection />
                <DownloadSection />
                <About />
                <Faq />
                <FinalCta />
              </>
            )}
          </main>
          <Footer />
        </div>
      </MotionConfig>
    </LazyMotion>
  );
}
