import { getRuntimeEnv } from "@/db";

export type BirthdayEmailInput = {
  to: string;
  recipientName: string;
  personName: string;
  relationship: string;
  leadDays: number;
  occurrenceDate: string;
  birthdayDisplay: string;
  test?: boolean;
  idempotencyKey?: string;
};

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

export function buildBirthdayEmail(input: BirthdayEmailInput): {
  subject: string;
  text: string;
  html: string;
} {
  const isToday = input.leadDays === 0;
  const isTest = input.test === true;
  const subject = isTest
    ? "生日提醒测试邮件发送成功"
    : isToday
      ? `今天是${input.personName}的生日 🎂`
      : `还有 ${input.leadDays} 天：别忘了为${input.personName}准备生日礼物`;
  const greeting = `${input.recipientName || "你好"}，`;
  const headline = isTest
    ? "你的生日提醒邮件已经配置成功。"
    : isToday
      ? `今天是${input.personName}的生日，记得送上祝福！`
      : `${input.personName}的生日还有 ${input.leadDays} 天，可以开始准备礼物了。`;
  const detailLines = [
    `人物：${input.personName}`,
    `关系：${input.relationship || "未填写"}`,
    `生日：${input.birthdayDisplay}`,
    `本次日期：${input.occurrenceDate}`,
  ];
  const footer = "这封邮件由「念念」自动发送。你可以在工具中调整提醒时间或关闭提醒。";
  const text = [greeting, "", headline, "", ...detailLines, "", footer].join("\n");

  const html = `<!doctype html>
<html lang="zh-CN">
  <body style="margin:0;background:#f7f4ee;color:#2f2a25;font-family:Arial,'PingFang SC','Microsoft YaHei',sans-serif">
    <div style="max-width:600px;margin:0 auto;padding:32px 18px">
      <div style="background:#fff;border:1px solid #eadfce;border-radius:18px;overflow:hidden;box-shadow:0 10px 30px rgba(67,49,31,.08)">
        <div style="background:#f05d4f;color:#fff;padding:24px 28px">
          <div style="font-size:13px;letter-spacing:.12em;opacity:.9">念念</div>
          <h1 style="font-size:24px;line-height:1.4;margin:8px 0 0">${escapeHtml(headline)}</h1>
        </div>
        <div style="padding:26px 28px">
          <p style="margin:0 0 18px;font-size:16px">${escapeHtml(greeting)}</p>
          <div style="background:#fff8ef;border-radius:12px;padding:16px 18px;line-height:1.9">
            ${detailLines.map((line) => `<div>${escapeHtml(line)}</div>`).join("")}
          </div>
          <p style="color:#7d7166;font-size:13px;line-height:1.7;margin:22px 0 0">${escapeHtml(footer)}</p>
        </div>
      </div>
    </div>
  </body>
</html>`;

  return { subject, text, html };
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

function escapeHtml(value: string): string {
  return value.replace(
    /[&<>"']/g,
    (character) =>
      ({
        "&": "&amp;",
        "<": "&lt;",
        ">": "&gt;",
        '"': "&quot;",
        "'": "&#39;",
      })[character] ?? character,
  );
}

function truncate(value: string, maximum: number): string {
  return value.length <= maximum ? value : `${value.slice(0, maximum - 1)}…`;
}
