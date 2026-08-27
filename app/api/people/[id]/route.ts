import { and, eq } from "drizzle-orm";
import { requireChatGPTApiUser } from "@/app/chatgpt-auth";
import { getDb } from "@/db";
import { people } from "@/db/schema";
import { ApiError, noStoreJson, readJsonObject, routeErrorResponse } from "@/lib/http";
import {
  findOwnedPerson,
  parsePersonPayload,
  serializePerson,
  todayForTimezone,
} from "@/lib/people";
import { ensureUserSettings } from "@/lib/users";

export const dynamic = "force-dynamic";

type RouteContext = { params: Promise<{ id: string }> };

export async function GET(
  request: Request,
  context: RouteContext,
): Promise<Response> {
  try {
    const user = requireChatGPTApiUser(request);
    const settings = await ensureUserSettings(user);
    const { id } = await context.params;
    const row = await findOwnedPerson(user.userId, id);
    if (!row) throw notFound();
    return noStoreJson({
      person: serializePerson(row, todayForTimezone(settings.timezone)),
    });
  } catch (error) {
    return routeErrorResponse(error);
  }
}

export async function PUT(
  request: Request,
  context: RouteContext,
): Promise<Response> {
  try {
    const user = requireChatGPTApiUser(request);
    const settings = await ensureUserSettings(user);
    const { id } = await context.params;
    const current = await findOwnedPerson(user.userId, id);
    if (!current) throw notFound();
    const payload = await readJsonObject(request);
    const values = parsePersonPayload(payload, current);
    const [row] = await getDb()
      .update(people)
      .set({ ...values, updatedAt: new Date().toISOString() })
      .where(and(eq(people.id, id), eq(people.userId, user.userId)))
      .returning();
    if (!row) throw notFound();
    return noStoreJson({
      person: serializePerson(row, todayForTimezone(settings.timezone)),
    });
  } catch (error) {
    return routeErrorResponse(error);
  }
}

export async function DELETE(
  request: Request,
  context: RouteContext,
): Promise<Response> {
  try {
    const user = requireChatGPTApiUser(request);
    await ensureUserSettings(user);
    const { id } = await context.params;
    const [deleted] = await getDb()
      .delete(people)
      .where(and(eq(people.id, id), eq(people.userId, user.userId)))
      .returning({ id: people.id });
    if (!deleted) throw notFound();
    return noStoreJson({ deleted: true });
  } catch (error) {
    return routeErrorResponse(error);
  }
}

function notFound(): ApiError {
  return new ApiError(404, "NOT_FOUND", "没有找到这个人物。");
}
