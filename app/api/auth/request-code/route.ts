import { normalizePhone, requestCode } from "@/app/auth/phone";
import { assertSameOrigin } from "@/app/auth/session";
import { ApiError, noStoreJson, readJsonObject, routeErrorResponse } from "@/lib/http";

export const dynamic = "force-dynamic";

export async function POST(request: Request): Promise<Response> {
  try {
    assertSameOrigin(request);
    const payload = await readJsonObject(request, 512);
    const phone = normalizePhone(payload.phone);
    if (!phone) throw new ApiError(422, "INVALID_PHONE", "请输入有效的中国大陆手机号。");
    await requestCode(phone, request);
    return noStoreJson({ sent: true }, { status: 202 });
  } catch (error) {
    return routeErrorResponse(error);
  }
}
