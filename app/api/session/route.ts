import { requireAppUser } from "@/app/auth/session";
import { getRuntimeEnv } from "@/db";
import { noStoreJson, routeErrorResponse } from "@/lib/http";
import { reminderRuntimeReadiness } from "@/lib/runtime-readiness";
import { ensureUserSettings, serializeSettings } from "@/lib/users";

export const dynamic = "force-dynamic";

export async function GET(request: Request): Promise<Response> {
  try {
    const user = await requireAppUser(request);
    const settings = await ensureUserSettings(user);
    return noStoreJson({
      authenticated: true,
      user: {
        displayName: user.displayName,
        phoneLast4: user.phoneLast4,
      },
      settings: serializeSettings(settings),
      runtime: reminderRuntimeReadiness(getRuntimeEnv()),
    });
  } catch (error) {
    return routeErrorResponse(error);
  }
}
