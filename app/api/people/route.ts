import { desc } from "drizzle-orm";
import { requireChatGPTApiUser } from "@/app/chatgpt-auth";
import { getDb } from "@/db";
import { people } from "@/db/schema";
import { noStoreJson, readJsonObject, routeErrorResponse } from "@/lib/http";
import {
  listOwnedPeople,
  parsePersonPayload,
  serializePeople,
  serializePerson,
  todayForTimezone,
} from "@/lib/people";
import { ensureUserSettings } from "@/lib/users";

export const dynamic = "force-dynamic";

export async function GET(request: Request): Promise<Response> {
  try {
    const user = requireChatGPTApiUser(request);
    const settings = await ensureUserSettings(user);
    const rows = await listOwnedPeople(user.userId);
    const today = todayForTimezone(settings.timezone);
    return noStoreJson({ people: serializePeople(rows, today) });
  } catch (error) {
    return routeErrorResponse(error);
  }
}

export async function POST(request: Request): Promise<Response> {
  try {
    const user = requireChatGPTApiUser(request);
    const settings = await ensureUserSettings(user);
    const payload = await readJsonObject(request);
    const values = parsePersonPayload(payload);
    const now = new Date().toISOString();
    const [row] = await getDb()
      .insert(people)
      .values({
        id: crypto.randomUUID(),
        userId: user.userId,
        ...values,
        createdAt: now,
        updatedAt: now,
      })
      .returning();
    if (!row) throw new Error("Person insert failed");

    return noStoreJson(
      {
        person: serializePerson(row, todayForTimezone(settings.timezone)),
      },
      { status: 201 },
    );
  } catch (error) {
    return routeErrorResponse(error);
  }
}
