import { ChatGPTAuthenticationError } from "@/app/chatgpt-auth";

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
    { status },
  );
}

export function routeErrorResponse(error: unknown): Response {
  if (error instanceof ChatGPTAuthenticationError) {
    return Response.json(
      {
        authenticated: false,
        error: "请先登录后再使用生日提醒。",
        code: "UNAUTHENTICATED",
      },
      { status: 401 },
    );
  }
  if (error instanceof ApiError) {
    return jsonError(error.status, error.code, error.message, error.details);
  }

  console.error("Birthday Reminder API error", error);
  return jsonError(500, "INTERNAL_ERROR", "服务暂时不可用，请稍后再试。");
}

export async function readJsonObject(request: Request): Promise<Record<string, unknown>> {
  let value: unknown;
  try {
    value = await request.json();
  } catch {
    throw new ApiError(400, "INVALID_JSON", "请求内容不是有效的 JSON。");
  }
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new ApiError(400, "INVALID_JSON", "请求内容必须是 JSON 对象。");
  }
  return value as Record<string, unknown>;
}

export function noStoreJson(body: unknown, init?: ResponseInit): Response {
  const headers = new Headers(init?.headers);
  headers.set("Cache-Control", "no-store");
  return Response.json(body, { ...init, headers });
}
