import { authenticateOwner } from "@/app/auth/password";
import { assertSameOrigin, createSession } from "@/app/auth/session";
import { noStoreJson, readJsonObject, routeErrorResponse } from "@/lib/http";
import { ensureUserSettings } from "@/lib/users";

export const dynamic = "force-dynamic";

export async function POST(request: Request): Promise<Response> {
  try {
    assertSameOrigin(request);
    const payload = await readJsonObject(request, 1024);
    const user = await authenticateOwner(payload.password, request);
    await ensureUserSettings(user);
    const cookie = await createSession(user.userId);
    return noStoreJson({ authenticated: true }, { headers: { "Set-Cookie": cookie } });
  } catch (error) {
    return routeErrorResponse(error);
  }
}
