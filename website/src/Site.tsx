import { LazyMotion, MotionConfig, domMax } from 'motion/react';
import { Footer } from './components/Footer';
import { Nav } from './components/Nav';
import { Hero } from './home/Hero';
import { About, DownloadSection, Faq, Features, FinalCta, GetStarted, HowItWorks, PrivacySection } from './home/Sections';
import { Splash } from './home/Splash';
import { DeletionPage, JoinPage, NotFoundPage, SupportPage } from './legal/HelpPages';
import { PrivacyPage } from './legal/PrivacyPage';
import { ConditionsPage, TermsOfServicePage } from './legal/TermsPages';

export type Page = 'index' | 'privacy' | 'terms' | 'conditions' | 'deletion' | 'support' | 'join' | '404';

const PAGES: Record<Exclude<Page, 'index'>, () => JSX.Element> = {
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
  const Body = page === 'index' ? null : PAGES[page];
  return (
    <LazyMotion features={domMax} strict>
      <MotionConfig reducedMotion="user">
        <div className="flex min-h-dvh flex-col">
          {page === 'index' && <Splash />}
          <Nav />
          <main id="main" className="flex-1">
            {Body ? <Body /> : (
              <>
                <Hero />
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
