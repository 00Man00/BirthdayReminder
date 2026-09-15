export type BirthdayEmailInput = {
  to: string;
  recipientName: string;
  personName: string;
  relationship: string;
  leadDays: number;
  daysUntil?: number;
  occurrenceDate: string;
  birthdayDisplay: string;
  test?: boolean;
  idempotencyKey?: string;
};

export function buildBirthdayEmail(input: BirthdayEmailInput): {
  subject: string;
  text: string;
  html: string;
} {
  const isTest = input.test === true;
  const daysUntil = input.daysUntil ?? input.leadDays;
  const isToday = daysUntil === 0;
  const isPast = daysUntil < 0;
  const isCatchUp = !isTest && daysUntil < input.leadDays;
  const reminderSubject = isPast
    ? `${input.personName}的生日已经过去 ${-daysUntil} 天`
    : isToday
      ? `今天是${input.personName}的生日 🎂`
      : `还有 ${daysUntil} 天：别忘了为${input.personName}准备生日礼物`;
  const subject = isTest
    ? "生日提醒测试邮件发送成功"
    : `${isCatchUp ? "补发提醒：" : ""}${reminderSubject}`;
  const greeting = `${input.recipientName || "你好"}，`;
  const headline = isTest
    ? "你的生日提醒邮件已经配置成功。"
    : isPast
      ? `${input.personName}的生日已经过去 ${-daysUntil} 天。这是延迟补发的提醒。`
      : isToday
      ? `今天是${input.personName}的生日，记得送上祝福！`
      : `${input.personName}的生日还有 ${daysUntil} 天，可以开始准备礼物了。`;
  const detailLines = [
    `人物：${input.personName}`,
    `关系：${input.relationship || "未填写"}`,
    `生日：${input.birthdayDisplay}`,
    `本次日期：${input.occurrenceDate}`,
    ...(isCatchUp ? ["原定提醒日已错过，这封邮件是补发提醒。"] : []),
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
