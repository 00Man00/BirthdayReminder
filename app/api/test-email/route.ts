import { requireChatGPTApiUser } from "@/app/chatgpt-auth";
import { getD1 } from "@/db";
import { EmailConfigurationError, sendBirthdayEmail } from "@/lib/email";
import { ApiError, noStoreJson, routeErrorResponse } from "@/lib/http";
import { ensureUserSettings } from "@/lib/users";

export const dynamic = "force-dynamic";
const TEST_EMAIL_COOLDOWN_MS = 60_000;

export async function POST(request: Request): Promise<Response> {
  let claimedAt: string | null = null;
  let claimedUserId: string | null = null;
  try {
    const user = requireChatGPTApiUser(request);
    const settings = await ensureUserSettings(user);
    const now = new Date();
    claimedAt = now.toISOString();
    claimedUserId = user.userId;
    const availableBefore = new Date(
      now.getTime() - TEST_EMAIL_COOLDOWN_MS,
    ).toISOString();
    const claim = await getD1()
      .prepare(
        `INSERT INTO email_test_log (user_id, last_sent_at)
         VALUES (?, ?)
         ON CONFLICT(user_id) DO UPDATE SET last_sent_at = excluded.last_sent_at
         WHERE email_test_log.last_sent_at <= ?`,
      )
      .bind(user.userId, claimedAt, availableBefore)
      .run();
    if ((claim.meta.changes ?? 0) === 0) {
      throw new ApiError(
        429,
        "TEST_EMAIL_RATE_LIMITED",
        "测试邮件发送过于频繁，请一分钟后再试。",
      );
    }
    const today = new Date().toISOString().slice(0, 10);
    const result = await sendBirthdayEmail({
      to: settings.email,
      recipientName: settings.displayName,
      personName: "一位重要的人",
      relationship: "测试提醒",
      leadDays: 7,
      occurrenceDate: today,
      birthdayDisplay: "这是一封测试邮件",
      test: true,
      idempotencyKey: `test/${user.userId}/${Math.floor(now.getTime() / TEST_EMAIL_COOLDOWN_MS)}`,
    });
    return noStoreJson({ sent: true, mode: result.mode });
  } catch (error) {
    if (claimedAt && claimedUserId && !(error instanceof ApiError)) {
      try {
        await getD1()
          .prepare(
            "DELETE FROM email_test_log WHERE user_id = ? AND last_sent_at = ?",
          )
          .bind(claimedUserId, claimedAt)
          .run();
      } catch (releaseError) {
        console.error("Failed to release test email rate limit", releaseError);
      }
    }
    if (error instanceof EmailConfigurationError) {
      return routeErrorResponse(
        new ApiError(503, "EMAIL_NOT_CONFIGURED", error.message),
      );
    }
    return routeErrorResponse(error);
  }
}

