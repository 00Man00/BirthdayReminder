import { addDays, daysBetween, type LocalDate } from "./birthday.ts";

export function dueReminderDays(
  reminderDays: number[],
  occurrenceDate: LocalDate,
  today: LocalDate,
  maxDelayDays = 0,
): number[] {
  return [...new Set(reminderDays)]
    .filter((leadDays) => {
      if (!Number.isInteger(leadDays) || leadDays < 0) return false;
      const scheduledDate = addDays(occurrenceDate, -leadDays);
      const delayDays = daysBetween(scheduledDate, today);
      return delayDays >= 0 && delayDays <= maxDelayDays;
    })
    .sort((a, b) => b - a);
}

export function notificationIdempotencyKey(
  personId: string,
  occurrenceDate: string,
  leadDays: number,
): string {
  return `birthday/${personId}/${occurrenceDate}/${leadDays}/email`;
}

export function constantTimeEqual(left: string, right: string): boolean {
  const encoder = new TextEncoder();
  const a = encoder.encode(left);
  const b = encoder.encode(right);
  const length = Math.max(a.length, b.length);
  let mismatch = a.length ^ b.length;
  for (let index = 0; index < length; index += 1) {
    mismatch |= (a[index] ?? 0) ^ (b[index] ?? 0);
  }
  return mismatch === 0;
}
