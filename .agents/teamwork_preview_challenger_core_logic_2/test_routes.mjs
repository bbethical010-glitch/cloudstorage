import { createMemoryRouter } from '../../ui/node_modules/react-router/dist/development/index.mjs';

const routes = [
  {
    path: "/",
    children: [
      { index: true, id: "dashboard" },
      { path: "browser", id: "browser" },
      { path: "vault", id: "vault" },
      { path: "onboarding", id: "onboarding" },
      { path: "settings", id: "settings" },
      { path: "share", id: "share" },
      { path: "console", id: "console" },
      { path: "console/:shareCode", id: "console-code" },
      { path: "node/:shareCode", id: "node-code" },
      { path: "admin/:shareCode", id: "admin-code" },
      { path: "owner/:shareCode", id: "owner-code" },
      { path: "OWNER/:shareCode", id: "OWNER-code" },
      { path: "editor/:shareCode", id: "editor-code" },
      { path: "EDITOR/:shareCode", id: "EDITOR-code" },
      { path: "manager/:shareCode", id: "manager-code" },
      { path: "contributor/:shareCode", id: "contributor-code" },
      { path: "viewer/:shareCode", id: "viewer-code" },
      { path: "*", id: "wildcard-redirect" },
    ],
  },
];

const testPaths = [
  "/share",
  "/share/abc12345",
  "/share/code/abc12345",
  "/v/abc12345",
  "/join/abc12345",
];

console.log("--- ADVANCED ROUTE MATCHING TEST ---");
for (const path of testPaths) {
  const memRouter = createMemoryRouter(routes, { initialEntries: [path] });
  const matches = memRouter.state.matches;
  const leafMatch = matches[matches.length - 1];
  console.log(`Path: ${path.padEnd(25)} -> Matched Route ID: ${leafMatch?.route?.id}`);
}
