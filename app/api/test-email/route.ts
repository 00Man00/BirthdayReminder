import { requireChatGPTApiUser } from "@/app/chatgpt-auth";
import { EmailConfigurationError, sendBirthdayEmail } from "@/lib/email";
import { ApiError, noStoreJson, routeErrorResponse } from "@/lib/http";
import { ensureUserSettings } from "@/lib/users";

export const dynamic = "force-dynamic";

export async function POST(request: Request): Promise<Response> {
  try {
    const user = requireChatGPTApiUser(request);
    const settings = await ensureUserSettings(user);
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
      idempotencyKey: `test/${user.userId}/${crypto.randomUUID()}`,
    });
    return noStoreJson({ sent: true, mode: result.mode });
  } catch (error) {
    if (error instanceof EmailConfigurationError) {
      return routeErrorResponse(
        new ApiError(503, "EMAIL_NOT_CONFIGURED", error.message),
      );
    }
    return routeErrorResponse(error);
  }
}

