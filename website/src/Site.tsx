import { Footer } from './components/Footer';
import { Nav } from './components/Nav';
import { Home } from './home/Home';
import { DeletionPage, JoinPage, NotFoundPage } from './legal/OtherPages';
import { PrivacyPage } from './legal/PrivacyPage';
import { ConditionsPage, TermsOfServicePage } from './legal/TermsPages';
import { AboutPage } from './pages/AboutPage';
import { DownloadPage } from './pages/DownloadPage';
import { FounderPage } from './pages/FounderPage';
import { GetPage } from './pages/GetPage';
import { HowPage } from './pages/HowPage';
import { ReportPage } from './pages/ReportPage';
import { SupportPage } from './pages/SupportPage';

const PAGES = {
  index: Home, 'how-it-works': HowPage, download: DownloadPage, about: AboutPage, founder: FounderPage, support: SupportPage, report: ReportPage, privacy: PrivacyPage,
  terms: TermsOfServicePage, conditions: ConditionsPage, deletion: DeletionPage, join: JoinPage, get: GetPage, '404': NotFoundPage,
};
export type Page = keyof typeof PAGES;

/** The whole site; `page` comes from <html data-page>, so every route is a real HTML file. */
export function Site({ page }: { page: Page }) {
  const Body = PAGES[page];
  return <div className="flex min-h-svh flex-col"><Nav page={page} /><main id="main" className="flex-1"><Body /></main><Footer /></div>;
}
