import { requireAppUser } from "@/app/auth/session";
import { noStoreJson, routeErrorResponse } from "@/lib/http";

export const dynamic = "force-dynamic";

export async function GET(request: Request): Promise<Response> {
  try {
    const user = await requireAppUser(request);
    return noStoreJson({ authenticated: true, user: {
      displayName: user.displayName,
      phoneLast4: user.phoneLast4,
    } });
  } catch (error) {
    return routeErrorResponse(error);
  }
}
