import { expect, test } from '@playwright/test';
import { lstatSync, readFileSync, realpathSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import ts from 'typescript';

const uiRoot = fileURLToPath(new URL('../../', import.meta.url));
const entry = 'src/mainV2.tsx';
const policies = [
  'fixture-list-substitution',
  'synthetic-session-auth',
  'random-share-url',
  'default-share-password',
  'timer-transfer-success',
] as const;
type Policy = typeof policies[number];
interface Finding { policy: Policy; file: string; line: number }
interface Source { file: string; text: string }

// Deliberately bounded to the active V2 surface. No repository-wide glob, config
// loading, legacy-source scan, or traversal of private/local workspaces occurs.
function isV2Runtime(file: string): boolean {
  const normalized = file.replaceAll('\\', '/');
  if (normalized.split('/').some(segment => segment.startsWith('.') ||
    /^(?:__agent__|__tests__|__fixtures__|tests?|fixtures?|secrets?|local|config)(?:\.tsx?)?$/i.test(segment))) return false;
  return normalized === entry || normalized === 'src/AppV2.tsx' ||
    /^src\/app-v2\/(?!.*(?:\.spec|\.test|\.fixture|\.local|\.config|\.d)\.[^/]+$).+\.tsx?$/.test(normalized);
}

function readRuntime(file: string): Source | undefined {
  if (!isV2Runtime(file)) return;
  const absolute = path.join(uiRoot, file);
  let stat;
  try { stat = lstatSync(absolute); }
  catch (error) {
    if ((error as NodeJS.ErrnoException).code === 'ENOENT') return;
    throw new Error(`Cannot inspect V2 source: ${file}`);
  }
  // Do not follow a symlink (including a symlinked parent) out to private data.
  if (!stat.isFile() || realpathSync(absolute) !== absolute || stat.size > 512 * 1024) {
    throw new Error(`V2 source must be a bounded regular file: ${file}`);
  }
  return { file, text: readFileSync(absolute, 'utf8') };
}

function runtimeImports(source: ts.SourceFile): string[] {
  const imports: string[] = [];
  const visit = (node: ts.Node) => {
    if (ts.isImportDeclaration(node) && ts.isStringLiteral(node.moduleSpecifier)) {
      const clause = node.importClause;
      const bindings = clause?.namedBindings;
      const typeOnly = clause?.isTypeOnly || (!clause?.name && bindings && ts.isNamedImports(bindings) &&
        bindings.elements.length > 0 && bindings.elements.every(element => element.isTypeOnly));
      if (!typeOnly) imports.push(node.moduleSpecifier.text);
    } else if (ts.isExportDeclaration(node) && !node.isTypeOnly && node.moduleSpecifier && ts.isStringLiteral(node.moduleSpecifier)) {
      imports.push(node.moduleSpecifier.text);
    } else if (ts.isCallExpression(node) && node.expression.kind === ts.SyntaxKind.ImportKeyword &&
        node.arguments[0] && ts.isStringLiteral(node.arguments[0])) {
      imports.push(node.arguments[0].text);
    }
    ts.forEachChild(node, visit);
  };
  visit(source);
  return imports;
}

function activeV2Sources(): Source[] {
  // Fail closed if the production HTML switches away from the audited entry.
  const html = readFileSync(path.join(uiRoot, 'index.html'), 'utf8');
  const entries = [...html.matchAll(/<script\b[^>]*\btype=["']module["'][^>]*\bsrc=["']([^"']+)["']/g)];
  expect(entries.length === 1 && entries[0][1] === '/src/mainV2.tsx',
    'Review the source-policy boundary when the production entry changes').toBe(true);
  const sources = new Map<string, Source>();
  const first = readRuntime(entry);
  if (!first) throw new Error(`Missing active V2 entry: ${entry}`);
  const pending = [first];
  while (pending.length) {
    const source = pending.pop()!;
    if (sources.has(source.file)) continue;
    sources.set(source.file, source);
    if (sources.size > 128) throw new Error('Review the bounded V2 source-policy module limit');
    const ast = ts.createSourceFile(source.file, source.text, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
    for (const specifier of runtimeImports(ast)) {
      if (!specifier.startsWith('.') && !specifier.startsWith('@/')) continue;
      const base = specifier.startsWith('@/') ? `src/${specifier.slice(2)}` : path.posix.join(path.posix.dirname(source.file), specifier);
      // Shared legacy libraries are outside this V2-only policy. Tests and
      // explicit fixtures are not read; importing them into runtime is an error.
      if (base.split('/').some(segment => /^(?:__agent__|__tests__|__fixtures__|tests?|fixtures?|secrets?|local|config)$/i.test(segment))) {
        throw new Error(`Non-runtime import in V2 source: ${source.file}`);
      }
      if (/\.(?:css|svg|png|jpg|woff2?)$/.test(base)) continue;
      const candidates = /\.tsx?$/.test(base) ? [base] : [`${base}.ts`, `${base}.tsx`, `${base}/index.ts`, `${base}/index.tsx`];
      if (!candidates.some(isV2Runtime)) continue;
      const dependency = candidates.map(readRuntime).find(Boolean);
      if (!dependency) throw new Error(`Unresolved V2 runtime import in: ${source.file}`);
      pending.push(dependency);
    }
  }
  expect([...sources.keys()], 'The audited console and public-share routes must remain reachable').toEqual(expect.arrayContaining([
    entry, 'src/AppV2.tsx', 'src/app-v2/pages/WebConsoleV2.tsx', 'src/app-v2/pages/ShareLandingPageV2.tsx',
    'src/app-v2/components/shared/ShareModalV2.tsx',
  ]));
  return [...sources.values()];
}

function analyze({ file, text }: Source): Finding[] {
  if (!isV2Runtime(file)) return [];
  const options: ts.CompilerOptions = { noLib: true, noResolve: true, jsx: ts.JsxEmit.Preserve };
  const absolute = path.join(uiRoot, file);
  const ast = ts.createSourceFile(absolute, text, ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
  // A single-file, in-memory checker resolves lexical bindings without loading
  // tsconfig, dependencies, local configuration or any other file from disk.
  const host = ts.createCompilerHost(options);
  host.getSourceFile = name => name === absolute ? ast : undefined;
  host.fileExists = name => name === absolute;
  host.readFile = name => name === absolute ? text : undefined;
  const checker = ts.createProgram([absolute], options, host).getTypeChecker();
  const findings = new Map<string, Finding>();
  const report = (policy: Policy, node: ts.Node) => {
    const line = ast.getLineAndCharacterOfPosition(node.getStart(ast)).line + 1;
    findings.set(`${policy}:${line}`, { policy, file, line });
  };
  const nameOf = (node: ts.Node): string => ts.isIdentifier(node) || ts.isStringLiteral(node) ? node.text :
    ts.isPropertyAccessExpression(node) ? node.name.text : '';
  const initializer = (node: ts.Identifier): ts.Expression | undefined => {
    const declaration = checker.getSymbolAtLocation(node)?.valueDeclaration;
    if (declaration && ts.isVariableDeclaration(declaration)) return declaration.initializer;
    if (declaration && ts.isBindingElement(declaration) && ts.isArrayBindingPattern(declaration.parent) &&
        declaration === declaration.parent.elements[0] && ts.isVariableDeclaration(declaration.parent.parent)) {
      const init = declaration.parent.parent.initializer;
      if (init && ts.isCallExpression(init) && nameOf(init.expression) === 'useState') return init.arguments[0];
    }
  };
  const some = (node: ts.Node, predicate: (child: ts.Node) => boolean, follow = false, seen = new Set<ts.Node>()): boolean => {
    if (seen.has(node)) return false;
    seen.add(node);
    if (predicate(node)) return true;
    if (follow && ts.isIdentifier(node)) {
      const init = initializer(node);
      if (init && some(init, predicate, follow, seen)) return true;
    }
    return ts.forEachChild(node, child => some(child, predicate, follow, seen)) || false;
  };
  const literal = (node: ts.Node | undefined, seen = new Set<ts.Node>()): string | undefined => {
    if (!node || seen.has(node)) return;
    seen.add(node);
    if (ts.isStringLiteral(node) || ts.isNoSubstitutionTemplateLiteral(node)) return node.text;
    if (ts.isIdentifier(node)) return literal(initializer(node), seen);
    if (ts.isParenthesizedExpression(node) || ts.isAsExpression(node) || ts.isSatisfiesExpression(node)) return literal(node.expression, seen);
    if (ts.isBinaryExpression(node) && node.operatorToken.kind === ts.SyntaxKind.PlusToken) {
      const left = literal(node.left, new Set(seen));
      const right = literal(node.right, new Set(seen));
      if (left !== undefined && right !== undefined) return left + right;
    }
  };
  const staticSuffix = (node: ts.Node): string | undefined => literal(node) ??
    (ts.isBinaryExpression(node) && node.operatorToken.kind === ts.SyntaxKind.PlusToken ? staticSuffix(node.right) : undefined);
  // Follow value-producing syntax and local aliases, not inputs to opaque API
  // calls. A timestamp in fetch(url) does not make response.token synthetic.
  const derivedFrom = (node: ts.Node, predicate: (child: ts.Node) => boolean, seen = new Set<ts.Node>()): boolean => {
    if (seen.has(node)) return false;
    seen.add(node);
    if (predicate(node)) return true;
    const derived = (child: ts.Node) => derivedFrom(child, predicate, seen);
    if (ts.isIdentifier(node)) { const init = initializer(node); return Boolean(init && derived(init)); }
    if (ts.isParenthesizedExpression(node) || ts.isAsExpression(node) || ts.isSatisfiesExpression(node) || ts.isNonNullExpression(node)) return derived(node.expression);
    if (ts.isBinaryExpression(node)) return derived(node.left) || derived(node.right);
    if (ts.isConditionalExpression(node)) return derived(node.whenTrue) || derived(node.whenFalse);
    if (ts.isTemplateExpression(node)) return node.templateSpans.some(span => derived(span.expression));
    if (ts.isPropertyAccessExpression(node)) return derived(node.expression);
    if (ts.isCallExpression(node)) {
      if (ts.isPropertyAccessExpression(node.expression) && /^(?:toString|slice|substring|concat|trim|replace|padStart|join)$/.test(node.expression.name.text)) {
        return derived(node.expression.expression) || node.arguments.some(derived);
      }
      if (/^(?:String|Number)$/.test(nameOf(node.expression))) return node.arguments.some(derived);
    }
    return false;
  };
  const property = (object: ts.ObjectLiteralExpression, key: string) => object.properties.find(
    (item): item is ts.PropertyAssignment => ts.isPropertyAssignment(item) && nameOf(item.name) === key,
  )?.initializer;
  const fixtureArray = (node: ts.Node) => ts.isArrayLiteralExpression(node) && node.elements.some(item =>
    ts.isObjectLiteralExpression(item) && Boolean(literal(property(item, 'name'))) &&
    literal(property(item, 'path')) !== undefined && property(item, 'isDirectory') !== undefined);
  const generated = (node: ts.Node) => ts.isCallExpression(node) && ts.isPropertyAccessExpression(node.expression) &&
    ((nameOf(node.expression.expression) === 'Math' && node.expression.name.text === 'random') ||
      (nameOf(node.expression.expression) === 'crypto' && /^(randomUUID|getRandomValues)$/.test(node.expression.name.text)));
  const clock = (node: ts.Node) => ts.isCallExpression(node) && ts.isPropertyAccessExpression(node.expression) &&
    nameOf(node.expression.expression) === 'Date' && node.expression.name.text === 'now';
  const bridge = (node: ts.Node) => ts.isPropertyAccessExpression(node) &&
    nameOf(node.expression) === 'window' && node.name.text === 'Android';
  const authState = /^(?:is)?(?:authenticated|authorized)$/i;
  const listSink = /^(?:setFiles|setFileList|setFileNodes|setFolderData|setListing|setItems|setEntries)$/;
  const passwordName = /^(?:(?:default|initial|new|share)[_]?)?(?:password|passkey|passphrase|shareSecret)(?:Input)?$/i;

  const visit = (node: ts.Node) => {
    if (ts.isCallExpression(node)) {
      const name = nameOf(node.expression);
      const value = node.arguments[0];
      if (value && (listSink.test(name) || name === 'useState') && some(value, fixtureArray, true)) {
        report('fixture-list-substitution', node);
      }
      if (name === 'setItem' && /^(?:node_session_token|cloud_storage_(?:android_)?token)$/.test(literal(value) || '')) {
        const token = node.arguments[1];
        if (token && (Boolean(literal(token)) || derivedFrom(token, child => generated(child) || clock(child)))) {
          report('synthetic-session-auth', node);
        }
      }
      const declaration = node.parent;
      if (name === 'useState' && value && ts.isVariableDeclaration(declaration) && ts.isArrayBindingPattern(declaration.name)) {
        const state = declaration.name.elements[0];
        if (state && ts.isBindingElement(state)) {
          if (authState.test(nameOf(state.name)) && some(value, bridge, true)) report('synthetic-session-auth', node);
          const defaultValue = ts.isArrowFunction(value) && !ts.isBlock(value.body) ? value.body : value;
          if (passwordName.test(nameOf(state.name)) && Boolean(literal(defaultValue))) report('default-share-password', node);
        }
      }
      if (/^set(?:Is)?(?:Authenticated|Authorized)$/.test(name)) {
        if (value && some(value, bridge, true)) report('synthetic-session-auth', node);
        for (let parent = node.parent; parent && !ts.isFunctionLike(parent); parent = parent.parent) {
          if (ts.isIfStatement(parent) && some(parent.expression, bridge)) report('synthetic-session-auth', node);
        }
      }
      if (/^set(?:Interval|Timeout)$/.test(name) && value) {
        let callback: ts.Node = value;
        if (ts.isIdentifier(value)) callback = initializer(value) || checker.getSymbolAtLocation(value)?.valueDeclaration || value;
        // A synchronous timer cannot prove transfer success. Polling/request
        // callbacks with an asynchronous boundary are left to behavior tests.
        const asyncWork = some(callback, child => ts.isAwaitExpression(child) || (ts.isCallExpression(child) &&
          ts.isPropertyAccessExpression(child.expression) && child.expression.name.text === 'then'));
        if (!asyncWork && some(callback, child => ts.isCallExpression(child) && /^set(?:Transfers|TransferItems|TransferStatus)$/.test(nameOf(child.expression)) &&
            child.arguments.some(argument => some(argument, item => (ts.isPropertyAssignment(item) &&
              /^(status|state)$/.test(nameOf(item.name)) && /^(completed|success)$/i.test(literal(item.initializer) || '')) ||
              (nameOf(child.expression) === 'setTransferStatus' && /^(completed|success)$/i.test(literal(item) || '')), true)))) {
          report('timer-transfer-success', node);
        }
      }
    }
    // Limit random taint to the capability immediately after /share/, not a
    // separate transfer ID or harmless cache-busting query parameter.
    if (ts.isTemplateExpression(node)) {
      let preceding = node.head.text;
      for (const span of node.templateSpans) {
        if (/\/share\/$/.test(preceding) && derivedFrom(span.expression, generated)) report('random-share-url', node);
        preceding = span.literal.text;
      }
    }
    if (ts.isBinaryExpression(node) && node.operatorToken.kind === ts.SyntaxKind.PlusToken &&
        /\/share\/$/.test(staticSuffix(node.left) || '') && derivedFrom(node.right, generated)) report('random-share-url', node);
    if (ts.isVariableDeclaration(node) && ts.isIdentifier(node.name) && passwordName.test(node.name.text) && Boolean(literal(node.initializer))) {
      report('default-share-password', node);
    }
    if (ts.isPropertyAssignment(node) && passwordName.test(nameOf(node.name)) && Boolean(literal(node.initializer))) report('default-share-password', node);
    if (ts.isJsxAttribute(node) && /^(value|defaultValue)$/.test(nameOf(node.name)) && node.initializer &&
        node.parent.properties.some(attribute => ts.isJsxAttribute(attribute) && nameOf(attribute.name) === 'type' &&
          attribute.initializer && ts.isStringLiteral(attribute.initializer) && attribute.initializer.text === 'password')) {
      const value = ts.isJsxExpression(node.initializer) ? node.initializer.expression : node.initializer;
      if (Boolean(literal(value))) report('default-share-password', node);
    }
    ts.forEachChild(node, visit);
  };
  visit(ast);
  return [...findings.values()];
}

test.describe('UI repair — active V2 source policy', () => {
  let findings: Finding[];
  test.beforeAll(() => { findings = activeV2Sources().flatMap(analyze); });
  for (const policy of policies) {
    test(`production has no ${policy}`, () => {
      // Never include matched source text, credentials, file contents or payloads
      // in assertion output. Locations and fixed policy IDs are sufficient.
      expect(findings.filter(finding => finding.policy === policy).map(finding =>
        `${finding.file}:${finding.line} [${finding.policy}]`), `Active V2 violates ${policy}`).toEqual([]);
    });
  }
});

test('active V2 has no fabricated device, transport or telemetry defaults', () => {
  const forbiddenDefaults = [
    '842910', 'ESC-2026', 'Pixel 7 Pro', 'P2P-8472', '14.2 MB/s', '18.4 MB/s', '42.8 MB/s',
    '89.6 GB Free', '128 GB Free', '400 MB/s', 'Direct P2P Link', 'Direct tunnel via local Wi-Fi active',
    'Wi-Fi Direct', 'Channel 44', 'Unlimited File Size', 'Air-Gap Local', 'No cloud mediators',
    'zero surveillance', 'Local P2P Loopback', 'Node Direct Protocol v2.4', 'LIVE SOCKET', 'Direct Wi-Fi Lane',
    'Cloud is Blazing', 'Relay Active', 'Socket #', 'Connected on local Wi-Fi', 'Secure, direct connection',
    'Directly connected to your device', 'TLS 1.3 End-to-End', 'HANDSHAKE ACTIVE',
  ];
  const violations = activeV2Sources().flatMap(source => forbiddenDefaults
    .filter(value => source.text.includes(value)).map(value => `${source.file} [${value}]`));
  expect(violations, 'Phase 1 forbids fabricated active-state defaults and claims').toEqual([]);
});

// Explicit, in-memory policy fixtures: no runtime files are modified for the
// negative demonstration, and these fixtures are never read by the runtime scan.
const example = 'src/app-v2/policy-example.tsx';
const cases: { policy: Policy; unsafe: string; safe: string }[] = [
  {
    policy: 'fixture-list-substitution',
    unsafe: `async function loadFiles() { const demo = [{ name: 'fixture.txt', path: '/fixture.txt', isDirectory: false }];
      try { setFiles(await api.listFiles()); } catch { setFiles(demo); } }`,
    safe: `async function loadFiles() { try { setFiles(await api.listFiles()); } catch { setFiles([]); setError('Unavailable'); } }`,
  },
  {
    policy: 'fixture-list-substitution',
    unsafe: `try { await api.listFiles(); } catch { setFolderData({ items: [{ name: 'fixture.txt', path: '/fixture.txt', isDirectory: false }] }); }`,
    safe: `try { setFolderData(await api.listFiles()); } catch { setFolderData(null); }`,
  },
  {
    policy: 'synthetic-session-auth',
    unsafe: `function connect() { const token = 'session-' + Date.now(); sessionStorage.setItem('node_session_token', token); setIsAuthenticated(true); }`,
    safe: `async function connect() { const response = await fetch('/api/auth/me?t=' + Date.now()); const data = await response.json();
      sessionStorage.setItem('node_session_token', data.token); const seenAt = Date.now(); }`,
  },
  {
    policy: 'synthetic-session-auth',
    unsafe: `const [isAuthenticated] = useState(() => Boolean(sessionStorage.getItem('node_session_token') || window.Android));`,
    safe: `const [isAuthenticated] = useState(false); const bridgeAvailable = Boolean(window.Android);`,
  },
  {
    policy: 'random-share-url',
    unsafe: 'function createShare() { const token = Math.random().toString(36).slice(2); return `${location.origin}/#/share/${token}?nodeId=${nodeId}`; }',
    safe: 'function showShare(data) { const transferId = Date.now() + Math.random(); return `${location.origin}/#/share/${data.token}?nodeId=${nodeId}&nonce=${Math.random()}`; }',
  },
  {
    policy: 'random-share-url',
    unsafe: `function createShare() { const token = crypto.randomUUID(); return location.origin + '/#/share/' + token; }`,
    safe: `function showShare(data) { const token = data.token; return location.origin + '/#/share/' + token; }`,
  },
  {
    policy: 'default-share-password',
    unsafe: `const [passkey, setPasskey] = useState('synthetic-fixture-password');`,
    safe: `const [passkey, setPasskey] = useState(''); const [password] = useState(() => userInput.get('password') || ''); const label = 'Share password';`,
  },
  {
    policy: 'default-share-password',
    unsafe: `const field = <input type="password" defaultValue="synthetic-fixture-password" />;`,
    safe: `const field = <input type="password" placeholder="Enter a password" value={userInput} />;`,
  },
  {
    policy: 'timer-transfer-success',
    unsafe: `const tick = () => { progress += 30; if (progress >= 100) setTransfers(prev => prev.map(t => ({ ...t, status: 'completed', progress: 100 }))); }; setInterval(tick, 300);`,
    safe: `setInterval(() => refreshQueue(), 1000); setTimeout(() => URL.revokeObjectURL(objectUrl), 1000);
      setTimeout(() => setCopied(false), 2000); const id = Date.now() + Math.random();`,
  },
  {
    policy: 'timer-transfer-success',
    unsafe: `setTimeout(() => setTransferStatus('completed'), 300);`,
    safe: `setInterval(async () => { const result = await api.transferStatus(); if (result.verified) setTransferStatus('completed'); }, 1000);`,
  },
];

test.describe('UI repair — source-policy boundary demonstrations', () => {
  cases.forEach(({ policy, unsafe, safe }, index) => {
    test(`${policy} detects causal regression and allows legitimate source (${index + 1})`, () => {
      expect(analyze({ file: example, text: unsafe }).map(finding => finding.policy)).toContain(policy);
      expect(analyze({ file: example, text: safe })).toEqual([]);
    });
  });
  test('fixtures, legacy surfaces and private/local paths are outside the scan', () => {
    for (const file of [
      'tests/relay-auth/ui-repair-fixture.tsx', 'src/app/components/web/WebConsole.tsx',
      '__agent__/private.ts', 'src/app-v2/__agent__/private.ts', 'src/app-v2/local/settings.ts',
      'src/app-v2/secrets/token.ts', 'src/app-v2/settings.local.ts', 'src/app-v2/example.spec.ts',
      'src/app-v2/secrets.ts', 'src/app-v2/config.ts', 'src/app-v2/.env.ts',
      '../secrets.ts',
    ]) expect(analyze({ file, text: cases.map(item => item.unsafe).join('\n') })).toEqual([]);
  });
});
