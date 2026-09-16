import { env } from "cloudflare:workers";
import { drizzle } from "drizzle-orm/d1";
import * as schema from "./schema";

type RuntimeEnv = {
  DB?: D1Database;
  RESEND_API_KEY?: string;
  RESEND_FROM_EMAIL?: string;
  CRON_SECRET?: string;
  EMAIL_MODE?: string;
  SESSION_SECRET?: string;
  PHONE_HASH_PEPPER?: string;
  ALLOWED_PHONE_NUMBERS?: string;
  ALIYUN_ACCESS_KEY_ID?: string;
  ALIYUN_ACCESS_KEY_SECRET?: string;
  ALIYUN_SMS_SIGN_NAME?: string;
  ALIYUN_SMS_TEMPLATE_CODE?: string;
  SMS_MODE?: string;
  SMS_DEV_CODE?: string;
};

let initializedDatabase: D1Database | null = null;
let initialization: Promise<void> | null = null;

export function getRuntimeEnv(): RuntimeEnv {
  return env as unknown as RuntimeEnv;
}

export function getD1(): D1Database {
  const binding = getRuntimeEnv().DB;
  if (!binding) {
    throw new Error(
      "Cloudflare D1 binding `DB` is unavailable. Set the `d1` field in .openai/hosting.json to `DB` or let your control plane inject the real binding values before using the database."
    );
  }

  return binding;
}

export function getDb() {
  return drizzle(getD1(), { schema });
}

/**
 * The hosted platform applies migrations during deployment. This idempotent
 * bootstrap also makes a fresh local D1 preview usable without a separate
 * manual migration command.
 */
export async function ensureDatabase(): Promise<void> {
  const binding = getD1();
  if (binding === initializedDatabase && initialization) {
    return initialization;
  }

  initializedDatabase = binding;
  initialization = initialize(binding).catch((error) => {
    initializedDatabase = null;
    initialization = null;
    throw error;
  });
  return initialization;
}

async function initialize(binding: D1Database): Promise<void> {
  const statements = RUNTIME_SCHEMA_SQL.map((statement) =>
    binding.prepare(statement),
  );
  await binding.batch(statements);
  await binding.prepare("PRAGMA optimize").run();
}

const RUNTIME_SCHEMA_SQL = [
  `CREATE TABLE IF NOT EXISTS user_settings (
    user_id TEXT PRIMARY KEY NOT NULL,
    email TEXT NOT NULL,
    display_name TEXT NOT NULL,
    timezone TEXT DEFAULT 'Asia/Shanghai' NOT NULL,
    reminder_hour INTEGER DEFAULT 9 NOT NULL,
    enabled INTEGER DEFAULT 1 NOT NULL,
    created_at TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT user_settings_reminder_hour_check CHECK (reminder_hour >= 0 AND reminder_hour <= 23)
  )`,
  `CREATE INDEX IF NOT EXISTS idx_user_settings_enabled ON user_settings (enabled)`,
  `CREATE TABLE IF NOT EXISTS people (
    id TEXT PRIMARY KEY NOT NULL,
    user_id TEXT NOT NULL,
    name TEXT NOT NULL,
    relationship TEXT NOT NULL,
    calendar_type TEXT DEFAULT 'solar' NOT NULL,
    month INTEGER NOT NULL,
    day INTEGER NOT NULL,
    birth_year INTEGER,
    is_leap_month INTEGER DEFAULT 0 NOT NULL,
    leap_month_policy TEXT DEFAULT 'leap_if_exists_else_regular' NOT NULL,
    short_month_policy TEXT DEFAULT 'last_day' NOT NULL,
    feb29_policy TEXT DEFAULT 'feb_28' NOT NULL,
    reminder_days TEXT DEFAULT '[0]' NOT NULL,
    notes TEXT DEFAULT '' NOT NULL,
    active INTEGER DEFAULT 1 NOT NULL,
    created_at TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL,
    FOREIGN KEY (user_id) REFERENCES user_settings(user_id) ON DELETE CASCADE,
    CONSTRAINT people_calendar_type_check CHECK (calendar_type IN ('solar', 'lunar')),
    CONSTRAINT people_month_check CHECK (month >= 1 AND month <= 12),
    CONSTRAINT people_day_check CHECK (day >= 1 AND day <= 31),
    CONSTRAINT people_leap_month_policy_check CHECK (leap_month_policy IN ('leap_if_exists_else_regular', 'regular_every_year', 'same_leap_month_only')),
    CONSTRAINT people_short_month_policy_check CHECK (short_month_policy IN ('last_day', 'next_month_first', 'skip_year')),
    CONSTRAINT people_feb29_policy_check CHECK (feb29_policy IN ('feb_28', 'mar_01', 'leap_years_only'))
  )`,
  `CREATE INDEX IF NOT EXISTS idx_people_user_active ON people (user_id, active)`,
  `CREATE INDEX IF NOT EXISTS idx_people_user_name ON people (user_id, name)`,
  `CREATE TABLE IF NOT EXISTS notification_log (
    id TEXT PRIMARY KEY NOT NULL,
    user_id TEXT NOT NULL,
    person_id TEXT NOT NULL,
    occurrence_date TEXT NOT NULL,
    lead_days INTEGER NOT NULL,
    channel TEXT DEFAULT 'email' NOT NULL,
    status TEXT DEFAULT 'pending' NOT NULL,
    attempts INTEGER DEFAULT 0 NOT NULL,
    provider_message_id TEXT,
    last_error TEXT,
    created_at TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL,
    sent_at TEXT,
    FOREIGN KEY (user_id) REFERENCES user_settings(user_id) ON DELETE CASCADE,
    FOREIGN KEY (person_id) REFERENCES people(id) ON DELETE CASCADE,
    CONSTRAINT notification_status_check CHECK (status IN ('pending', 'processing', 'sent', 'failed')),
    CONSTRAINT notification_attempts_check CHECK (attempts >= 0),
    CONSTRAINT notification_lead_days_check CHECK (lead_days >= 0)
  )`,
  `CREATE UNIQUE INDEX IF NOT EXISTS uniq_notification_occurrence_lead_channel ON notification_log (user_id, person_id, occurrence_date, lead_days, channel)`,
  `CREATE INDEX IF NOT EXISTS idx_notification_retry ON notification_log (status, attempts, updated_at)`,
  `CREATE INDEX IF NOT EXISTS idx_notification_user_created ON notification_log (user_id, created_at)`,
  `CREATE TABLE IF NOT EXISTS app_users (
    id TEXT PRIMARY KEY NOT NULL,
    phone_hash TEXT NOT NULL,
    phone_last4 TEXT NOT NULL,
    display_name TEXT NOT NULL,
    created_at TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL
  )`,
  `CREATE UNIQUE INDEX IF NOT EXISTS uniq_app_users_phone_hash ON app_users (phone_hash)`,
  `CREATE TABLE IF NOT EXISTS auth_sessions (
    id TEXT PRIMARY KEY NOT NULL,
    user_id TEXT NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    token_hash TEXT NOT NULL,
    expires_at TEXT NOT NULL,
    revoked_at TEXT,
    created_at TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL,
    last_seen_at TEXT
  )`,
  `CREATE UNIQUE INDEX IF NOT EXISTS uniq_auth_sessions_token_hash ON auth_sessions (token_hash)`,
  `CREATE INDEX IF NOT EXISTS idx_auth_sessions_user_expiry ON auth_sessions (user_id, expires_at)`,
  `CREATE TABLE IF NOT EXISTS sms_challenges (
    id TEXT PRIMARY KEY NOT NULL,
    phone_hash TEXT NOT NULL,
    code_hash TEXT NOT NULL,
    expires_at TEXT NOT NULL,
    consumed_at TEXT,
    attempts INTEGER DEFAULT 0 NOT NULL,
    created_at TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL,
    sent_at TEXT NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_sms_challenges_phone_created ON sms_challenges (phone_hash, created_at)`,
  `CREATE TABLE IF NOT EXISTS auth_rate_limits (
    key TEXT PRIMARY KEY NOT NULL,
    window_start TEXT NOT NULL,
    count INTEGER DEFAULT 0 NOT NULL
  )`,
] as const;
