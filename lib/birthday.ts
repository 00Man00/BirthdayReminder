import { LunarDay, LunarMonth, LunarYear, SolarDay } from "tyme4ts";

export type CalendarType = "solar" | "lunar";
export type Feb29Policy = "feb_28" | "mar_01" | "leap_years_only";
export type LeapMonthPolicy =
  | "leap_if_exists_else_regular"
  | "regular_every_year"
  | "same_leap_month_only";
export type ShortMonthPolicy = "last_day" | "next_month_first" | "skip_year";

export type LocalDate = {
  year: number;
  month: number;
  day: number;
};

export type BirthdayDefinition = {
  calendarType: CalendarType;
  month: number;
  day: number;
  birthYear: number | null;
  isLeapMonth: boolean;
  leapMonthPolicy: LeapMonthPolicy;
  shortMonthPolicy: ShortMonthPolicy;
  feb29Policy: Feb29Policy;
};

export type BirthdayOccurrence = {
  date: LocalDate;
  dateString: string;
  daysUntil: number;
  sourceYear: number;
  adjusted: boolean;
};

export const CALENDAR_LABELS: Record<CalendarType, string> = {
  solar: "公历",
  lunar: "农历",
};

export const FEB29_POLICY_LABELS: Record<Feb29Policy, string> = {
  feb_28: "非闰年提前到 2 月 28 日",
  mar_01: "非闰年顺延到 3 月 1 日",
  leap_years_only: "只在闰年提醒",
};

export const LEAP_MONTH_POLICY_LABELS: Record<LeapMonthPolicy, string> = {
  leap_if_exists_else_regular: "有对应闰月时按闰月，否则按普通月份",
  regular_every_year: "每年都按普通月份提醒",
  same_leap_month_only: "只在出现同一闰月的年份提醒",
};

export const SHORT_MONTH_POLICY_LABELS: Record<ShortMonthPolicy, string> = {
  last_day: "小月没有该日时按月末提醒",
  next_month_first: "小月没有该日时顺延到下月初一",
  skip_year: "小月没有该日时跳过该年",
};

const LUNAR_MONTH_NAMES = [
  "正月",
  "二月",
  "三月",
  "四月",
  "五月",
  "六月",
  "七月",
  "八月",
  "九月",
  "十月",
  "十一月",
  "十二月",
] as const;

const LUNAR_DAY_NAMES = [
  "初一",
  "初二",
  "初三",
  "初四",
  "初五",
  "初六",
  "初七",
  "初八",
  "初九",
  "初十",
  "十一",
  "十二",
  "十三",
  "十四",
  "十五",
  "十六",
  "十七",
  "十八",
  "十九",
  "二十",
  "廿一",
  "廿二",
  "廿三",
  "廿四",
  "廿五",
  "廿六",
  "廿七",
  "廿八",
  "廿九",
  "三十",
] as const;

/** Return the first birthday occurrence on or after a local calendar date. */
export function nextBirthdayOccurrence(
  birthday: BirthdayDefinition,
  onOrAfter: LocalDate,
): BirthdayOccurrence {
  const validationErrors = getBirthdayValidationErrors(birthday);
  if (validationErrors.length > 0) {
    throw new Error(validationErrors.join("；"));
  }
  assertValidLocalDate(onOrAfter);

  const candidate =
    birthday.calendarType === "solar"
      ? nextSolarOccurrence(birthday, onOrAfter)
      : nextLunarOccurrence(birthday, onOrAfter);

  return {
    ...candidate,
    dateString: formatLocalDate(candidate.date),
    daysUntil: daysBetween(onOrAfter, candidate.date),
  };
}

export function nextBirthdayDate(
  birthday: BirthdayDefinition,
  onOrAfter: LocalDate,
): string {
  return nextBirthdayOccurrence(birthday, onOrAfter).dateString;
}

export function birthdayDisplayLabel(birthday: BirthdayDefinition): string {
  if (birthday.calendarType === "solar") {
    return `公历 ${birthday.month}月${birthday.day}日`;
  }

  const monthName = LUNAR_MONTH_NAMES[birthday.month - 1];
  const dayName = LUNAR_DAY_NAMES[birthday.day - 1];
  return `农历 ${birthday.isLeapMonth ? "闰" : ""}${monthName}${dayName}`;
}

export function relationshipDefaultReminderDays(relationship: string): number[] {
  const value = relationship.trim().toLowerCase();
  if (!value) return [0];

  const veryClose = [
    "伴侣",
    "配偶",
    "爱人",
    "对象",
    "父亲",
    "母亲",
    "爸爸",
    "妈妈",
    "儿子",
    "女儿",
    "子女",
    "家人",
    "亲人",
    "挚友",
    "闺蜜",
    "密友",
    "好朋友",
    "best friend",
    "partner",
    "spouse",
    "family",
  ];
  if (veryClose.some((keyword) => value.includes(keyword))) return [7, 0];

  const social = ["朋友", "同事", "同学", "friend", "colleague", "classmate"];
  if (social.some((keyword) => value.includes(keyword))) return [3, 0];

  return [0];
}

export function normalizeReminderDays(
  value: unknown,
  fallback: number[] = [0],
): number[] {
  if (!Array.isArray(value)) return [...fallback];

  const result = Array.from(
    new Set(
      value
        .map((item) =>
          typeof item === "number"
            ? item
            : typeof item === "string" && item.trim() !== ""
              ? Number(item)
              : Number.NaN,
        )
        .filter(
          (item) => Number.isInteger(item) && item >= 0 && item <= 60,
        ),
    ),
  ).sort((a, b) => b - a);

  return result.length > 0 ? result : [...fallback];
}

export function getBirthdayValidationErrors(
  birthday: BirthdayDefinition,
): string[] {
  const errors: string[] = [];
  if (birthday.calendarType !== "solar" && birthday.calendarType !== "lunar") {
    errors.push("日历类型必须是 solar 或 lunar");
    return errors;
  }
  if (!Number.isInteger(birthday.month) || birthday.month < 1 || birthday.month > 12) {
    errors.push("月份必须是 1 到 12 的整数");
  }
  const maxDay = birthday.calendarType === "lunar" ? 30 : 31;
  if (!Number.isInteger(birthday.day) || birthday.day < 1 || birthday.day > maxDay) {
    errors.push(`日期必须是 1 到 ${maxDay} 的整数`);
  }
  if (
    birthday.birthYear !== null &&
    (!Number.isInteger(birthday.birthYear) ||
      birthday.birthYear < 1900 ||
      birthday.birthYear > 2200)
  ) {
    errors.push("出生年份必须在 1900 到 2200 之间");
  }
  if (
    !["feb_28", "mar_01", "leap_years_only"].includes(birthday.feb29Policy)
  ) {
    errors.push("2 月 29 日处理规则无效");
  }
  if (
    ![
      "leap_if_exists_else_regular",
      "regular_every_year",
      "same_leap_month_only",
    ].includes(
      birthday.leapMonthPolicy,
    )
  ) {
    errors.push("闰月处理规则无效");
  }
  if (!["last_day", "next_month_first", "skip_year"].includes(birthday.shortMonthPolicy)) {
    errors.push("农历小月处理规则无效");
  }

  if (errors.length > 0) return errors;

  if (birthday.calendarType === "solar") {
    if (!isPotentialSolarBirthday(birthday.month, birthday.day)) {
      errors.push("公历生日日期无效");
    }
    if (birthday.isLeapMonth) {
      errors.push("公历生日不能标记为闰月");
    }
  } else if (birthday.birthYear !== null) {
    try {
      const month = birthday.isLeapMonth ? -birthday.month : birthday.month;
      LunarDay.fromYmd(birthday.birthYear, month, birthday.day);
    } catch {
      errors.push("该出生年份中不存在这个农历日期或闰月");
    }
  }

  return errors;
}

export function localDateInTimezone(
  instant: Date,
  timezone: string,
): LocalDate & { hour: number } {
  const formatter = new Intl.DateTimeFormat("en-CA", {
    timeZone: timezone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    hourCycle: "h23",
  });
  const parts = formatter.formatToParts(instant);
  const value = (type: Intl.DateTimeFormatPartTypes) =>
    Number(parts.find((part) => part.type === type)?.value);
  const result = {
    year: value("year"),
    month: value("month"),
    day: value("day"),
    hour: value("hour"),
  };
  assertValidLocalDate(result);
  if (!Number.isInteger(result.hour) || result.hour < 0 || result.hour > 23) {
    throw new Error("无法确定当前本地时间");
  }
  return result;
}

export function isValidTimezone(timezone: string): boolean {
  if (!timezone || timezone.length > 100) return false;
  try {
    new Intl.DateTimeFormat("en", { timeZone: timezone }).format();
    return true;
  } catch {
    return false;
  }
}

export function parseLocalDate(value: string): LocalDate | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  if (!match) return null;
  const date = {
    year: Number(match[1]),
    month: Number(match[2]),
    day: Number(match[3]),
  };
  try {
    assertValidLocalDate(date);
    return date;
  } catch {
    return null;
  }
}

export function formatLocalDate(date: LocalDate): string {
  assertValidLocalDate(date);
  return `${String(date.year).padStart(4, "0")}-${String(date.month).padStart(2, "0")}-${String(date.day).padStart(2, "0")}`;
}

export function addDays(date: LocalDate, amount: number): LocalDate {
  if (!Number.isInteger(amount)) throw new Error("天数必须是整数");
  const epoch = epochDay(date) + amount;
  const instant = new Date(epoch * 86_400_000);
  return {
    year: instant.getUTCFullYear(),
    month: instant.getUTCMonth() + 1,
    day: instant.getUTCDate(),
  };
}

export function daysBetween(from: LocalDate, to: LocalDate): number {
  return epochDay(to) - epochDay(from);
}

function nextSolarOccurrence(
  birthday: BirthdayDefinition,
  onOrAfter: LocalDate,
): Omit<BirthdayOccurrence, "dateString" | "daysUntil"> {
  for (let year = onOrAfter.year; year <= onOrAfter.year + 12; year += 1) {
    let month = birthday.month;
    let day = birthday.day;
    let adjusted = false;

    if (month === 2 && day === 29 && !isLeapYear(year)) {
      if (birthday.feb29Policy === "leap_years_only") continue;
      adjusted = true;
      if (birthday.feb29Policy === "mar_01") {
        month = 3;
        day = 1;
      } else {
        day = 28;
      }
    }

    const date = { year, month, day };
    if (daysBetween(onOrAfter, date) >= 0) {
      return { date, sourceYear: year, adjusted };
    }
  }

  throw new Error("无法计算下一次公历生日");
}

function nextLunarOccurrence(
  birthday: BirthdayDefinition,
  onOrAfter: LocalDate,
): Omit<BirthdayOccurrence, "dateString" | "daysUntil"> {
  const solarStart = SolarDay.fromYmd(
    onOrAfter.year,
    onOrAfter.month,
    onOrAfter.day,
  );
  const firstLunarYear = solarStart.getLunarDay().getYear();

  for (let lunarYear = firstLunarYear; lunarYear <= firstLunarYear + 40; lunarYear += 1) {
    let month = birthday.month;
    if (birthday.isLeapMonth) {
      const matchingLeapMonth =
        LunarYear.fromYear(lunarYear).getLeapMonth() === birthday.month;
      if (birthday.leapMonthPolicy === "regular_every_year") {
        month = birthday.month;
      } else if (matchingLeapMonth) {
        month = -birthday.month;
      } else if (birthday.leapMonthPolicy === "same_leap_month_only") {
        continue;
      }
    }

    const lunarMonth = LunarMonth.fromYm(lunarYear, month);
    let day = birthday.day;
    let adjusted = false;
    if (day > lunarMonth.getDayCount()) {
      if (birthday.shortMonthPolicy === "skip_year") continue;
      if (birthday.shortMonthPolicy === "next_month_first") {
        const solar = lunarMonth.next(1).getFirstDay().getSolarDay();
        const date = {
          year: solar.getYear(),
          month: solar.getMonth(),
          day: solar.getDay(),
        };
        if (daysBetween(onOrAfter, date) >= 0) {
          return { date, sourceYear: lunarYear, adjusted: true };
        }
        continue;
      }
      day = lunarMonth.getDayCount();
      adjusted = true;
    }

    const solar = LunarDay.fromYmd(lunarYear, month, day).getSolarDay();
    const date = {
      year: solar.getYear(),
      month: solar.getMonth(),
      day: solar.getDay(),
    };
    if (daysBetween(onOrAfter, date) >= 0) {
      return { date, sourceYear: lunarYear, adjusted };
    }
  }

  throw new Error("无法在支持的年份范围内计算下一次农历生日");
}

function isPotentialSolarBirthday(month: number, day: number): boolean {
  if (month === 2 && day === 29) return true;
  try {
    SolarDay.fromYmd(2001, month, day);
    return true;
  } catch {
    return false;
  }
}

function isLeapYear(year: number): boolean {
  return year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
}

function assertValidLocalDate(date: LocalDate): void {
  if (
    !Number.isInteger(date.year) ||
    !Number.isInteger(date.month) ||
    !Number.isInteger(date.day) ||
    date.year < 1 ||
    date.year > 9999
  ) {
    throw new Error("日期无效");
  }
  const maxDay = daysInGregorianMonth(date.year, date.month);
  if (maxDay === 0 || date.day < 1 || date.day > maxDay) {
    throw new Error("日期无效");
  }
}

function daysInGregorianMonth(year: number, month: number): number {
  if (month < 1 || month > 12) return 0;
  return [31, isLeapYear(year) ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31][
    month - 1
  ];
}

function epochDay(date: LocalDate): number {
  assertValidLocalDate(date);
  // Date.UTC treats 0..99 specially; setting the full year avoids that legacy
  // behavior while preserving date-only arithmetic across DST boundaries.
  const instant = new Date(0);
  instant.setUTCHours(0, 0, 0, 0);
  instant.setUTCFullYear(date.year, date.month - 1, date.day);
  return Math.floor(instant.getTime() / 86_400_000);
}
