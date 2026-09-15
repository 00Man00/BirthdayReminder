import { and, eq } from "drizzle-orm";
import { ensureDatabase, getD1, getDb } from "@/db";
import { notificationLog, people, userSettings, type PersonRow } from "@/db/schema";
import {
  addDays,
  birthdayDisplayLabel,
  daysBetween,
  localDateInTimezone,
  nextBirthdayOccurrence,
  parseLocalDate,
  type LocalDate,
} from "@/lib/birthday";
import { sendBirthdayEmail } from "@/lib/email";
import { birthdayDefinitionFromRow, parseStoredReminderDays } from "@/lib/people";
import {
  dueReminderDays,
  notificationIdempotencyKey,
} from "@/lib/reminder-logic";

export {
  constantTimeEqual,
  dueReminderDays,
  notificationIdempotencyKey,
} from "@/lib/reminder-logic";

const MAX_ATTEMPTS = 3;
const MAX_CATCH_UP_DAYS = 1;
const PROCESSING_STALE_MS = 30 * 60 * 1000;

export type ReminderScanResult = {
  usersScanned: number;
  peopleScanned: number;
  remindersDue: number;
  sent: number;
  failed: number;
  skipped: number;
};

export async function runReminderScan(
  instant = new Date(),
  options: { ignoreReminderHour?: boolean; forcedDate?: string } = {},
): Promise<ReminderScanResult> {
  await ensureDatabase();
  const result: ReminderScanResult = {
    usersScanned: 0,
    peopleScanned: 0,
    remindersDue: 0,
    sent: 0,
    failed: 0,
    skipped: 0,
  };

  const enabledUsers = await getDb()
    .select()
    .from(userSettings)
    .where(eq(userSettings.enabled, true));

  for (const settings of enabledUsers) {
    result.usersScanned += 1;
    let local: LocalDate & { hour: number };
    try {
      local = localDateInTimezone(instant, settings.timezone);
    } catch {
      result.failed += 1;
      continue;
    }

    const forcedDate = options.forcedDate
      ? parseLocalDate(options.forcedDate)
      : null;
    const today: LocalDate = forcedDate ?? {
      year: local.year,
      month: local.month,
      day: local.day,
    };

    // The configured hour is an earliest-send threshold, not a delivery SLA.
    if (!options.ignoreReminderHour && local.hour < settings.reminderHour) {
      result.skipped += 1;
      continue;
    }

    const ownedPeople = await getDb()
      .select()
      .from(people)
      .where(and(eq(people.userId, settings.userId), eq(people.active, true)));

    for (const person of ownedPeople) {
      result.peopleScanned += 1;
      let occurrence;
      try {
        occurrence = nextBirthdayOccurrence(
          birthdayDefinitionFromRow(person),
          addDays(today, -MAX_CATCH_UP_DAYS),
        );
      } catch {
        result.failed += 1;
        continue;
      }

      const dueDays = dueReminderDays(
        parseStoredReminderDays(person.reminderDays),
        occurrence.date,
        today,
        MAX_CATCH_UP_DAYS,
      );
      // If two stages converge after a missed run, send only the most timely
      // stage (for example, today's birthday rather than yesterday's pre-alert).
      const leadDays = dueDays.at(-1);
      if (leadDays === undefined) continue;

      const scheduledDate = addDays(occurrence.date, -leadDays);
      const createdAt = new Date(person.createdAt);
      if (
        Number.isFinite(createdAt.getTime()) &&
        daysBetween(localDateInTimezone(createdAt, settings.timezone), scheduledDate) < 0
      ) {
        continue;
      }

      result.remindersDue += 1;
      const claim = await claimNotification(
        person,
        occurrence.dateString,
        leadDays,
        instant,
      );
      if (!claim) {
        result.skipped += 1;
        continue;
      }

      try {
        const delivery = await sendBirthdayEmail({
          to: settings.email,
          recipientName: settings.displayName,
          personName: person.name,
          relationship: person.relationship,
          leadDays,
          daysUntil: daysBetween(today, occurrence.date),
          occurrenceDate: occurrence.dateString,
          birthdayDisplay: birthdayDisplayLabel(
            birthdayDefinitionFromRow(person),
          ),
          idempotencyKey: notificationIdempotencyKey(
            person.id,
            occurrence.dateString,
            leadDays,
          ),
        });
        await markNotificationSent(claim.id, delivery.providerMessageId);
        result.sent += 1;
      } catch (error) {
        await markNotificationFailed(claim.id, error);
        result.failed += 1;
      }
    }
  }

  return result;
}

type NotificationClaim = { id: string };

async function claimNotification(
  person: PersonRow,
  occurrenceDate: string,
  leadDays: number,
  instant: Date,
): Promise<NotificationClaim | null> {
  const id = crypto.randomUUID();
  const now = instant.toISOString();
  const insert = await getD1()
    .prepare(
      `INSERT INTO notification_log (
        id, user_id, person_id, occurrence_date, lead_days, channel,
        status, attempts, created_at, updated_at
      ) VALUES (?, ?, ?, ?, ?, 'email', 'processing', 1, ?, ?)
      ON CONFLICT(user_id, person_id, occurrence_date, lead_days, channel)
      DO NOTHING`,
    )
    .bind(
      id,
      person.userId,
      person.id,
      occurrenceDate,
      leadDays,
      now,
      now,
    )
    .run();
  if ((insert.meta.changes ?? 0) > 0) return { id };

  const existing = await getD1()
    .prepare(
      `SELECT id, status, attempts, updated_at AS updatedAt
       FROM notification_log
       WHERE user_id = ? AND person_id = ? AND occurrence_date = ?
         AND lead_days = ? AND channel = 'email'
       LIMIT 1`,
    )
    .bind(person.userId, person.id, occurrenceDate, leadDays)
    .first<{ id: string; status: string; attempts: number; updatedAt: string }>();
  if (!existing || existing.status === "sent" || existing.attempts >= MAX_ATTEMPTS) {
    return null;
  }

  const updatedAt = Date.parse(existing.updatedAt);
  const isStaleProcessing =
    existing.status === "processing" &&
    (!Number.isFinite(updatedAt) || instant.getTime() - updatedAt >= PROCESSING_STALE_MS);
  if (existing.status !== "failed" && !isStaleProcessing) return null;

  const retry = await getD1()
    .prepare(
      `UPDATE notification_log
       SET status = 'processing', attempts = attempts + 1,
           last_error = NULL, updated_at = ?
       WHERE id = ? AND status = ? AND attempts < ? AND updated_at = ?`,
    )
    .bind(
      now,
      existing.id,
      existing.status,
      MAX_ATTEMPTS,
      existing.updatedAt,
    )
    .run();
  return (retry.meta.changes ?? 0) > 0 ? { id: existing.id } : null;
}

async function markNotificationSent(
  id: string,
  providerMessageId: string | null,
): Promise<void> {
  const now = new Date().toISOString();
  await getDb()
    .update(notificationLog)
    .set({
      status: "sent",
      providerMessageId,
      lastError: null,
      sentAt: now,
      updatedAt: now,
    })
    .where(eq(notificationLog.id, id));
}

async function markNotificationFailed(id: string, error: unknown): Promise<void> {
  const message = error instanceof Error ? error.message : "Unknown email error";
  await getDb()
    .update(notificationLog)
    .set({
      status: "failed",
      lastError: message.slice(0, 500),
      updatedAt: new Date().toISOString(),
    })
    .where(eq(notificationLog.id, id));
}
