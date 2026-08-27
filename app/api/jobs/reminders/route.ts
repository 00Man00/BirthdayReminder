import { getRuntimeEnv } from "@/db";
import { ApiError, noStoreJson, readJsonObject, routeErrorResponse } from "@/lib/http";
import { constantTimeEqual, runReminderScan } from "@/lib/reminders";

export const dynamic = "force-dynamic";

export async function POST(request: Request): Promise<Response> {
  try {
    authorizeCron(request);
    const payload = await readOptionalJson(request);
    const isDevelopment =
      typeof process !== "undefined" && process.env.NODE_ENV !== "production";
    const forcedDate =
      isDevelopment && typeof payload.date === "string" ? payload.date : undefined;
    const ignoreReminderHour =
      isDevelopment && payload.ignoreReminderHour === true;

    const result = await runReminderScan(new Date(), {
      forcedDate,
      ignoreReminderHour,
    });
    return noStoreJson({ ok: true, ...result });
  } catch (error) {
    return routeErrorResponse(error);
  }
}

function authorizeCron(request: Request): void {
  const expected = getRuntimeEnv().CRON_SECRET?.trim();
  if (!expected || expected.length < 24) {
    throw new ApiError(
      503,
      "CRON_NOT_CONFIGURED",
      "自动提醒任务尚未完成安全配置。",
    );
  }
  const authorization = request.headers.get("authorization") ?? "";
  const supplied = authorization.startsWith("Bearer ")
    ? authorization.slice("Bearer ".length)
    : "";
  if (!constantTimeEqual(expected, supplied)) {
    throw new ApiError(401, "UNAUTHORIZED_JOB", "任务认证失败。");
  }
}

async function readOptionalJson(request: Request): Promise<Record<string, unknown>> {
  const text = await request.text();
  if (!text.trim()) return {};
  const clone = new Request(request.url, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: text,
  });
  return readJsonObject(clone);
}

