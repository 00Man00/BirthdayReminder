import { ensureDatabase, getD1, getRuntimeEnv } from "@/db";
import { ApiError } from "@/lib/http";
import { normalizePhone } from "@/lib/phone-number";
import { sendAliyunCode, validateAliyunConfig } from "./aliyun-sms";

const CODE_LIFETIME_MS = 5 * 60_000;
const COOLDOWN_MS = 60_000;
const HOUR_MS = 60 * 60_000;
const INVALID_CODE = "验证码无效或已过期。";

export { normalizePhone } from "@/lib/phone-number";

export function isAllowedPhone(phone: string): boolean {
  const allowed = getRuntimeEnv().ALLOWED_PHONE_NUMBERS;
  if (!allowed?.trim()) {
    throw new ApiError(503, "AUTH_NOT_CONFIGURED", "手机号登录尚未配置。");
  }
  return allowed.split(",").some((item) => normalizePhone(item) === phone);
}

export async function requestCode(phone: string, request: Request): Promise<void> {
  if (!isAllowedPhone(phone)) return;
  const localMode = isLocalTestMode(request);
  if (!localMode) validateAliyunConfig();
  requiredPepper();
  requiredSessionSecret();
  await ensureDatabase();
  const now = new Date();
  const phoneHash = await hashPhone(phone);
  const ipHash = await hmacHex(requiredPepper(), request.headers.get("cf-connecting-ip") ?? "unknown");
  await getD1().prepare("DELETE FROM auth_rate_limits WHERE window_start < ?")
    .bind(new Date(now.getTime() - 7 * 86_400_000).toISOString()).run();
  await claimCooldown(`phone-cooldown:${phoneHash}`, now);
  await claimHourly(`phone-hour:${phoneHash}:${Math.floor(now.getTime() / HOUR_MS)}`, now, 5);
  await claimHourly(`ip-hour:${ipHash}:${Math.floor(now.getTime() / HOUR_MS)}`, now, 20);

  const id = crypto.randomUUID();
  const code = localMode ? getRuntimeEnv().SMS_DEV_CODE! : generateCode();
  await getD1().prepare(`
    INSERT INTO sms_challenges (id, phone_hash, code_hash, expires_at, attempts, created_at, sent_at)
    VALUES (?, ?, ?, ?, 0, ?, ?)
  `).bind(
    id,
    phoneHash,
    await hashCode(id, code),
    new Date(now.getTime() + CODE_LIFETIME_MS).toISOString(),
    now.toISOString(),
    now.toISOString(),
  ).run();
  try {
    if (!localMode) await sendAliyunCode(phone, code);
  } catch {
    await getD1().prepare("DELETE FROM sms_challenges WHERE id = ?").bind(id).run();
    throw new ApiError(503, "SMS_SEND_FAILED", "验证码暂时无法发送，请稍后再试。");
  }
}

function isLocalTestMode(request: Request): boolean {
  if (getRuntimeEnv().SMS_MODE !== "local") return false;
  const code = getRuntimeEnv().SMS_DEV_CODE;
  if (!code || !/^\d{6}$/.test(code)) {
    throw new ApiError(503, "SMS_NOT_CONFIGURED", "本地短信测试码尚未配置。");
  }
  const hostname = new URL(request.url).hostname.toLowerCase();
  return typeof process !== "undefined" && process.env.NODE_ENV === "development"
    && ["localhost", "127.0.0.1", "[::1]"].includes(hostname);
}

export async function verifyCode(phone: string, code: unknown): Promise<string> {
  if (!isAllowedPhone(phone) || typeof code !== "string" || !/^\d{6}$/.test(code)) {
    throw invalidCode();
  }
  await ensureDatabase();
  const phoneHash = await hashPhone(phone);
  const challenge = await getD1().prepare(`
    SELECT id, expires_at, consumed_at, attempts FROM sms_challenges
    WHERE phone_hash = ? ORDER BY created_at DESC LIMIT 1
  `).bind(phoneHash).first<{
    id: string;
    expires_at: string;
    consumed_at: string | null;
    attempts: number;
  }>();
  const now = new Date().toISOString();
  if (!challenge || challenge.consumed_at || challenge.expires_at <= now || challenge.attempts >= 5) {
    throw invalidCode();
  }
  const codeHash = await hashCode(challenge.id, code);
  const consumed = await getD1().prepare(`
    UPDATE sms_challenges SET consumed_at = ?
    WHERE id = ? AND code_hash = ? AND consumed_at IS NULL
      AND expires_at > ? AND attempts < 5
  `).bind(now, challenge.id, codeHash, now).run();
  if ((consumed.meta.changes ?? 0) !== 1) {
    await getD1().prepare(`
      UPDATE sms_challenges SET attempts = attempts + 1
      WHERE id = ? AND consumed_at IS NULL AND expires_at > ? AND attempts < 5
    `).bind(challenge.id, now).run();
    throw invalidCode();
  }
  const last4 = phone.slice(-4);
  const userId = crypto.randomUUID();
  await getD1().prepare(`
    INSERT INTO app_users (id, phone_hash, phone_last4, display_name, created_at, updated_at)
    VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(phone_hash) DO NOTHING
  `).bind(userId, phoneHash, last4, `手机号用户 ${last4}`, now, now).run();
  const user = await getD1().prepare("SELECT id FROM app_users WHERE phone_hash = ?")
    .bind(phoneHash).first<{ id: string }>();
  if (!user) throw new Error("Authenticated user could not be initialized");
  return user.id;
}

export async function hashPhone(phone: string): Promise<string> {
  return hmacHex(requiredPepper(), phone);
}

export function generateCode(): string {
  const max = 0x1_0000_0000;
  const limit = max - (max % 1_000_000);
  let value: number;
  do {
    value = crypto.getRandomValues(new Uint32Array(1))[0];
  } while (value >= limit);
  return String(value % 1_000_000).padStart(6, "0");
}

async function claimCooldown(key: string, now: Date): Promise<void> {
  const result = await getD1().prepare(`
    INSERT INTO auth_rate_limits (key, window_start, count) VALUES (?, ?, 1)
    ON CONFLICT(key) DO UPDATE SET window_start = excluded.window_start, count = 1
    WHERE auth_rate_limits.window_start <= ?
  `).bind(key, now.toISOString(), new Date(now.getTime() - COOLDOWN_MS).toISOString()).run();
  if ((result.meta.changes ?? 0) !== 1) throw rateLimited();
}

async function claimHourly(key: string, now: Date, limit: number): Promise<void> {
  const result = await getD1().prepare(`
    INSERT INTO auth_rate_limits (key, window_start, count) VALUES (?, ?, 1)
    ON CONFLICT(key) DO UPDATE SET count = auth_rate_limits.count + 1
    WHERE auth_rate_limits.count < ?
  `).bind(key, now.toISOString(), limit).run();
  if ((result.meta.changes ?? 0) !== 1) throw rateLimited();
}

function requiredPepper(): string {
  const secret = getRuntimeEnv().PHONE_HASH_PEPPER;
  if (!secret || new TextEncoder().encode(secret).length < 32) {
    throw new ApiError(503, "AUTH_NOT_CONFIGURED", "手机号登录尚未配置。");
  }
  return secret;
}

async function hashCode(id: string, code: string): Promise<string> {
  return hmacHex(requiredSessionSecret(), `${id}:${code}`);
}

function requiredSessionSecret(): string {
  const secret = getRuntimeEnv().SESSION_SECRET;
  if (!secret || new TextEncoder().encode(secret).length < 32) {
    throw new ApiError(503, "AUTH_NOT_CONFIGURED", "手机号登录尚未配置。");
  }
  return secret;
}

async function hmacHex(key: string, value: string): Promise<string> {
  const encoder = new TextEncoder();
  const cryptoKey = await crypto.subtle.importKey("raw", encoder.encode(key), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const signature = new Uint8Array(await crypto.subtle.sign("HMAC", cryptoKey, encoder.encode(value)));
  return Array.from(signature, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

function invalidCode(): ApiError {
  return new ApiError(422, "INVALID_CODE", INVALID_CODE);
}

function rateLimited(): ApiError {
  return new ApiError(429, "AUTH_RATE_LIMITED", "请求太频繁，请稍后再试。");
}
