import { assertSameOrigin, clearSessionCookie, revokeSession } from "@/app/auth/session";
import { noStoreJson, routeErrorResponse } from "@/lib/http";

export const dynamic = "force-dynamic";

export async function POST(request: Request): Promise<Response> {
  try {
    assertSameOrigin(request);
    await revokeSession(request);
    return noStoreJson({ authenticated: false }, { headers: { "Set-Cookie": clearSessionCookie() } });
  } catch (error) {
    return routeErrorResponse(error);
  }
}
