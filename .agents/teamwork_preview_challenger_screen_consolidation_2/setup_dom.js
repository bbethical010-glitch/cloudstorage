if (typeof window === "undefined") {
  const mockElement = {
    appendChild: () => {},
    setAttribute: () => {},
    style: {},
  };

  const mockLocation = {
    hash: "",
    pathname: "/",
    search: "",
    origin: "http://localhost:3000",
    hostname: "localhost",
    href: "http://localhost:3000/",
  };

  const mockHistory = {
    state: { idx: 0 },
    pushState: () => {},
    replaceState: () => {},
    go: () => {},
    back: () => {},
    forward: () => {},
    listen: () => {},
  };

  global.window = {
    location: mockLocation,
    history: mockHistory,
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => true,
  };

  global.document = {
    head: mockElement,
    documentElement: { classList: { add: () => {}, remove: () => {} } },
    defaultView: global.window,
    querySelector: () => null,
    querySelectorAll: () => [],
    getElementsByTagName: () => [mockElement],
    createElement: () => mockElement,
    createTextNode: () => mockElement,
    addEventListener: () => {},
    removeEventListener: () => {},
  };
}

if (typeof localStorage === "undefined") {
  const store = {};
  global.localStorage = {
    getItem: (key) => store[key] || null,
    setItem: (key, val) => { store[key] = val; },
    removeItem: (key) => { delete store[key]; },
    clear: () => { Object.keys(store).forEach(k => delete store[k]); },
  };
}

if (typeof sessionStorage === "undefined") {
  const store = {};
  global.sessionStorage = {
    getItem: (key) => store[key] || null,
    setItem: (key, val) => { store[key] = val; },
    removeItem: (key) => { delete store[key]; },
    clear: () => { Object.keys(store).forEach(k => delete store[k]); },
  };
}
