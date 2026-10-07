import { Outlet, useLocation, useNavigate } from "react-router";
import { useEffect } from "react";
import { Toaster } from "sonner";
import { Home, FolderOpen, Settings2 } from "lucide-react";
import { motion, AnimatePresence } from "motion/react";

function AndroidBottomNav() {
  const location = useLocation();
  const navigate = useNavigate();

  const tabs = [
    { path: "/", icon: Home, label: "Home" },
    { path: "/browser", icon: FolderOpen, label: "Files" },
    { path: "/settings", icon: Settings2, label: "Settings" }
  ];

  return (
    <div className="fixed bottom-6 left-1/2 -translate-x-1/2 z-50 w-full max-w-[300px]">
      <div className="glass-panel backdrop-blur-xl bg-background/60 border border-white/10 dark:border-white/5 rounded-full px-2 py-2 flex items-center justify-between shadow-2xl">
        {tabs.map((tab) => {
          const isActive = location.pathname === tab.path;
          const Icon = tab.icon;
          return (
            <button
              key={tab.path}
              onClick={() => navigate(tab.path)}
              className={`relative flex items-center justify-center w-16 h-12 rounded-full transition-all duration-300 ${isActive ? 'text-primary' : 'text-muted-foreground hover:text-foreground'}`}
            >
              {isActive && (
                <motion.div
                  layoutId="bottom-nav-indicator"
                  className="absolute inset-0 bg-primary/10 rounded-full"
                  transition={{ type: "spring", bounce: 0.2, duration: 0.6 }}
                />
              )}
              <Icon className="w-5 h-5 relative z-10" />
            </button>
          );
        })}
      </div>
    </div>
  );
}

export function Root() {
  const location = useLocation();
  const navigate = useNavigate();

  const isAndroid = !!window.Android;
  const hideNavPaths = ['/onboarding', '/welcome'];
  const isShareRoute = /^\/share\/[^/]+$/.test(location.pathname);
  const showNav = isAndroid && !isShareRoute && !hideNavPaths.includes(location.pathname);

  useEffect(() => {
    if (isShareRoute) return; // Public capabilities have their own password/scope authority.
    if (!window.Android) {
      const validWebPaths = /^\/(console|node|owner|editor|viewer|manager|contributor|admin)(\/|$)/.test(location.pathname);
      if (!validWebPaths) {
        navigate("/console", { replace: true });
      }
    } else {
      const hasSeenTutorial = localStorage.getItem("hasSeenTutorial");
      if (!hasSeenTutorial && !hideNavPaths.includes(location.pathname)) {
        navigate("/welcome", { replace: true });
      } else if (location.pathname === "/console") {
        navigate("/", { replace: true });
      }
    }
  }, [location, navigate, isShareRoute]);

  return (
    <div className="w-full h-full min-h-dvh bg-background text-foreground font-sans selection:bg-primary/30">
      <Toaster position="top-center" richColors theme="dark" />
      <Outlet />
      
      <AnimatePresence>
        {showNav && (
          <motion.div
            initial={{ opacity: 0, y: 50 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: 50 }}
          >
            <AndroidBottomNav />
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
}
