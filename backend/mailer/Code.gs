/**
 * Sends the emails for the website's sign-up page (/get/) from Enablit's own Gmail. Lives at script.google.com in that
 * account; this is its source. Set-up: docs/production/SIGNUP_SETUP.md. The secret is only in Script properties.
 *
 * The control service posts { secret, messages: [{ key, to, subject, text, html }] } and gets { ok, results: { key: … } }:
 * 'sent', 'quota' (today's limit is reached), 'refused' (no such address can exist) or 'error'.
 */
const REMEMBER_SECONDS = 21600; // The longest the cache allows.
const ONE_ADDRESS = /^[^\s,;<>"]+@[^\s,;<>"]+\.[^\s,;<>"]+$/;

function doPost(e) {
  try {
    const secret = PropertiesService.getScriptProperties().getProperty('MAILER_SECRET') || '';
    const body = JSON.parse(e.postData.contents);
    if (secret.length < 32 || body.secret !== secret) return answer({ ok: false, error: 'not_allowed' });
    // One request at a time, so that a repeated one sees what the first has sent.
    const lock = LockService.getScriptLock();
    if (!lock.tryLock(20000)) return answer({ ok: false, error: 'busy' });
    try {
      return answer({ ok: true, results: send(body.messages) });
    } finally {
      lock.releaseLock();
    }
  } catch (error) {
    console.error(error && error.name); // Never the message: it can hold an address.
    return answer({ ok: false, error: 'failed' });
  }
}

function send(messages) {
  const cache = CacheService.getScriptCache();
  const results = {};
  let left = MailApp.getRemainingDailyQuota();
  messages.slice(0, 20).forEach(function (m) {
    if (cache.get(m.key)) { results[m.key] = 'sent'; return; }
    if (!ONE_ADDRESS.test(m.to)) { results[m.key] = 'refused'; return; }
    if (left < 1) { results[m.key] = 'quota'; return; }
    try {
      MailApp.sendEmail({ to: m.to, subject: m.subject, body: m.text, htmlBody: m.html, name: 'Enablit' });
      left--;
      cache.put(m.key, '1', REMEMBER_SECONDS);
      results[m.key] = 'sent';
    } catch (error) {
      console.error(error && error.name);
      results[m.key] = MailApp.getRemainingDailyQuota() < 1 ? 'quota' : 'error';
    }
  });
  return results;
}

function answer(value) {
  return ContentService.createTextOutput(JSON.stringify(value)).setMimeType(ContentService.MimeType.JSON);
}

/** Run once by hand in the editor: Google asks for permission to send, and you get a test email. */
function tryIt() {
  MailApp.sendEmail({ to: Session.getEffectiveUser().getEmail(), subject: 'Enablit mailer works', body: 'You can send ' + MailApp.getRemainingDailyQuota() + ' more emails today.', name: 'Enablit' });
}
