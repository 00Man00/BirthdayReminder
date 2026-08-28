import { getRuntimeEnv } from "@/db";
import {
  buildBirthdayEmail,
  type BirthdayEmailInput,
} from "@/lib/email-template";

export { buildBirthdayEmail, type BirthdayEmailInput } from "@/lib/email-template";

export type EmailSendResult = {
  providerMessageId: string | null;
  mode: "resend" | "console";
};

export class EmailConfigurationError extends Error {
  constructor(message = "邮件提醒尚未配置完整。") {
    super(message);
    this.name = "EmailConfigurationError";
  }
}

export async function sendBirthdayEmail(
  input: BirthdayEmailInput,
): Promise<EmailSendResult> {
  const runtime = getRuntimeEnv();
  const requestedMode = runtime.EMAIL_MODE?.trim().toLowerCase();

  if (requestedMode === "console") {
    if (!isExplicitNonProduction()) {
      throw new EmailConfigurationError("生产环境不能使用 console 邮件模式。");
    }
    const message = buildBirthdayEmail(input);
    console.info("Birthday reminder email (development only)", {
      to: input.to,
      subject: message.subject,
      text: message.text,
    });
    return { providerMessageId: null, mode: "console" };
  }

  const apiKey = runtime.RESEND_API_KEY?.trim();
  const from = runtime.RESEND_FROM_EMAIL?.trim();
  if (!apiKey || !from) throw new EmailConfigurationError();

  const message = buildBirthdayEmail(input);
  const response = await fetch("https://api.resend.com/emails", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${apiKey}`,
      "Content-Type": "application/json",
      "User-Agent": "BirthdayReminder/1.0",
      ...(input.idempotencyKey
        ? { "Idempotency-Key": input.idempotencyKey.slice(0, 256) }
        : {}),
    },
    body: JSON.stringify({
      from,
      to: [input.to],
      subject: message.subject,
      html: message.html,
      text: message.text,
    }),
  });

  const responseBody = await readJsonSafely(response);
  if (!response.ok) {
    const providerMessage =
      typeof responseBody?.message === "string"
        ? responseBody.message
        : `Resend returned HTTP ${response.status}`;
    throw new Error(`邮件服务发送失败：${truncate(providerMessage, 500)}`);
  }

  return {
    providerMessageId:
      typeof responseBody?.id === "string" ? responseBody.id : null,
    mode: "resend",
  };
}

function isExplicitNonProduction(): boolean {
  return (
    typeof process !== "undefined" &&
    (process.env.NODE_ENV === "development" || process.env.NODE_ENV === "test")
  );
}

async function readJsonSafely(
  response: Response,
): Promise<Record<string, unknown> | null> {
  try {
    const value: unknown = await response.json();
    return value && typeof value === "object" && !Array.isArray(value)
      ? (value as Record<string, unknown>)
      : null;
  } catch {
    return null;
  }
}

function truncate(value: string, maximum: number): string {
  return value.length <= maximum ? value : `${value.slice(0, maximum - 1)}…`;
}
