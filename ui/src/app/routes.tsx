import { createHashRouter, Navigate, useRouteError } from "react-router";
import { Root } from "./components/Root";
import { AndroidDashboard } from "./components/android/AndroidDashboard";
import { AndroidSettings } from "./components/android/AndroidSettings";
import { AndroidBrowser } from "./components/android/AndroidBrowser";
import { AndroidOnboarding } from "./components/android/AndroidOnboarding";
import { WelcomeScreen } from "./components/android/WelcomeScreen";
import { WebConsole } from "./components/web/WebConsole";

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
      { path: "settings", Component: AndroidSettings },
      { path: "onboarding", Component: AndroidOnboarding },
      { path: "welcome", Component: WelcomeScreen },
      { path: "console", Component: WebConsole },
      { path: "console/:shareCode", Component: WebConsole },
      { path: "console/:shareCode/:subview", Component: WebConsole },
      { path: "owner/:shareCode", Component: WebConsole },
      { path: "owner/:shareCode/:subview", Component: WebConsole },
      { path: "editor/:shareCode", Component: WebConsole },
      { path: "editor/:shareCode/:subview", Component: WebConsole },
      { path: "viewer/:shareCode", Component: WebConsole },
      { path: "viewer/:shareCode/:subview", Component: WebConsole },
      { path: "manager/:shareCode", Component: WebConsole },
      { path: "manager/:shareCode/:subview", Component: WebConsole },
      { path: "node/:shareCode", Component: WebConsole },
      { path: "node/:shareCode/:subview", Component: WebConsole },
      { path: "share/:shareCode", Component: WebConsole },
      { path: "share/:shareCode/:subview", Component: WebConsole },
      { path: "*", element: <Navigate to="/" replace /> },
    ],
  },
]);
