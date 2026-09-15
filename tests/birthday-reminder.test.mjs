import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

import {
  nextBirthdayOccurrence,
  nextBirthdayDate,
} from "../lib/birthday.ts";
import { buildBirthdayEmail } from "../lib/email-template.ts";
import { csvCell } from "../lib/csv.ts";
import {
  constantTimeEqual,
  dueReminderDays,
  notificationIdempotencyKey,
} from "../lib/reminder-logic.ts";
import { reminderRuntimeReadiness } from "../lib/runtime-readiness.ts";
import { normalizeNotificationEmail } from "../lib/notification-email.ts";

const root = new URL("../", import.meta.url);

function birthday(overrides = {}) {
  return {
    calendarType: "solar",
    month: 8,
    day: 28,
    birthYear: null,
    isLeapMonth: false,
    leapMonthPolicy: "leap_if_exists_else_regular",
    shortMonthPolicy: "last_day",
    feb29Policy: "feb_28",
    ...overrides,
  };
}

test("公历生日支持当天和跨年计算", () => {
  assert.equal(
    nextBirthdayDate(birthday(), { year: 2026, month: 8, day: 28 }),
    "2026-08-28",
  );
  const nextYear = nextBirthdayOccurrence(
    birthday(),
    { year: 2026, month: 8, day: 29 },
  );
  assert.equal(nextYear.dateString, "2027-08-28");
  assert.equal(nextYear.daysUntil, 364);
});

test("2 月 29 日的三种策略分别落到正确日期", () => {
  const base = birthday({ month: 2, day: 29 });
  const from = { year: 2023, month: 1, day: 1 };
  assert.equal(nextBirthdayDate({ ...base, feb29Policy: "feb_28" }, from), "2023-02-28");
  assert.equal(nextBirthdayDate({ ...base, feb29Policy: "mar_01" }, from), "2023-03-01");
  assert.equal(nextBirthdayDate({ ...base, feb29Policy: "leap_years_only" }, from), "2024-02-29");
});

test("2020 年普通四月与闰四月不会混淆", () => {
  const base = birthday({
    calendarType: "lunar",
    month: 4,
    day: 1,
  });
  const from = { year: 2020, month: 1, day: 1 };
  assert.equal(nextBirthdayDate(base, from), "2020-04-23");
  assert.equal(
    nextBirthdayDate({
      ...base,
      isLeapMonth: true,
      leapMonthPolicy: "same_leap_month_only",
    }, from),
    "2020-05-23",
  );
});

test("2023 年闰二月按同名闰月计算", () => {
  const from = { year: 2023, month: 1, day: 1 };
  const base = birthday({ calendarType: "lunar", month: 2, day: 1 });
  assert.equal(nextBirthdayDate(base, from), "2023-02-20");
  assert.equal(
    nextBirthdayDate({
      ...base,
      isLeapMonth: true,
      leapMonthPolicy: "same_leap_month_only",
    }, from),
    "2023-03-22",
  );
});

test("农历三十遇小月支持月末、下月初一和跳过", () => {
  const from = { year: 2023, month: 1, day: 1 };
  const base = birthday({ calendarType: "lunar", month: 1, day: 30 });
  assert.equal(nextBirthdayDate({ ...base, shortMonthPolicy: "last_day" }, from), "2023-02-19");
  assert.equal(nextBirthdayDate({ ...base, shortMonthPolicy: "next_month_first" }, from), "2023-02-20");
  assert.equal(nextBirthdayDate({ ...base, shortMonthPolicy: "skip_year" }, from), "2025-02-27");
});

test("提前 7 天跨年提醒和当天提醒互不重复", () => {
  const occurrence = { year: 2027, month: 1, day: 3 };
  assert.deepEqual(
    dueReminderDays([7, 0, 7], occurrence, { year: 2026, month: 12, day: 27 }),
    [7],
  );
  assert.deepEqual(
    dueReminderDays([7, 0], occurrence, occurrence),
    [0],
  );
  assert.deepEqual(
    dueReminderDays([7, 0], occurrence, { year: 2026, month: 12, day: 28 }),
    [],
  );
});

test("漏跑一天可补发，但不会补发两天前的旧节点", () => {
  const occurrence = { year: 2027, month: 1, day: 3 };
  assert.deepEqual(
    dueReminderDays([7, 0], occurrence, { year: 2026, month: 12, day: 28 }, 1),
    [7],
  );
  assert.deepEqual(
    dueReminderDays([7, 0], occurrence, { year: 2026, month: 12, day: 29 }, 1),
    [],
  );
  assert.deepEqual(
    dueReminderDays([1, 0], occurrence, occurrence, 1),
    [1, 0],
  );
  assert.deepEqual(
    dueReminderDays([0], occurrence, { year: 2027, month: 1, day: 4 }, 1),
    [0],
  );
  const yearEndBirthday = nextBirthdayOccurrence(
    birthday({ month: 12, day: 31 }),
    { year: 2026, month: 12, day: 31 },
  );
  assert.deepEqual(
    dueReminderDays([0], yearEndBirthday.date, { year: 2027, month: 1, day: 1 }, 1),
    [0],
  );
});

test("提醒幂等键会区分提前提醒与当天提醒", () => {
  const early = notificationIdempotencyKey("person-1", "2027-01-03", 7);
  const today = notificationIdempotencyKey("person-1", "2027-01-03", 0);
  assert.notEqual(early, today);
  assert.equal(early, "birthday/person-1/2027-01-03/7/email");
});

test("定时任务密钥使用恒定时间比较语义", () => {
  assert.equal(constantTimeEqual("same-secret", "same-secret"), true);
  assert.equal(constantTimeEqual("same-secret", "different"), false);
  assert.equal(constantTimeEqual("生日提醒", "生日提醒"), true);
  assert.equal(constantTimeEqual("生日提醒", "生日提酲"), false);
});

test("运行状态不会把未配置的邮件或短任务密钥误报为就绪", () => {
  assert.deepEqual(reminderRuntimeReadiness({}, "production"), {
    emailDeliveryConfigured: false,
    reminderJobConfigured: false,
  });
  assert.deepEqual(
    reminderRuntimeReadiness(
      {
        EMAIL_MODE: "resend",
        RESEND_API_KEY: "secret",
        RESEND_FROM_EMAIL: "念念 <birthday@example.com>",
        CRON_SECRET: "short",
      },
      "production",
    ),
    { emailDeliveryConfigured: true, reminderJobConfigured: false },
  );
  assert.equal(
    reminderRuntimeReadiness({ CRON_SECRET: "x".repeat(24) }, "production")
      .reminderJobConfigured,
    true,
  );
});

test("console 邮件只在非生产环境被视为可用", () => {
  assert.equal(
    reminderRuntimeReadiness({ EMAIL_MODE: "console" }, "development")
      .emailDeliveryConfigured,
    true,
  );
  assert.equal(
    reminderRuntimeReadiness(
      {
        EMAIL_MODE: "console",
        RESEND_API_KEY: "secret",
        RESEND_FROM_EMAIL: "念念 <birthday@example.com>",
      },
      "production",
    ).emailDeliveryConfigured,
    false,
  );
});

test("接收邮箱会规范化并拒绝无效输入", () => {
  assert.equal(
    normalizeNotificationEmail(" 973085947@QQ.COM "),
    "973085947@qq.com",
  );
  assert.equal(normalizeNotificationEmail("not-an-email"), null);
  assert.equal(normalizeNotificationEmail("a@b"), null);
  assert.equal(normalizeNotificationEmail(123), null);
});

test("CSV 导出不会把人物资料当作电子表格公式执行", () => {
  assert.equal(csvCell("=HYPERLINK(\"https://example.com\")"),
    `"'=HYPERLINK(""https://example.com"")"`);
  assert.equal(csvCell("  +SUM(1,2)"), `"'  +SUM(1,2)"`);
  assert.equal(csvCell("朋友"), '"朋友"');
});

test("邮件 HTML 会转义用户输入", () => {
  const message = buildBirthdayEmail({
    to: "owner@example.com",
    recipientName: "<script>alert(1)</script>",
    personName: "<img src=x onerror=alert(1)>",
    relationship: "朋友 & 同事",
    leadDays: 7,
    occurrenceDate: "2027-01-03",
    birthdayDisplay: "公历 <1月3日>",
  });

  assert.doesNotMatch(message.html, /<script>|<img src=x/i);
  assert.match(message.html, /&lt;script&gt;alert\(1\)&lt;\/script&gt;/);
  assert.match(message.html, /朋友 &amp; 同事/);
  assert.match(message.text, /朋友 & 同事/);
});

test("补发邮件按实际剩余天数描述，不把昨天的生日写成今天", () => {
  const base = {
    to: "owner@example.com",
    recipientName: "我",
    personName: "朋友",
    relationship: "同学",
    occurrenceDate: "2027-01-03",
    birthdayDisplay: "公历 1月3日",
  };
  const early = buildBirthdayEmail({ ...base, leadDays: 7, daysUntil: 6 });
  assert.match(early.subject, /补发提醒：还有 6 天/);
  assert.match(early.text, /原定提醒日已错过/);
  const late = buildBirthdayEmail({ ...base, leadDays: 0, daysUntil: -1 });
  assert.match(late.subject, /补发提醒：朋友的生日已经过去 1 天/);
  assert.doesNotMatch(late.text, /今天是朋友的生日/);
});

test("生产页面元数据不含 starter 标记", async () => {
  const [layout, page] = await Promise.all([
    readFile(new URL("app/layout.tsx", root), "utf8"),
    readFile(new URL("app/page.tsx", root), "utf8"),
  ]);
  const source = `${layout}\n${page}`;
  assert.match(source, /念念/);
  assert.doesNotMatch(source, /Starter Project|codex-preview|Building your site/i);
});

test("定时工作流在生产密钥未配置时安全暂停而不是反复失败", async () => {
  const workflow = await readFile(
    new URL(".github/workflows/reminders.yml", root),
    "utf8",
  );
  assert.match(workflow, /missing\+=\(SITE_URL\)/);
  assert.match(workflow, /missing\+=\(CRON_SECRET\)/);
  assert.match(workflow, /missing\+=\(SITES_BYPASS_TOKEN\)/);
  assert.match(workflow, /ready=false/);
  assert.match(
    workflow,
    /if: steps\.configuration\.outputs\.ready == 'true'/,
  );
  assert.match(workflow, /failed_count/);
  assert.match(workflow, /Reminder scan succeeded/);
  assert.doesNotMatch(workflow, /Required GitHub Actions secret/);
  assert.match(workflow, /cron: "5 \* \* \* \*"/);
  assert.match(workflow, /cron: "20,35,50 1 \* \* \*"/);
});
