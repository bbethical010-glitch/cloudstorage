import { Outlet, useLocation, useNavigate } from "react-router";
import { useEffect } from "react";
import { Toaster } from "sonner";

export function Root() {
  const location = useLocation();
  const navigate = useNavigate();

  useEffect(() => {
    if (!window.Android) {
      const validWebPaths = /^\/(console|node|viewer|manager|contributor|admin)/.test(location.pathname);
      if (!validWebPaths) {
        navigate("/console", { replace: true });
      }
    } else {
      const hasSeenTutorial = localStorage.getItem("hasSeenTutorial");
      if (!hasSeenTutorial && location.pathname !== "/onboarding") {
        navigate("/onboarding", { replace: true });
      } else if (location.pathname === "/console") {
        navigate("/", { replace: true });
      }
    }
  }, [location, navigate]);

  return (
    <div className="w-full h-full min-h-dvh bg-[var(--surface-frost-white)] font-sans selection:bg-[#2563EB]/30">
      <Toaster position="top-center" richColors theme="dark" />
      <Outlet />
    </div>
  );
}
