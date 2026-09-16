import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

import { canonicalizeQuery, signAliyunRequest } from "../lib/aliyun-signature.ts";
import { normalizePhone } from "../lib/phone-number.ts";

const root = new URL("../", import.meta.url);

test("中国大陆手机号只接受有效号码并规范化成 E.164", () => {
  assert.equal(normalizePhone("13900001234"), "+8613900001234");
  assert.equal(normalizePhone("+86 139-0000-1234"), "+8613900001234");
  assert.equal(normalizePhone("008613900001234"), "+8613900001234");
  assert.equal(normalizePhone("12900001234"), null);
  assert.equal(normalizePhone("139000012345"), null);
  assert.equal(normalizePhone("+1 202 555 0143"), null);
});

test("阿里云 ACS3 签名与官方校验向量一致", async () => {
  const canonicalQuery = canonicalizeQuery({
    RegionId: "cn-shanghai",
    ImageId: "win2019_1809_x64_dtc_zh-cn_40G_alibase_20230811.vhd",
  });
  assert.equal(canonicalQuery,
    "ImageId=win2019_1809_x64_dtc_zh-cn_40G_alibase_20230811.vhd&RegionId=cn-shanghai");
  const authorization = await signAliyunRequest({
    accessKeyId: "YourAccessKeyId",
    accessKeySecret: "YourAccessKeySecret",
    host: "ecs.cn-shanghai.aliyuncs.com",
    action: "RunInstances",
    version: "2014-05-26",
    date: "2023-10-26T10:22:32Z",
    nonce: "3156853299f313e23d1673dc12e1703d",
    canonicalQuery,
  });
  assert.equal(authorization,
    "ACS3-HMAC-SHA256 Credential=YourAccessKeyId,SignedHeaders=host;x-acs-action;x-acs-content-sha256;x-acs-date;x-acs-signature-nonce;x-acs-version,Signature=06563a9e1b43f5dfe96b81484da74bceab24a1d853912eee15083a6f0f3283c0");
});

test("每个生日资料 API 都只从应用会话取得身份", async () => {
  const paths = [
    "app/api/session/route.ts",
    "app/api/people/route.ts",
    "app/api/people/[id]/route.ts",
    "app/api/settings/route.ts",
    "app/api/import/route.ts",
    "app/api/export/route.ts",
    "app/api/test-email/route.ts",
  ];
  for (const path of paths) {
    const source = await readFile(new URL(path, root), "utf8");
    assert.match(source, /await requireAppUser\(request\)/, path);
    assert.doesNotMatch(source, /requireChatGPTApiUser|local-development-user/, path);
  }
});
