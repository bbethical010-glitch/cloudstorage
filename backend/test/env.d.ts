declare namespace Cloudflare {
  interface Env {
    CONTROL_DB: D1Database;
    TEST_MIGRATIONS: D1Migration[];
    RELAY_HMAC_SECRET: string;
    IP_HASH_SALT: string;
    FCM_SERVICE_ACCOUNT: string;
  }
}
