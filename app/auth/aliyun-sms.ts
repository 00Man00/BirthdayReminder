import { getRuntimeEnv } from "@/db";
import { ApiError } from "@/lib/http";
import { canonicalizeQuery, signAliyunRequest } from "@/lib/aliyun-signature";

const HOST = "dysmsapi.aliyuncs.com";
const ACTION = "SendSms";
const VERSION = "2017-05-25";
const EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

export function validateAliyunConfig(): void {
  const config = getRuntimeEnv();
  if (!config.ALIYUN_ACCESS_KEY_ID || !config.ALIYUN_ACCESS_KEY_SECRET ||
      !config.ALIYUN_SMS_SIGN_NAME || !config.ALIYUN_SMS_TEMPLATE_CODE) {
    throw new ApiError(503, "SMS_NOT_CONFIGURED", "短信服务尚未配置。");
  }
}

export async function sendAliyunCode(phone: string, code: string): Promise<void> {
  validateAliyunConfig();
  const config = getRuntimeEnv();
  const query = {
    PhoneNumbers: phone,
    SignName: config.ALIYUN_SMS_SIGN_NAME!,
    TemplateCode: config.ALIYUN_SMS_TEMPLATE_CODE!,
    TemplateParam: JSON.stringify({ code }),
  };
  const date = new Date().toISOString().replace(/\.\d{3}Z$/, "Z");
  const nonce = crypto.randomUUID();
  const canonicalQuery = canonicalizeQuery(query);
  const authorization = await signAliyunRequest({
    accessKeyId: config.ALIYUN_ACCESS_KEY_ID!,
    accessKeySecret: config.ALIYUN_ACCESS_KEY_SECRET!,
    host: HOST,
    action: ACTION,
    version: VERSION,
    date,
    nonce,
    canonicalQuery,
  });
  const response = await fetch(`https://${HOST}/?${canonicalQuery}`, {
    method: "POST",
    headers: {
      Authorization: authorization,
      "x-acs-action": ACTION,
      "x-acs-version": VERSION,
      "x-acs-date": date,
      "x-acs-signature-nonce": nonce,
      "x-acs-content-sha256": EMPTY_SHA256,
      Accept: "application/json",
    },
    signal: AbortSignal.timeout(10_000),
  });
  const result = await response.json().catch(() => null) as { Code?: string } | null;
  if (!response.ok || result?.Code !== "OK") {
    // Alibaba Cloud error bodies can contain request details. Never log them.
    throw new Error("Alibaba Cloud SMS delivery failed");
  }
}
