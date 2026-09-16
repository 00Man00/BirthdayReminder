import { AppAuthenticationError } from "@/app/auth/session";

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly details?: string[];

  constructor(
    status: number,
    code: string,
    message: string,
    details?: string[],
  ) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

export function jsonError(
  status: number,
  code: string,
  message: string,
  details?: string[],
): Response {
  return Response.json(
    {
      error: message,
      code,
      ...(details && details.length > 0 ? { details } : {}),
    },
    { status, headers: { "Cache-Control": "no-store" } },
  );
}

export function routeErrorResponse(error: unknown): Response {
  if (error instanceof AppAuthenticationError) {
    return Response.json(
      {
        authenticated: false,
        error: "请先登录后再使用生日提醒。",
        code: "UNAUTHENTICATED",
      },
      { status: 401, headers: { "Cache-Control": "no-store" } },
    );
  }
  if (error instanceof ApiError) {
    return jsonError(error.status, error.code, error.message, error.details);
  }

  console.error("Birthday Reminder API error", error);
  return jsonError(500, "INTERNAL_ERROR", "服务暂时不可用，请稍后再试。");
}

export async function readJsonObject(
  request: Request,
  maxBytes?: number,
): Promise<Record<string, unknown>> {
  let value: unknown;
  try {
    value = maxBytes === undefined
      ? await request.json()
      : JSON.parse(await readLimitedBody(request, maxBytes));
  } catch (error) {
    if (error instanceof ApiError) throw error;
    throw new ApiError(400, "INVALID_JSON", "请求内容不是有效的 JSON。");
  }
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new ApiError(400, "INVALID_JSON", "请求内容必须是 JSON 对象。");
  }
  return value as Record<string, unknown>;
}

async function readLimitedBody(request: Request, maxBytes: number): Promise<string> {
  const declaredLength = Number(request.headers.get("content-length"));
  if (declaredLength > maxBytes) {
    throw new ApiError(413, "REQUEST_TOO_LARGE", "导入文件超过大小限制。");
  }
  const reader = request.body?.getReader();
  if (!reader) return "";
  const chunks: Uint8Array[] = [];
  let total = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > maxBytes) {
      await reader.cancel();
      throw new ApiError(413, "REQUEST_TOO_LARGE", "导入文件超过大小限制。");
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return new TextDecoder("utf-8", { fatal: true }).decode(bytes);
}

export function noStoreJson(body: unknown, init?: ResponseInit): Response {
  const headers = new Headers(init?.headers);
  headers.set("Cache-Control", "no-store");
  return Response.json(body, { ...init, headers });
}
