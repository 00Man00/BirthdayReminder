import { requireChatGPTApiUser } from "@/app/chatgpt-auth";
import { noStoreJson, routeErrorResponse } from "@/lib/http";
import { ensureUserSettings, serializeSettings } from "@/lib/users";

export const dynamic = "force-dynamic";

export async function GET(request: Request): Promise<Response> {
  try {
    const user = requireChatGPTApiUser(request);
    const settings = await ensureUserSettings(user);
    return noStoreJson({
      authenticated: true,
      user: {
        displayName: settings.displayName,
        email: settings.email,
      },
      settings: serializeSettings(settings),
    });
  } catch (error) {
    return routeErrorResponse(error);
  }
}
