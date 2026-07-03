import { createHashRouter, Navigate, useRouteError } from "react-router";
import { Root } from "./components/Root";
import { AndroidDashboard } from "./components/android/AndroidDashboard";
import { AndroidBrowser } from "./components/android/AndroidBrowser";
import { AndroidOnboarding } from "./components/android/AndroidOnboarding";
import { AndroidSettings } from "./components/android/AndroidSettings";
import { ShareLinkScreen } from "./components/android/ShareLinkScreen";
import { WebConsole } from "./components/web/WebConsole";
import { VaultScreen } from "./components/vault/VaultScreen";

function ErrorBoundary() {
  const error = useRouteError();
  console.error("Router Error:", error);
  return <Navigate to="/" replace />;
}

export const router = createHashRouter([
  {
    path: "/",
    Component: Root,
    errorElement: <ErrorBoundary />,
    children: [
      { index: true, Component: AndroidDashboard },
      { path: "browser", Component: AndroidBrowser },
      { path: "vault", Component: VaultScreen },
      { path: "onboarding", Component: AndroidOnboarding },
      { path: "settings", Component: AndroidSettings },
      { path: "share", Component: ShareLinkScreen },
      { path: "console", Component: WebConsole },
      { path: "console/:shareCode", Component: WebConsole },
      { path: "node/:shareCode", Component: WebConsole },
      { path: "admin/:shareCode", Component: WebConsole },
      { path: "owner/:shareCode", Component: WebConsole },
      { path: "OWNER/:shareCode", Component: WebConsole },
      { path: "editor/:shareCode", Component: WebConsole },
      { path: "EDITOR/:shareCode", Component: WebConsole },
      { path: "manager/:shareCode", Component: WebConsole },
      { path: "contributor/:shareCode", Component: WebConsole },
      { path: "viewer/:shareCode", Component: WebConsole },
      { path: "*", element: <Navigate to="/" replace /> },
    ],
  },
]);
