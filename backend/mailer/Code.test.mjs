// Runs the Google script against stand-ins for Google's services.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const SECRET = 's'.repeat(40);
function script({ quota = 100, secret = SECRET, breaks = () => false } = {}) {
  const sent = []; const cache = new Map(); let left = quota;
  const context = {
    console: { error() {} },
    PropertiesService: { getScriptProperties: () => ({ getProperty: () => secret }) },
    LockService: { getScriptLock: () => ({ tryLock: () => true, releaseLock() {} }) },
    CacheService: { getScriptCache: () => ({ get: (k) => cache.get(k) ?? null, put: (k, v) => cache.set(k, v) }) },
    MailApp: { getRemainingDailyQuota: () => left, sendEmail: (m) => { if (breaks(m)) throw new Error(`Invalid email: ${m.to}`); left--; sent.push(m); } },
    ContentService: { MimeType: { JSON: 'json' }, createTextOutput: (text) => ({ text, setMimeType() { return this; } }) },
  };
  vm.createContext(context);
  vm.runInContext(readFileSync(new URL('./Code.gs', import.meta.url), 'utf8'), context);
  return { sent, post: (body) => JSON.parse(context.doPost({ postData: { contents: typeof body === 'string' ? body : JSON.stringify(body) } }).text) };
}
const mail = (key, to = `${key}@example.com`) => ({ key, to, subject: 'Your Enablit link', text: 'Hi', html: '<p>Hi</p>' });

test('sends once, even when the same request comes again', () => {
  const s = script();
  assert.deepEqual(s.post({ secret: SECRET, messages: [mail('a'), mail('b')] }), { ok: true, results: { a: 'sent', b: 'sent' } });
  assert.deepEqual(s.post({ secret: SECRET, messages: [mail('a')] }), { ok: true, results: { a: 'sent' } });
  assert.equal(s.sent.length, 2);
  assert.equal(s.sent[0].name, 'Enablit');
});
test('refuses strangers, a missing secret and nonsense', () => {
  const s = script();
  for (const body of [{ messages: [mail('a')] }, { secret: 'x', messages: [mail('a')] }, 'nonsense', 'null']) assert.equal(s.post(body).ok, false);
  const open = script({ secret: '' });
  assert.equal(open.post({ secret: '', messages: [mail('a')] }).ok, false);
  assert.equal(s.sent.length + open.sent.length, 0);
});
test('never writes to more than one address', () => {
  const s = script();
  assert.deepEqual(s.post({ secret: SECRET, messages: [mail('a', 'a@example.com,b@example.com'), mail('b', 'a@example.com\nb@example.com')] }).results, { a: 'refused', b: 'refused' });
  assert.equal(s.sent.length, 0);
});
test('stops at the limit of the day, and one bad address stops nobody else', () => {
  const s = script({ quota: 1 });
  assert.deepEqual(s.post({ secret: SECRET, messages: [mail('a'), mail('b')] }).results, { a: 'sent', b: 'quota' });
  assert.deepEqual(script({ breaks: (m) => m.to.startsWith('a') }).post({ secret: SECRET, messages: [mail('a'), mail('b')] }).results, { a: 'error', b: 'sent' });
});
