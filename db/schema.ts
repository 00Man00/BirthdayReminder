import { sql } from "drizzle-orm";
import {
  check,
  index,
  integer,
  sqliteTable,
  text,
  uniqueIndex,
} from "drizzle-orm/sqlite-core";

export const userSettings = sqliteTable(
  "user_settings",
  {
    userId: text("user_id").primaryKey(),
    email: text("email").notNull(),
    displayName: text("display_name").notNull(),
    timezone: text("timezone").notNull().default("Asia/Shanghai"),
    reminderHour: integer("reminder_hour").notNull().default(9),
    enabled: integer("enabled", { mode: "boolean" }).notNull().default(true),
    createdAt: text("created_at").notNull().default(sql`CURRENT_TIMESTAMP`),
    updatedAt: text("updated_at").notNull().default(sql`CURRENT_TIMESTAMP`),
  },
  (table) => [
    index("idx_user_settings_enabled").on(table.enabled),
    check(
      "user_settings_reminder_hour_check",
      sql`${table.reminderHour} >= 0 AND ${table.reminderHour} <= 23`,
    ),
  ],
);

export const people = sqliteTable(
  "people",
  {
    id: text("id").primaryKey(),
    userId: text("user_id")
      .notNull()
      .references(() => userSettings.userId, { onDelete: "cascade" }),
    name: text("name").notNull(),
    relationship: text("relationship").notNull(),
    calendarType: text("calendar_type", { enum: ["solar", "lunar"] })
      .notNull()
      .default("solar"),
    month: integer("month").notNull(),
    day: integer("day").notNull(),
    birthYear: integer("birth_year"),
    isLeapMonth: integer("is_leap_month", { mode: "boolean" })
      .notNull()
      .default(false),
    leapMonthPolicy: text("leap_month_policy", {
      enum: [
        "leap_if_exists_else_regular",
        "regular_every_year",
        "same_leap_month_only",
      ],
    })
      .notNull()
      .default("leap_if_exists_else_regular"),
    shortMonthPolicy: text("short_month_policy", {
      enum: ["last_day", "next_month_first", "skip_year"],
    })
      .notNull()
      .default("last_day"),
    feb29Policy: text("feb29_policy", {
      enum: ["feb_28", "mar_01", "leap_years_only"],
    })
      .notNull()
      .default("feb_28"),
    reminderDays: text("reminder_days", { mode: "json" })
      .$type<number[]>()
      .notNull()
      .default(sql`'[0]'`),
    notes: text("notes").notNull().default(""),
    active: integer("active", { mode: "boolean" }).notNull().default(true),
    createdAt: text("created_at").notNull().default(sql`CURRENT_TIMESTAMP`),
    updatedAt: text("updated_at").notNull().default(sql`CURRENT_TIMESTAMP`),
  },
  (table) => [
    index("idx_people_user_active").on(table.userId, table.active),
    index("idx_people_user_name").on(table.userId, table.name),
    check(
      "people_calendar_type_check",
      sql`${table.calendarType} IN ('solar', 'lunar')`,
    ),
    check("people_month_check", sql`${table.month} >= 1 AND ${table.month} <= 12`),
    check("people_day_check", sql`${table.day} >= 1 AND ${table.day} <= 31`),
    check(
      "people_leap_month_policy_check",
      sql`${table.leapMonthPolicy} IN ('leap_if_exists_else_regular', 'regular_every_year', 'same_leap_month_only')`,
    ),
    check(
      "people_short_month_policy_check",
      sql`${table.shortMonthPolicy} IN ('last_day', 'next_month_first', 'skip_year')`,
    ),
    check(
      "people_feb29_policy_check",
      sql`${table.feb29Policy} IN ('feb_28', 'mar_01', 'leap_years_only')`,
    ),
  ],
);

export const notificationLog = sqliteTable(
  "notification_log",
  {
    id: text("id").primaryKey(),
    userId: text("user_id")
      .notNull()
      .references(() => userSettings.userId, { onDelete: "cascade" }),
    personId: text("person_id")
      .notNull()
      .references(() => people.id, { onDelete: "cascade" }),
    occurrenceDate: text("occurrence_date").notNull(),
    leadDays: integer("lead_days").notNull(),
    channel: text("channel", { enum: ["email"] }).notNull().default("email"),
    status: text("status", {
      enum: ["pending", "processing", "sent", "failed"],
    })
      .notNull()
      .default("pending"),
    attempts: integer("attempts").notNull().default(0),
    providerMessageId: text("provider_message_id"),
    lastError: text("last_error"),
    createdAt: text("created_at").notNull().default(sql`CURRENT_TIMESTAMP`),
    updatedAt: text("updated_at").notNull().default(sql`CURRENT_TIMESTAMP`),
    sentAt: text("sent_at"),
  },
  (table) => [
    uniqueIndex("uniq_notification_occurrence_lead_channel").on(
      table.userId,
      table.personId,
      table.occurrenceDate,
      table.leadDays,
      table.channel,
    ),
    index("idx_notification_retry").on(
      table.status,
      table.attempts,
      table.updatedAt,
    ),
    index("idx_notification_user_created").on(table.userId, table.createdAt),
    check(
      "notification_status_check",
      sql`${table.status} IN ('pending', 'processing', 'sent', 'failed')`,
    ),
    check("notification_attempts_check", sql`${table.attempts} >= 0`),
    check("notification_lead_days_check", sql`${table.leadDays} >= 0`),
  ],
);

export const emailTestLog = sqliteTable("email_test_log", {
  userId: text("user_id")
    .primaryKey()
    .references(() => userSettings.userId, { onDelete: "cascade" }),
  lastSentAt: text("last_sent_at").notNull(),
});

export const appUsers = sqliteTable("app_users", {
  id: text("id").primaryKey(),
  phoneHash: text("phone_hash").notNull(),
  phoneLast4: text("phone_last4").notNull(),
  displayName: text("display_name").notNull(),
  createdAt: text("created_at").notNull().default(sql`CURRENT_TIMESTAMP`),
  updatedAt: text("updated_at").notNull().default(sql`CURRENT_TIMESTAMP`),
}, (table) => [uniqueIndex("uniq_app_users_phone_hash").on(table.phoneHash)]);

export const authSessions = sqliteTable("auth_sessions", {
  id: text("id").primaryKey(),
  userId: text("user_id").notNull().references(() => appUsers.id, { onDelete: "cascade" }),
  tokenHash: text("token_hash").notNull(),
  expiresAt: text("expires_at").notNull(),
  revokedAt: text("revoked_at"),
  createdAt: text("created_at").notNull().default(sql`CURRENT_TIMESTAMP`),
  lastSeenAt: text("last_seen_at"),
}, (table) => [
  uniqueIndex("uniq_auth_sessions_token_hash").on(table.tokenHash),
  index("idx_auth_sessions_user_expiry").on(table.userId, table.expiresAt),
]);

export const smsChallenges = sqliteTable("sms_challenges", {
  id: text("id").primaryKey(),
  phoneHash: text("phone_hash").notNull(),
  codeHash: text("code_hash").notNull(),
  expiresAt: text("expires_at").notNull(),
  consumedAt: text("consumed_at"),
  attempts: integer("attempts").notNull().default(0),
  createdAt: text("created_at").notNull().default(sql`CURRENT_TIMESTAMP`),
  sentAt: text("sent_at").notNull(),
}, (table) => [index("idx_sms_challenges_phone_created").on(table.phoneHash, table.createdAt)]);

export const authRateLimits = sqliteTable("auth_rate_limits", {
  key: text("key").primaryKey(),
  windowStart: text("window_start").notNull(),
  count: integer("count").notNull().default(0),
});

export type UserSettingsRow = typeof userSettings.$inferSelect;
export type PersonRow = typeof people.$inferSelect;
export type NotificationLogRow = typeof notificationLog.$inferSelect;
