import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

import { constantTimePasswordMatch } from "../lib/secure-compare.ts";

const root = new URL("../", import.meta.url);

test("访问口令使用固定长度摘要比较", async () => {
  const key = "session-secret-with-at-least-thirty-two-bytes";
  assert.equal(await constantTimePasswordMatch("correct horse", "correct horse", key), true);
  assert.equal(await constantTimePasswordMatch("correct horse", "wrong horse", key), false);
});

test("认证入口只保留单用户口令登录", async () => {
  const login = await readFile(new URL("app/api/auth/login/route.ts", root), "utf8");
  assert.match(login, /authenticateOwner\(payload\.password, request\)/);
  await assert.rejects(readFile(new URL("app/api/auth/request-code/route.ts", root), "utf8"));
  await assert.rejects(readFile(new URL("app/api/auth/verify-code/route.ts", root), "utf8"));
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
