import { normalizePhone, verifyCode } from "@/app/auth/phone";
import { assertSameOrigin, createSession } from "@/app/auth/session";
import { ApiError, noStoreJson, readJsonObject, routeErrorResponse } from "@/lib/http";
import { ensureUserSettings } from "@/lib/users";

export const dynamic = "force-dynamic";

export async function POST(request: Request): Promise<Response> {
  try {
    assertSameOrigin(request);
    const payload = await readJsonObject(request, 512);
    const phone = normalizePhone(payload.phone);
    if (!phone) throw new ApiError(422, "INVALID_CODE", "验证码无效或已过期。");
    const userId = await verifyCode(phone, payload.code);
    await ensureUserSettings({ userId, displayName: `手机号用户 ${phone.slice(-4)}`, email: "" });
    const cookie = await createSession(userId);
    return noStoreJson({ authenticated: true }, { headers: { "Set-Cookie": cookie } });
  } catch (error) {
    return routeErrorResponse(error);
  }
}
