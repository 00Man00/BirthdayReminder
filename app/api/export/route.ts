import { requireChatGPTApiUser } from "@/app/chatgpt-auth";
import { routeErrorResponse } from "@/lib/http";
import { listOwnedPeople, parseStoredReminderDays } from "@/lib/people";
import { ensureUserSettings, serializeSettings } from "@/lib/users";

export const dynamic = "force-dynamic";
const SCHEMA_VERSION = 1;

export async function GET(request: Request): Promise<Response> {
  try {
    const user = requireChatGPTApiUser(request);
    const settings = await ensureUserSettings(user);
    const rows = await listOwnedPeople(user.userId);
    const people = rows.map((row) => ({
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
      createdAt: row.createdAt,
      updatedAt: row.updatedAt,
    }));
    const url = new URL(request.url);
    if (url.searchParams.get("format") === "csv") {
      return csvResponse(people);
    }

    const backup = {
      schemaVersion: SCHEMA_VERSION,
      exportedAt: new Date().toISOString(),
      app: "念念",
      settings: serializeSettings(settings),
      people,
    };
    return new Response(JSON.stringify(backup, null, 2), {
      headers: {
        "Cache-Control": "no-store",
        "Content-Type": "application/json; charset=utf-8",
        "Content-Disposition": `attachment; filename="birthday-reminder-${dateStamp()}.json"`,
      },
    });
  } catch (error) {
    return routeErrorResponse(error);
  }
}

function csvResponse(people: Array<Record<string, unknown>>): Response {
  const fields = [
    "name",
    "relationship",
    "calendarType",
    "month",
    "day",
    "birthYear",
    "isLeapMonth",
    "leapMonthPolicy",
    "shortMonthPolicy",
    "feb29Policy",
    "reminderDays",
    "notes",
    "active",
  ];
  const rows = [
    fields.join(","),
    ...people.map((person) =>
      fields
        .map((field) => {
          const value = person[field];
          return csvCell(
            Array.isArray(value) ? value.join("|") : value == null ? "" : String(value),
          );
        })
        .join(","),
    ),
  ];
  return new Response(`\uFEFF${rows.join("\r\n")}`, {
    headers: {
      "Cache-Control": "no-store",
      "Content-Type": "text/csv; charset=utf-8",
      "Content-Disposition": `attachment; filename="birthday-reminder-${dateStamp()}.csv"`,
    },
  });
}

function csvCell(value: string): string {
  return `"${value.replaceAll('"', '""')}"`;
}

function dateStamp(): string {
  return new Date().toISOString().slice(0, 10);
}
