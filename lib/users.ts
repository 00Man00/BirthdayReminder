import { eq } from "drizzle-orm";
import type { AppUser } from "@/app/auth/session";
import { ensureDatabase, getDb } from "@/db";
import { userSettings, type UserSettingsRow } from "@/db/schema";
import { ApiError } from "@/lib/http";
import { isValidTimezone } from "@/lib/birthday";
import { normalizeNotificationEmail } from "@/lib/notification-email";

export type SettingsApi = {
  email: string;
  displayName: string;
  timezone: string;
  reminderHour: number;
  enabled: boolean;
  createdAt: string;
  updatedAt: string;
};

export async function ensureUserSettings(
  user: Pick<AppUser, "userId" | "displayName" | "email">,
): Promise<UserSettingsRow> {
  await ensureDatabase();
  const db = getDb();
  const now = new Date().toISOString();
  await db
    .insert(userSettings)
    .values({
      userId: user.userId,
      email: user.email,
      displayName: user.displayName,
      timezone: "Asia/Shanghai",
      reminderHour: 9,
      enabled: Boolean(user.email),
      createdAt: now,
      updatedAt: now,
    })
    .onConflictDoNothing({
      target: userSettings.userId,
    });

  const [row] = await db
    .select()
    .from(userSettings)
    .where(eq(userSettings.userId, user.userId))
    .limit(1);
  if (!row) throw new Error("User settings could not be initialized");
  return row;
}

export function serializeSettings(row: UserSettingsRow): SettingsApi {
  return {
    email: row.email,
    displayName: row.displayName,
    timezone: row.timezone,
    reminderHour: row.reminderHour,
    enabled: row.enabled,
    createdAt: row.createdAt,
    updatedAt: row.updatedAt,
  };
}

export async function updateUserSettings(
  user: Pick<AppUser, "userId" | "displayName" | "email">,
  payload: Record<string, unknown>,
): Promise<UserSettingsRow> {
  const current = await ensureUserSettings(user);
  const updates = validateUserSettingsPayload(payload);
  if (Object.keys(updates).length === 0) return current;

  updates.updatedAt = new Date().toISOString();
  const db = getDb();
  const [row] = await db
    .update(userSettings)
    .set(updates)
    .where(eq(userSettings.userId, user.userId))
    .returning();
  if (!row) throw new Error("User settings update failed");
  return row;
}

export function validateUserSettingsPayload(
  payload: Record<string, unknown>,
): Partial<{
    email: string;
    displayName: string;
    timezone: string;
    reminderHour: number;
    enabled: boolean;
    updatedAt: string;
  }> {
  const updates: Partial<{
    email: string;
    displayName: string;
    timezone: string;
    reminderHour: number;
    enabled: boolean;
    updatedAt: string;
  }> = {};
  const errors: string[] = [];

  if (Object.hasOwn(payload, "email")) {
    const email = normalizeNotificationEmail(payload.email);
    if (!email) {
      errors.push("接收邮箱格式无效");
    } else {
      updates.email = email;
    }
  }

  if (Object.hasOwn(payload, "displayName")) {
    if (typeof payload.displayName !== "string") {
      errors.push("显示名称必须是文字");
    } else {
      const displayName = payload.displayName.trim();
      if (!displayName || displayName.length > 100) {
        errors.push("显示名称应为 1 到 100 个字符");
      } else {
        updates.displayName = displayName;
      }
    }
  }

  if (Object.hasOwn(payload, "timezone")) {
    if (typeof payload.timezone !== "string" || !isValidTimezone(payload.timezone)) {
      errors.push("时区无效，请使用 Asia/Shanghai 这类 IANA 时区名称");
    } else {
      updates.timezone = payload.timezone;
    }
  }

  if (Object.hasOwn(payload, "reminderHour")) {
    const reminderHour = toInteger(payload.reminderHour);
    if (reminderHour === null || reminderHour < 0 || reminderHour > 23) {
      errors.push("提醒小时必须是 0 到 23 的整数");
    } else {
      updates.reminderHour = reminderHour;
    }
  }

  if (Object.hasOwn(payload, "enabled")) {
    if (typeof payload.enabled !== "boolean") {
      errors.push("提醒开关必须是布尔值");
    } else {
      updates.enabled = payload.enabled;
    }
  }

  if (errors.length > 0) {
    throw new ApiError(422, "VALIDATION_ERROR", "设置内容有误。", errors);
  }
  return updates;
}

function toInteger(value: unknown): number | null {
  const number =
    typeof value === "number"
      ? value
      : typeof value === "string" && value.trim() !== ""
        ? Number(value)
        : Number.NaN;
  return Number.isInteger(number) ? number : null;
}
