import { ensureDatabase, getD1 } from "@/db";

const COOKIE_NAME = "niannian_session";
const SESSION_DAYS = 30;

export type AppUser = {
  userId: string;
  displayName: string;
  email: string;
  phoneLast4: string;
};

export class AppAuthenticationError extends Error {
  constructor() {
    super("Authentication required");
    this.name = "AppAuthenticationError";
  }
}

export async function requireAppUser(request: Request): Promise<AppUser> {
  assertSameOrigin(request);
  const user = await getAppUser(request);
  if (!user) throw new AppAuthenticationError();
  return user;
}

export async function getAppUser(request: Request): Promise<AppUser | null> {
  const token = readSessionToken(request);
  if (!token || !/^[a-f0-9]{64}$/.test(token)) return null;
  await ensureDatabase();
  const tokenHash = await sha256Hex(token);
  const row = await getD1().prepare(`
    SELECT u.id AS user_id, u.display_name, u.phone_last4
    FROM auth_sessions s JOIN app_users u ON u.id = s.user_id
    WHERE s.token_hash = ? AND s.revoked_at IS NULL AND s.expires_at > ?
    LIMIT 1
  `).bind(tokenHash, new Date().toISOString()).first<{
    user_id: string;
    display_name: string;
    phone_last4: string;
  }>();
  if (!row) return null;
  return {
    userId: row.user_id,
    displayName: row.display_name,
    email: "",
    phoneLast4: row.phone_last4,
  };
}

export async function createSession(userId: string): Promise<string> {
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  const token = hex(bytes);
  const now = new Date();
  const expires = new Date(now.getTime() + SESSION_DAYS * 86_400_000);
  await getD1().prepare(`
    INSERT INTO auth_sessions (id, user_id, token_hash, expires_at, created_at)
    VALUES (?, ?, ?, ?, ?)
  `).bind(crypto.randomUUID(), userId, await sha256Hex(token), expires.toISOString(), now.toISOString()).run();
  return `${COOKIE_NAME}=${token}; HttpOnly; Secure; SameSite=Lax; Path=/; Max-Age=${SESSION_DAYS * 86_400}`;
}

export async function revokeSession(request: Request): Promise<void> {
  const token = readSessionToken(request);
  if (!token || !/^[a-f0-9]{64}$/.test(token)) return;
  await getD1().prepare(`
    UPDATE auth_sessions SET revoked_at = ? WHERE token_hash = ? AND revoked_at IS NULL
  `).bind(new Date().toISOString(), await sha256Hex(token)).run();
}

export async function revokeAllSessions(userId: string): Promise<void> {
  await getD1().prepare(`
    UPDATE auth_sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL
  `).bind(new Date().toISOString(), userId).run();
}

export function clearSessionCookie(): string {
  return `${COOKIE_NAME}=; HttpOnly; Secure; SameSite=Lax; Path=/; Max-Age=0`;
}

export function assertSameOrigin(request: Request): void {
  const origin = request.headers.get("origin");
  const fetchSite = request.headers.get("sec-fetch-site");
  if ((origin && origin !== new URL(request.url).origin) || fetchSite === "cross-site") {
    throw new AppAuthenticationError();
  }
}

function readSessionToken(request: Request): string | null {
  const cookie = request.headers.get("cookie") ?? "";
  for (const item of cookie.split(";")) {
    const [name, ...value] = item.trim().split("=");
    if (name === COOKIE_NAME) return value.join("=");
  }
  return null;
}

async function sha256Hex(value: string): Promise<string> {
  return hex(new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value))));
}

function hex(bytes: Uint8Array): string {
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}
