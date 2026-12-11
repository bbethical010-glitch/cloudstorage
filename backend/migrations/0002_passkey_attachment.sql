-- Where a passkey lives, as reported by the browser at registration: 'platform' (this computer's
-- fingerprint / Windows Hello) or 'cross-platform' (a phone over QR, or a security key). Used only to
-- route the sign-in prompt; it is not a security decision.
ALTER TABLE admin_credentials ADD COLUMN attachment TEXT;
