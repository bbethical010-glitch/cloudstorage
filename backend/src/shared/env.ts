export interface SharedEnv {
  CONTROL_DB: D1Database;
  /** Secret. Salt for hashing client IPs (rate limits, audit). */
  IP_HASH_SALT?: string;
}

export interface AdminEnv extends SharedEnv {
  ASSETS: Fetcher;
  VERSION?: WorkerVersionMetadata;
  RP_ID: string;
  RP_ORIGIN: string;
  RELAY_BASE_URL: string;
  API_BASE_URL: string;
  /** Service binding to the control API Worker. Workers can't reliably fetch another Worker's workers.dev URL. */
  CONTROL_API?: Fetcher;
  GITHUB_REPO: string;
  ACCESS_REQUIRED: string;
  ACCESS_TEAM_DOMAIN: string;
  ACCESS_AUD: string;
  /** Secret. One-time token that allows enrolling the first passkey. */
  ADMIN_SETUP_TOKEN?: string;
  /** Secret, optional. Read-only GitHub token for CI/PR/release data. */
  GITHUB_TOKEN?: string;
  /** Secret, optional. FCM service account JSON (only the FCM role) for push notifications. */
  FCM_SERVICE_ACCOUNT?: string;
  /** Secret, optional. Google service account JSON that may read this app's releases in Play Console. Off without it. */
  PLAY_SERVICE_ACCOUNT?: string;
  /** The app's package name on Google Play. */
  PLAY_PACKAGE_NAME: string;
  /** Secret, optional. Render API key + service ID for deploy history. */
  RENDER_API_KEY?: string;
  RENDER_SERVICE_ID?: string;
  /** Secrets, optional. The Google script that sends sign-up emails (mailer/Code.gs), and what it knows us by. */
  SIGNUP_MAILER_URL?: string;
  SIGNUP_MAILER_SECRET?: string;
}

export interface ApiEnv extends SharedEnv {
  /** Secret. Shared with the relay for server-to-server HMAC. */
  RELAY_HMAC_SECRET?: string;
  /** Secret. Cloudflare Turnstile, the robot check on the website's sign-up page. Without it sign-ups are refused. */
  TURNSTILE_SECRET?: string;
}
