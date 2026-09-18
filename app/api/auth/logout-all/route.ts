import { clearSessionCookie, requireAppUser, revokeAllSessions } from "@/app/auth/session";
import { noStoreJson, routeErrorResponse } from "@/lib/http";

export const dynamic = "force-dynamic";

export async function POST(request: Request): Promise<Response> {
  try {
    const user = await requireAppUser(request);
    await revokeAllSessions(user.userId);
    return noStoreJson({ authenticated: false }, { headers: { "Set-Cookie": clearSessionCookie() } });
  } catch (error) {
    return routeErrorResponse(error);
  }
}
