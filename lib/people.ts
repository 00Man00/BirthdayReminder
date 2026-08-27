import { and, asc, eq } from "drizzle-orm";
import { getDb } from "@/db";
import { people, type PersonRow } from "@/db/schema";
import {
  birthdayDisplayLabel,
  CALENDAR_LABELS,
  getBirthdayValidationErrors,
  localDateInTimezone,
  nextBirthdayOccurrence,
  normalizeReminderDays,
  relationshipDefaultReminderDays,
  type BirthdayDefinition,
  type CalendarType,
  type Feb29Policy,
  type LeapMonthPolicy,
  type LocalDate,
  type ShortMonthPolicy,
} from "@/lib/birthday";
import { ApiError } from "@/lib/http";

export type PersonValues = Omit<PersonRow, "id" | "userId" | "createdAt" | "updatedAt">;

export type PersonApi = {
  id: string;
  name: string;
  relationship: string;
  calendarType: CalendarType;
  month: number;
  day: number;
  birthYear: number | null;
  isLeapMonth: boolean;
  leapMonthPolicy: LeapMonthPolicy;
  shortMonthPolicy: ShortMonthPolicy;
  feb29Policy: Feb29Policy;
  reminderDays: number[];
  notes: string;
  active: boolean;
  calendarLabel: string;
  birthdayDisplay: string;
  nextBirthday: string;
  daysUntil: number;
  createdAt: string;
  updatedAt: string;
};

export function parsePersonPayload(
  payload: Record<string, unknown>,
  current?: PersonRow,
): PersonValues {
  const errors: string[] = [];

  const name = readRequiredText(payload, "name", current?.name, 100, "姓名", errors);
  const relationship = readRequiredText(
    payload,
    "relationship",
    current?.relationship ?? "朋友",
    100,
    "关系",
    errors,
  );
  const calendarType = readEnum(
    payload,
    "calendarType",
    ["solar", "lunar"] as const,
    current?.calendarType ?? "solar",
    "日历类型",
    errors,
  );
  const month = readInteger(payload, "month", current?.month, "月份", errors);
  const day = readInteger(payload, "day", current?.day, "日期", errors);
  const birthYear = readNullableInteger(
    payload,
    "birthYear",
    current?.birthYear ?? null,
    "出生年份",
    errors,
  );
  const isLeapMonth = readBoolean(
    payload,
    "isLeapMonth",
    current?.isLeapMonth ?? false,
    "闰月标记",
    errors,
  );
  const leapMonthPolicy = readEnum(
    payload,
    "leapMonthPolicy",
    [
      "leap_if_exists_else_regular",
      "regular_every_year",
      "same_leap_month_only",
    ] as const,
    current?.leapMonthPolicy ?? "leap_if_exists_else_regular",
    "闰月处理规则",
    errors,
  );
  const shortMonthPolicy = readEnum(
    payload,
    "shortMonthPolicy",
    ["last_day", "next_month_first", "skip_year"] as const,
    current?.shortMonthPolicy ?? "last_day",
    "小月处理规则",
    errors,
  );
  const feb29Policy = readEnum(
    payload,
    "feb29Policy",
    ["feb_28", "mar_01", "leap_years_only"] as const,
    current?.feb29Policy ?? "feb_28",
    "2 月 29 日处理规则",
    errors,
  );
  const notes = readOptionalText(payload, "notes", current?.notes ?? "", 2000, "备注", errors);
  const active = readBoolean(payload, "active", current?.active ?? true, "启用状态", errors);

  const fallbackReminderDays = current
    ? parseStoredReminderDays(current.reminderDays)
    : relationshipDefaultReminderDays(relationship);
  const reminderDays = readReminderDays(payload, fallbackReminderDays, errors);

  if (errors.length === 0) {
    const birthday: BirthdayDefinition = {
      calendarType,
      month,
      day,
      birthYear,
      isLeapMonth,
      leapMonthPolicy,
      shortMonthPolicy,
      feb29Policy,
    };
    errors.push(...getBirthdayValidationErrors(birthday));
  }

  if (errors.length > 0) {
    throw new ApiError(422, "VALIDATION_ERROR", "人物资料有误。", errors);
  }

  return {
    name,
    relationship,
    calendarType,
    month,
    day,
    birthYear,
    isLeapMonth,
    leapMonthPolicy,
    shortMonthPolicy,
    feb29Policy,
    reminderDays,
    notes,
    active,
  };
}

export async function listOwnedPeople(userId: string): Promise<PersonRow[]> {
  return getDb()
    .select()
    .from(people)
    .where(eq(people.userId, userId))
    .orderBy(asc(people.name), asc(people.createdAt));
}

export async function findOwnedPerson(
  userId: string,
  id: string,
): Promise<PersonRow | null> {
  const [row] = await getDb()
    .select()
    .from(people)
    .where(and(eq(people.userId, userId), eq(people.id, id)))
    .limit(1);
  return row ?? null;
}

export function serializePerson(
  row: PersonRow,
  today: LocalDate,
): PersonApi {
  const birthday = birthdayDefinitionFromRow(row);
  const next = nextBirthdayOccurrence(birthday, today);
  return {
    id: row.id,
    name: row.name,
    relationship: row.relationship,
    calendarType: row.calendarType,
    month: row.month,
    day: row.day,
    birthYear: row.birthYear,
    isLeapMonth: row.isLeapMonth,
    leapMonthPolicy: row.leapMonthPolicy,
    shortMonthPolicy: row.shortMonthPolicy,
    feb29Policy: row.feb29Policy,
    reminderDays: parseStoredReminderDays(row.reminderDays),
    notes: row.notes,
    active: row.active,
    calendarLabel: CALENDAR_LABELS[row.calendarType],
    birthdayDisplay: birthdayDisplayLabel(birthday),
    nextBirthday: next.dateString,
    daysUntil: next.daysUntil,
    createdAt: row.createdAt,
    updatedAt: row.updatedAt,
  };
}

export function serializePeople(
  rows: PersonRow[],
  today: LocalDate,
): PersonApi[] {
  return rows
    .map((row) => serializePerson(row, today))
    .sort((a, b) => a.daysUntil - b.daysUntil || a.name.localeCompare(b.name, "zh-CN"));
}

export function birthdayDefinitionFromRow(row: PersonRow): BirthdayDefinition {
  return {
    calendarType: row.calendarType,
    month: row.month,
    day: row.day,
    birthYear: row.birthYear,
    isLeapMonth: row.isLeapMonth,
    leapMonthPolicy: row.leapMonthPolicy,
    shortMonthPolicy: row.shortMonthPolicy,
    feb29Policy: row.feb29Policy,
  };
}

export function todayForTimezone(timezone: string, now = new Date()): LocalDate {
  const { year, month, day } = localDateInTimezone(now, timezone);
  return { year, month, day };
}

export function parseStoredReminderDays(value: unknown): number[] {
  if (typeof value === "string") {
    try {
      return normalizeReminderDays(JSON.parse(value));
    } catch {
      return [0];
    }
  }
  return normalizeReminderDays(value);
}

function readRequiredText(
  payload: Record<string, unknown>,
  key: string,
  fallback: string | undefined,
  maxLength: number,
  label: string,
  errors: string[],
): string {
  const value = Object.hasOwn(payload, key) ? payload[key] : fallback;
  if (typeof value !== "string") {
    errors.push(`${label}必须是文字`);
    return "";
  }
  const result = value.trim();
  if (!result || result.length > maxLength) {
    errors.push(`${label}应为 1 到 ${maxLength} 个字符`);
  }
  return result;
}

function readOptionalText(
  payload: Record<string, unknown>,
  key: string,
  fallback: string,
  maxLength: number,
  label: string,
  errors: string[],
): string {
  const value = Object.hasOwn(payload, key) ? payload[key] : fallback;
  if (typeof value !== "string") {
    errors.push(`${label}必须是文字`);
    return "";
  }
  const result = value.trim();
  if (result.length > maxLength) errors.push(`${label}不能超过 ${maxLength} 个字符`);
  return result;
}

function readInteger(
  payload: Record<string, unknown>,
  key: string,
  fallback: number | undefined,
  label: string,
  errors: string[],
): number {
  const value = Object.hasOwn(payload, key) ? payload[key] : fallback;
  const number = toNumber(value);
  if (!Number.isInteger(number)) {
    errors.push(`${label}必须是整数`);
    return 0;
  }
  return number;
}

function readNullableInteger(
  payload: Record<string, unknown>,
  key: string,
  fallback: number | null,
  label: string,
  errors: string[],
): number | null {
  const value = Object.hasOwn(payload, key) ? payload[key] : fallback;
  if (value === null || value === undefined || value === "") return null;
  const number = toNumber(value);
  if (!Number.isInteger(number)) {
    errors.push(`${label}必须是整数或留空`);
    return null;
  }
  return number;
}

function readBoolean(
  payload: Record<string, unknown>,
  key: string,
  fallback: boolean,
  label: string,
  errors: string[],
): boolean {
  const value = Object.hasOwn(payload, key) ? payload[key] : fallback;
  if (typeof value !== "boolean") {
    errors.push(`${label}必须是布尔值`);
    return fallback;
  }
  return value;
}

function readEnum<const T extends readonly string[]>(
  payload: Record<string, unknown>,
  key: string,
  allowed: T,
  fallback: T[number],
  label: string,
  errors: string[],
): T[number] {
  const value = Object.hasOwn(payload, key) ? payload[key] : fallback;
  if (typeof value !== "string" || !allowed.includes(value)) {
    errors.push(`${label}无效`);
    return fallback;
  }
  return value as T[number];
}

function readReminderDays(
  payload: Record<string, unknown>,
  fallback: number[],
  errors: string[],
): number[] {
  if (!Object.hasOwn(payload, "reminderDays")) return [...fallback];
  const value = payload.reminderDays;
  if (!Array.isArray(value) || value.length === 0) {
    errors.push("提醒天数必须是非空数组");
    return [...fallback];
  }
  const converted = value.map(toNumber);
  if (
    converted.some(
      (item) => !Number.isInteger(item) || item < 0 || item > 60,
    )
  ) {
    errors.push("提醒天数必须是 0 到 60 的整数");
    return [...fallback];
  }
  return normalizeReminderDays(converted, fallback);
}

function toNumber(value: unknown): number {
  if (typeof value === "number") return value;
  if (typeof value === "string" && value.trim() !== "") return Number(value);
  return Number.NaN;
}
