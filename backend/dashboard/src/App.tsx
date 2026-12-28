import { useCallback, useEffect, useState, type ComponentType } from 'react';
import { api, setUnauthorizedHandler, useApi } from './api';
import { StepUpDialog, type AuthState } from './auth';
import {
  IconBell,
  IconBranch,
  IconBug,
  IconFlag,
  IconKey,
  IconList,
  IconMail,
  IconLogout,
  IconMoon,
  IconOverview,
  IconPhone,
  IconRelay,
  IconShield,
  IconSliders,
  IconSun,
} from './components/icons';
import { Link, navigate, usePath } from './router';
import { SignIn } from './pages/SignIn';
import { Overview } from './pages/Overview';
import { Relay } from './pages/Relay';
import { Fleet } from './pages/Fleet';
import { Project } from './pages/Project';
import { Config } from './pages/Config';
import { Abuse } from './pages/Abuse';
import { Credentials } from './pages/Credentials';
import { Security } from './pages/Security';
import { Audit } from './pages/Audit';
import { Notifications } from './pages/Notifications';
import { Problems } from './pages/Problems';
import { Signups } from './pages/Signups';
import { Skeleton } from './components/ui';

interface Route {
  path: string;
  label: string;
  icon: ComponentType<{ size?: number }>;
  page: ComponentType<{ auth: AuthState; refreshAuth: () => void }>;
  group: 'Monitor' | 'Operate' | 'Protect';
}

const ROUTES: Route[] = [
  { path: '/', label: 'Overview', icon: IconOverview, page: Overview, group: 'Monitor' },
  { path: '/relay', label: 'Relay', icon: IconRelay, page: Relay, group: 'Monitor' },
  { path: '/fleet', label: 'Devices', icon: IconPhone, page: Fleet, group: 'Monitor' },
  { path: '/project', label: 'Delivery', icon: IconBranch, page: Project, group: 'Monitor' },
  { path: '/signups', label: 'Sign-ups', icon: IconMail, page: Signups, group: 'Operate' },
  { path: '/problems', label: 'Problem reports', icon: IconBug, page: Problems, group: 'Operate' },
  { path: '/notifications', label: 'Notifications', icon: IconBell, page: Notifications, group: 'Operate' },
  { path: '/config', label: 'Remote config', icon: IconSliders, page: Config, group: 'Operate' },
  { path: '/abuse', label: 'Abuse & blocks', icon: IconFlag, page: Abuse, group: 'Operate' },
  { path: '/credentials', label: 'Credentials', icon: IconKey, page: Credentials, group: 'Protect' },
  { path: '/security', label: 'Passkeys & sessions', icon: IconShield, page: Security, group: 'Protect' },
  { path: '/audit', label: 'Audit log', icon: IconList, page: Audit, group: 'Protect' },
];

type Theme = 'system' | 'light' | 'dark';

function useTheme(): [Theme, (t: Theme) => void] {
  const [theme, setTheme] = useState<Theme>(() => (localStorage.getItem('esc-theme') as Theme) || 'system');
  useEffect(() => {
    if (theme === 'system') document.documentElement.removeAttribute('data-theme');
    else document.documentElement.setAttribute('data-theme', theme);
    localStorage.setItem('esc-theme', theme);
  }, [theme]);
  return [theme, setTheme];
}

function useNow(intervalMs = 15_000) {
  const [now, setNow] = useState(Date.now());
  useEffect(() => {
    const id = window.setInterval(() => setNow(Date.now()), intervalMs);
    return () => window.clearInterval(id);
  }, [intervalMs]);
  return now;
}

function Shell({ auth, refreshAuth }: { auth: AuthState; refreshAuth: () => void }) {
  const path = usePath();
  const [theme, setTheme] = useTheme();
  const now = useNow();
  const route = ROUTES.find((r) => r.path === path) ?? ROUTES[0];
  const overview = useApi<{ security: { openAbuseReports: number; openProblems: number; openSignups: number } }>('/overview', 120_000);
  const waiting: Record<string, number> = { '/abuse': overview.data?.security.openAbuseReports ?? 0, '/problems': overview.data?.security.openProblems ?? 0, '/signups': overview.data?.security.openSignups ?? 0 };
  const Page = route.page;

  useEffect(() => {
    document.title = `${route.label} · Enablit control`;
  }, [route.label]);

  const signOut = async () => {
    await api('/auth/logout', { body: {} }).catch(() => undefined);
    navigate('/');
    refreshAuth();
  };

  const minutesLeft = auth.session ? Math.max(0, Math.round((auth.session.idleExpiresAt - now) / 60_000)) : 0;
  const isDark = theme === 'dark' || (theme === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches);
  const nextTheme: Theme = isDark ? 'light' : 'dark';

  let lastGroup = '';
  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">
          <img className="brand-mark" src="/favicon.svg" alt="" />
          <div>
            <div className="brand-name">Enablit</div>
            <div className="brand-sub">Control · {auth.rpId === 'localhost' ? 'local' : auth.rpId.split('.')[0]}</div>
          </div>
        </div>
        <nav className="nav" aria-label="Sections">
          {ROUTES.map((r) => {
            const header = r.group !== lastGroup ? <div className="nav-group">{r.group}</div> : null;
            lastGroup = r.group;
            const Icon = r.icon;
            return (
              <div key={r.path} style={{ display: 'contents' }}>
                {header}
                <Link to={r.path} aria-current={r === route ? 'page' : undefined}>
                  <Icon />
                  {r.label}
                  {waiting[r.path] > 0 && (
                    <span className="nav-count" aria-label={`${waiting[r.path]} open`}>
                      {waiting[r.path]}
                    </span>
                  )}
                </Link>
              </div>
            );
          })}
        </nav>
        <div className="sidebar-foot">
          <div className="session-line">
            <span title="Signed in with this passkey">{auth.session?.passkeyName}</span>
            <span className="faint num" title="Session ends after 30 idle minutes">
              {minutesLeft} min idle left
            </span>
          </div>
          <div className="session-line">
            <button type="button" className="btn ghost small" onClick={() => setTheme(nextTheme)} aria-label={`Switch to ${nextTheme} theme`}>
              {isDark ? <IconSun /> : <IconMoon />}
              {isDark ? 'Light' : 'Dark'}
            </button>
            <button type="button" className="btn ghost small" onClick={signOut}>
              <IconLogout />
              Sign out
            </button>
          </div>
        </div>
      </aside>
      <main className="main" id="main">
        <Page auth={auth} refreshAuth={refreshAuth} />
      </main>
      <StepUpDialog />
    </div>
  );
}

export function App() {
  const [auth, setAuth] = useState<AuthState | null>(null);
  const [error, setError] = useState<string | null>(null);

  const refreshAuth = useCallback(() => {
    api<AuthState>('/auth/state')
      .then((s) => {
        setAuth(s);
        setError(null);
      })
      .catch((e: Error) => setError(e.message));
  }, []);

  useEffect(() => {
    refreshAuth();
    setUnauthorizedHandler(refreshAuth);
    return () => setUnauthorizedHandler(null);
  }, [refreshAuth]);

  if (error && !auth) {
    return (
      <div className="auth">
        <div className="auth-card">
          <h1>Control service unavailable</h1>
          <p className="muted">{error}</p>
          <button type="button" className="btn" onClick={refreshAuth}>
            Try again
          </button>
        </div>
      </div>
    );
  }
  if (!auth) {
    return (
      <div className="auth" aria-busy="true">
        <div className="auth-card">
          <Skeleton height={22} width="60%" />
          <Skeleton height={14} />
          <Skeleton height={38} />
        </div>
      </div>
    );
  }
  if (!auth.session) return <SignIn auth={auth} onSignedIn={refreshAuth} />;
  return <Shell auth={auth} refreshAuth={refreshAuth} />;
}
