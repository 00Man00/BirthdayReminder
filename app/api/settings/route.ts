import { requireAppUser } from "@/app/auth/session";
import { noStoreJson, readJsonObject, routeErrorResponse } from "@/lib/http";
import {
  ensureUserSettings,
  serializeSettings,
  updateUserSettings,
} from "@/lib/users";

export const dynamic = "force-dynamic";

export async function GET(request: Request): Promise<Response> {
  try {
    const user = await requireAppUser(request);
    const settings = await ensureUserSettings(user);
    return noStoreJson({ settings: serializeSettings(settings) });
  } catch (error) {
    return routeErrorResponse(error);
  }
}

export async function PUT(request: Request): Promise<Response> {
  try {
    const user = await requireAppUser(request);
    const payload = await readJsonObject(request);
    const settings = await updateUserSettings(user, payload);
    return noStoreJson({ settings: serializeSettings(settings) });
  } catch (error) {
    return routeErrorResponse(error);
  }
}
