import { ensureDatabase, getD1, getRuntimeEnv } from "@/db";
import { ApiError } from "@/lib/http";
import { constantTimePasswordMatch, hmacHex } from "@/lib/secure-compare";

const OWNER_USER_ID = "owner";
const OWNER_DISPLAY_NAME = "我";
const WINDOW_MS = 15 * 60_000;
const MAX_ATTEMPTS_PER_WINDOW = 10;
const INVALID_PASSWORD_MESSAGE = "访问口令不正确。";

export type AuthenticatedOwner = {
  userId: string;
  displayName: string;
  email: string;
};

export async function authenticateOwner(
  password: unknown,
  request: Request,
): Promise<AuthenticatedOwner> {
  const expected = requiredLoginPassword();
  const sessionSecret = requiredSessionSecret();
  await ensureDatabase();
  await claimLoginAttempt(request, sessionSecret);

  const candidate = typeof password === "string" && password.length <= 256
    ? password
    : "";
  if (!candidate || !(await constantTimePasswordMatch(candidate, expected, sessionSecret))) {
    throw new ApiError(401, "INVALID_CREDENTIALS", INVALID_PASSWORD_MESSAGE);
  }

  const now = new Date().toISOString();
  await getD1().prepare(`
    INSERT INTO app_users (id, display_name, created_at, updated_at)
    VALUES (?, ?, ?, ?)
    ON CONFLICT(id) DO UPDATE SET
      display_name = excluded.display_name,
      updated_at = excluded.updated_at
  `).bind(OWNER_USER_ID, OWNER_DISPLAY_NAME, now, now).run();

  return {
    userId: OWNER_USER_ID,
    displayName: OWNER_DISPLAY_NAME,
    email: "",
  };
}

async function claimLoginAttempt(request: Request, secret: string): Promise<void> {
  const now = new Date();
  const source = (request.headers.get("cf-connecting-ip") ?? "unknown").trim();
  const sourceHash = await hmacHex(secret, source);
  const windowNumber = Math.floor(now.getTime() / WINDOW_MS);
  const key = `login:${windowNumber}:${sourceHash}`;

  await getD1().prepare("DELETE FROM auth_rate_limits WHERE window_start < ?")
    .bind(new Date(now.getTime() - 7 * 86_400_000).toISOString()).run();
  const result = await getD1().prepare(`
    INSERT INTO auth_rate_limits (key, window_start, count) VALUES (?, ?, 1)
    ON CONFLICT(key) DO UPDATE SET count = auth_rate_limits.count + 1
    WHERE auth_rate_limits.count < ?
  `).bind(key, now.toISOString(), MAX_ATTEMPTS_PER_WINDOW).run();
  if ((result.meta.changes ?? 0) !== 1) {
    throw new ApiError(429, "AUTH_RATE_LIMITED", "尝试次数过多，请 15 分钟后再试。");
  }
}

function requiredLoginPassword(): string {
  const value = getRuntimeEnv().APP_LOGIN_PASSWORD;
  if (!value || value.length < 16 || value.length > 256) {
    throw new ApiError(503, "AUTH_NOT_CONFIGURED", "访问口令尚未配置。");
  }
  return value;
}

function requiredSessionSecret(): string {
  const value = getRuntimeEnv().SESSION_SECRET;
  if (!value || new TextEncoder().encode(value).length < 32) {
    throw new ApiError(503, "AUTH_NOT_CONFIGURED", "会话密钥尚未配置。");
  }
  return value;
}
