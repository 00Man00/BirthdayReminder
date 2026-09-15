import { requireChatGPTApiUser } from "@/app/chatgpt-auth";
import { getD1 } from "@/db";
import { ApiError, noStoreJson, readJsonObject, routeErrorResponse } from "@/lib/http";
import { parsePersonPayload } from "@/lib/people";
import {
  ensureUserSettings,
  serializeSettings,
  updateUserSettings,
  validateUserSettingsPayload,
} from "@/lib/users";

export const dynamic = "force-dynamic";
const SCHEMA_VERSION = 1;
const MAX_IMPORT_COUNT = 1_000;
const MAX_IMPORT_BYTES = 2 * 1024 * 1024;

export async function POST(request: Request): Promise<Response> {
  try {
    const user = requireChatGPTApiUser(request);
    await ensureUserSettings(user);
    const payload = await readJsonObject(request, MAX_IMPORT_BYTES);
    if (payload.schemaVersion !== SCHEMA_VERSION) {
      throw new ApiError(
        422,
        "UNSUPPORTED_SCHEMA_VERSION",
        `仅支持 schemaVersion ${SCHEMA_VERSION} 的备份文件。`,
      );
    }
    if (!Array.isArray(payload.people)) {
      throw new ApiError(422, "VALIDATION_ERROR", "备份文件缺少 people 数组。");
    }
    if (payload.people.length > MAX_IMPORT_COUNT) {
      throw new ApiError(
        422,
        "IMPORT_TOO_LARGE",
        `一次最多导入 ${MAX_IMPORT_COUNT} 人。`,
      );
    }

    const values = payload.people.map((item, index) => {
      if (!item || typeof item !== "object" || Array.isArray(item)) {
        throw new ApiError(
          422,
          "VALIDATION_ERROR",
          `第 ${index + 1} 条人物资料格式无效。`,
        );
      }
      try {
        // parsePersonPayload intentionally reads only supported fields. IDs and
        // owner fields from an untrusted backup are never used.
        return parsePersonPayload(item as Record<string, unknown>);
      } catch (error) {
        if (error instanceof ApiError) {
          throw new ApiError(
            422,
            "VALIDATION_ERROR",
            `第 ${index + 1} 条人物资料有误。`,
            error.details,
          );
        }
        throw error;
      }
    });

    const settingsPayload = asOptionalObject(payload.settings, "settings");
    if (settingsPayload) validateUserSettingsPayload(settingsPayload);

    if (values.length > 0) {
      const sql = `INSERT INTO people (
        id, user_id, name, relationship, calendar_type, month, day,
        birth_year, is_leap_month, leap_month_policy, short_month_policy,
        feb29_policy, reminder_days, notes, active, created_at, updated_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`;
      const now = new Date().toISOString();
      const statements = values.map((person) =>
        getD1()
          .prepare(sql)
          .bind(
            crypto.randomUUID(),
            user.userId,
            person.name,
            person.relationship,
            person.calendarType,
            person.month,
            person.day,
            person.birthYear,
            person.isLeapMonth ? 1 : 0,
            person.leapMonthPolicy,
            person.shortMonthPolicy,
            person.feb29Policy,
            JSON.stringify(person.reminderDays),
            person.notes,
            person.active ? 1 : 0,
            now,
            now,
          ),
      );
      await getD1().batch(statements);
    }

    const settings = settingsPayload
      ? await updateUserSettings(user, settingsPayload)
      : await ensureUserSettings(user);
    return noStoreJson({
      imported: values.length,
      importedCount: values.length,
      settings: serializeSettings(settings),
    });
  } catch (error) {
    return routeErrorResponse(error);
  }
}

function asOptionalObject(
  value: unknown,
  label: string,
): Record<string, unknown> | null {
  if (value === undefined || value === null) return null;
  if (typeof value !== "object" || Array.isArray(value)) {
    throw new ApiError(422, "VALIDATION_ERROR", `${label} 必须是对象。`);
  }
  return value as Record<string, unknown>;
}
