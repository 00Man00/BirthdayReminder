# 念念 BirthdayReminder：Android APK 技术方案

> 状态：原始方案；认证代码已在 `codex/android-apk-auth` 开发，尚未部署
> 目标读者：接手开发的 AI / 开发者
> 项目根目录：`E:\my_project\BirthdayReminder`

> **实施路线更新（2026-09-15）：**原计划使用 Capacitor `server.url` 加载线上网站；[Capacitor 官方配置说明](https://capacitorjs.com/docs/config)明确该选项只面向 live reload，不适合生产。使用者优先要求可在 Android 手机安装、运行，因此实施改为原生 Android WebView 壳，仍复用现有 Vinext 站点。容器、构建及交付以 [Android 实施说明](ANDROID_APP_IMPLEMENTATION.md)为准；下文 Capacitor 章节保留为原计划记录。

## 1. 目标与推荐结论

把现有的「念念 · BirthdayReminder」做成仅供本人使用的 Android APK，并继续使用现在的服务端来保存资料与发送定时邮件。

**推荐路线：Capacitor Android 壳 + 现有 React/Vinext 网站 + 独立的手机号验证码登录。**

APK 只负责以原生全屏窗口打开应用；人物、农历计算、D1 数据库、邮件提醒和定时任务仍在服务端运行。这样不需要重写业务界面或提醒算法，网页和 APK 访问同一份数据。

不要采用“把 APK WebView 直接打开当前私有 Sites，并沿用 ChatGPT 登录”的方案。当前身份依赖 OpenAI Sites 注入的 `oai-authenticated-user-*` 请求头；普通 APK 并不能可靠地获得这些头。需要把身份层替换成应用自己的登录体系。

## 2. 当前项目现状

| 项目 | 当前实现 | APK 方案中的处理 |
| --- | --- | --- |
| 前端 | React 19 + Vinext，页面已适配手机 | 原样复用，必要时补少量移动端样式 |
| 服务端 | Vinext App Router，部署到 OpenAI Sites / Cloudflare Worker | 原样保留 API 与业务逻辑 |
| 数据库 | Cloudflare D1 + Drizzle | 保留；新增认证相关表和迁移 |
| 人物资料 | `people` 表按 `user_id` 隔离 | 保留隔离方式，但用户 ID 改由手机号登录产生 |
| 自动提醒 | GitHub Actions 调用 `/api/jobs/reminders`，通过 Resend 发邮件 | 不变 |
| 当前登录 | `app/chatgpt-auth.ts` 读取 OpenAI 注入请求头 | 替换为自建会话认证 |
| 网站访问限制 | Sites 私有访问 + ChatGPT 登录 | 改为公开可打开、但业务 API 必须登录；数据仍受会话鉴权保护 |

关键文件：

- `app/chatgpt-auth.ts`：当前认证实现，需替换或重构。
- `app/api/session/route.ts`：当前会话接口，需改为读取应用会话。
- `app/api/people/*`、`app/api/settings/*`、`app/api/import/*`、`app/api/export/*`：必须统一使用新认证。
- `db/schema.ts`：新增认证表。
- `drizzle/`：只新增迁移，绝不改写已执行的迁移。
- `worker/index.ts`：通常不用改；除非认证实现需要额外 Worker handler。

## 3. 范围与非目标

### 本期包含

1. 可安装的 Android APK，图标、应用名称、启动页、全屏体验。
2. 手机号 + 短信验证码登录；同一手机号在网页和 APK 中看到同一份数据。
3. 登录后新增、编辑、删除、导入和导出生日资料。
4. 保持现有邮件提醒、定时任务、农历规则和资料隔离。
5. 完整的登录、断网、验证码错误、会话过期等基本提示。

### 本期不包含

1. 原生 Kotlin/Jetpack Compose 重写界面。
2. Android 系统推送通知。当前提醒渠道仍是邮件；以后可单独增加 FCM。
3. 多账号协作、通讯录同步、支付或应用商店上架。
4. iOS App。

## 4. 总体架构

```text
Android APK（Capacitor WebView）
             │ HTTPS
             ▼
念念 Web 应用（React / Vinext / OpenAI Sites）
             │  HttpOnly 会话 Cookie
             ▼
认证 API ── 短信服务商
             │
             ▼
业务 API ─────────────────► Cloudflare D1
             │                    │
             └────────────────────┘
                    人物、设置、登录身份

GitHub Actions ──受保护的 Cron API──► 邮件扫描 ──► Resend ──► 邮箱
```

### 数据流

1. 用户在 APK 输入手机号，前端请求“发送验证码”。
2. 服务端完成频率限制、风控校验后，调用短信服务商。
3. 用户输入验证码；服务端验证成功，创建或查找本地用户，并写入安全会话 Cookie。
4. 后续 API 由 Cookie 识别用户；服务端从会话确定 `userId`，不接受客户端声称的用户 ID。
5. 现有 `people.user_id`、`user_settings.user_id` 继续按这个 `userId` 查询，网页与 APK 自动同步。

## 5. 技术选型

### 5.1 APK 容器：Capacitor（确定）

使用 Capacitor 7（或接手时稳定的最新兼容版本）创建 Android 工程。

原因：

- 对现有 React 项目侵入小；不会复制或重写界面。
- 可以把站点作为远程地址加载，网页更新后无需每次重新发 APK。
- 后续如需文件导入导出、通知、分享或相机，可逐步接 Capacitor 插件。
- 可用 Android Studio 生成调试 APK 和签名 Release APK。

不推荐纯 WebView 手写 Android 工程：初期似乎更少文件，但文件选择、返回键、外链、Cookie、错误页与后续原生能力都要自己维护。

### 5.2 认证：自建会话 + 手机号短信验证码（确定）

应用层采用服务端 Session，不在浏览器本地保存长期 Token：

- 验证成功后生成高熵、随机、不透明的 session token。
- 数据库存储 token 的 SHA-256 哈希，客户端仅收到原 token。
- 用 `Set-Cookie` 写入 `HttpOnly; Secure; SameSite=Lax; Path=/` Cookie。
- 会话有效期建议 30 天；提供“退出当前设备”。
- 每个写接口从服务端 session 获得用户 ID；不要从请求 body/query 获取归属 ID。

对于“仅自己用”的首版，可以限制为**一个预先配置的手机号白名单**：即便短信服务商遭滥用，也不会注册出陌生帐号。白名单放在 Sites 环境变量 `ALLOWED_PHONE_NUMBERS`（逗号分隔 E.164 格式），不要提交进 Git。

### 5.3 短信服务商（实施前必须确认）

接手者须在实现前让使用者选择并提供账户/模板。推荐按主要使用地区选：

| 使用地区 | 候选 | 注意事项 |
| --- | --- | --- |
| 中国大陆 | 阿里云短信或腾讯云短信 | 需实名认证、签名和验证码模板审核；这通常是短信上线最慢的环节 |
| 其他地区 / 全球 | Twilio Verify、Vonage Verify 等 | 留意国家覆盖、单价、预付费与短信到达率 |

不要自己“生成验证码然后经普通短信 API 发送”而缺少频控；优先使用服务商的 Verify 类产品，或在服务端严格实现挑战记录、限流、过期与消耗逻辑。

### 5.4 部署与访问（确定）

由于 APK 不能通过 ChatGPT/Sites 的私有访问门禁获得身份，应用站点需要设为“可公开访问”。这不意味着资料公开：页面可被打开，但未登录用户不能读取或写入任何生日数据，所有 API 都需应用会话认证。

保留以下机密在 Sites 环境变量 / Secret 中：

| 环境变量 | 用途 | 属性 |
| --- | --- | --- |
| `SESSION_SECRET` | 会话相关签名或辅助密钥；至少 32 随机字节 | Secret |
| `PHONE_HASH_PEPPER` | 手机号哈希的服务端 pepper；至少 32 随机字节 | Secret |
| `ALLOWED_PHONE_NUMBERS` | 首版允许登录的手机号白名单 | Secret 或普通环境变量 |
| `SMS_PROVIDER` | `aliyun` / `tencent` / `twilio` 等 | 普通环境变量 |
| `SMS_*` | 服务商凭据、签名、模板参数 | Secret（非敏感标识可普通变量） |
| 既有邮件与任务变量 | `RESEND_*`、`CRON_SECRET` 等 | 按现有运维文档 |

公开后，GitHub Actions 的 `SITES_BYPASS_TOKEN` 不再是私有门禁所必需；但 `/api/jobs/reminders` 仍必须保留并验证 `CRON_SECRET`。

## 6. 认证与数据库详细设计

### 6.1 建议新增表

新增表，而不是把手机号塞进现有 `user_settings`：

| 表 | 关键字段 | 用途 |
| --- | --- | --- |
| `app_users` | `id`, `phone_hash`, `phone_last4`, `display_name`, `created_at`, `updated_at` | 应用用户；`phone_hash` 唯一 |
| `auth_sessions` | `id`, `user_id`, `token_hash`, `expires_at`, `revoked_at`, `created_at`, `last_seen_at` | 不透明会话；`token_hash` 唯一 |
| `sms_challenges` | `id`, `phone_hash`, `code_hash`, `expires_at`, `consumed_at`, `attempts`, `created_at`, `sent_at` | 验证码挑战；短期保留 |
| `auth_rate_limits`（可选） | `key`, `window_start`, `count` | 简单持久化限流；也可用 Cloudflare KV/Rate Limiting |

手机号处理原则：规范化成 E.164 格式，使用 `HMAC-SHA-256(PHONE_HASH_PEPPER, normalizedPhone)` 生成 `phone_hash`。数据库只保留末四位供界面展示；除非短信服务商的重发流程确实需要，否则不存明文手机号。

### 6.2 现有数据迁移

现在生产数据以 OpenAI Sites 的 ChatGPT `user_id` 作为所有者。新认证的用户 ID 不同，不能直接依赖旧的登录身份。

对于仅一个使用者，最安全简单的迁移流程：

1. 在旧私有站点使用原 ChatGPT 账号，执行“导出数据”。
2. 发布包含新认证的版本并完成手机号登录。
3. 使用手机号登录后，先导出空白数据作为回滚点。
4. 在应用内导入第 1 步 JSON。导入接口把所有资料写入新 `app_users.id`。
5. 核对人物数、农历/闰月配置、提醒日、邮箱、下一次生日。
6. 测试一条提醒后，再下线旧身份逻辑。

不要直接批量修改生产 D1 的 `user_id`，除非已完成可恢复的 D1 备份、暂停定时任务并由人工审查 SQL。JSON 导入对单用户迁移更稳妥。

### 6.3 API 设计

新增以下路由（名称可以等价调整）：

| 路由 | 方法 | 是否需登录 | 行为 |
| --- | --- | --- | --- |
| `/api/auth/request-code` | `POST` | 否 | 校验手机号、白名单、限流和验证码，调用短信服务 |
| `/api/auth/verify-code` | `POST` | 否 | 消耗验证码，创建/查找用户，设置 session cookie |
| `/api/auth/session` | `GET` | 是 | 返回当前用户基础资料与 session 状态 |
| `/api/auth/logout` | `POST` | 是 | 作废当前会话并清除 Cookie |
| `/api/auth/logout-all` | `POST` | 是 | 作废该用户全部会话（可选） |

现有 `/api/session` 可保留为兼容路径，内部改为调用新的 `requireAppUser(request)`。所有人物、设置、导入、导出、测试邮件 API 都必须替换 `requireChatGPTApiUser`。

**禁止：**在生产环境保留 `local-development-user` 回退身份；禁止让客户端传入 `userId` 决定数据归属；禁止把验证码、session token、手机号明文写入日志。

### 6.4 短信安全要求

- 验证码 6 位随机数字，单次有效 5 分钟；验证成功立即标记为已消耗。
- 同一手机号：60 秒内不可重发，1 小时最多 5 次；同一 IP 也应有限制。
- 同一验证码最多尝试 5 次，超过即失效。
- 错误响应统一使用“验证码无效或已过期”，避免泄露手机号是否存在。
- 在发送前接入 Cloudflare Turnstile（推荐），降低短信轰炸风险。
- 短信内容只包含验证码和有效期；不得含生日、姓名或登录链接中的会话信息。
- 调试日志只记录匿名请求 ID、结果类别和耗时。

## 7. APK 实现设计

### 7.1 项目结构建议

在仓库根目录新增 Capacitor 配置和 `android/` 工程：

```text
BirthdayReminder/
├─ app/                         # 已有 Web 前端与 API
├─ db/                          # 已有 Drizzle schema
├─ docs/
│  └─ ANDROID_APK_TECHNICAL_PLAN.md
├─ capacitor.config.ts          # 新增
├─ android/                     # Capacitor 生成，提交到 Git
└─ package.json                 # 新增 android 同步/打开/打包脚本
```

先使用 `server.url` 指向已部署的 HTTPS 站点，例如 `https://<你的站点域名>`。优点是网页修复和功能更新立即对 APK 生效；缺点是 APK 需要联网。生日资料原本就依赖服务端，因此这是符合产品性质的取舍。

`server.url` 必须是 HTTPS；Release 包不允许加载 `http://` 或不受信任证书。不要把任何 API Key、短信密钥或 Cron secret 编译进 APK。

### 7.2 Android 配置

- `appId`：使用唯一反向域名，例如 `com.yourname.niannian`；发布后不可随意变更。
- `appName`：`念念`。
- 最低 SDK：由接手时的 Capacitor 支持范围决定；优先覆盖仍在使用的 Android 版本。
- 指定应用图标、启动页、主题色 `#71525f`，状态栏与导航栏适配。
- Android 返回键：先关闭弹窗/返回 WebView 历史；在首页时提示“再按一次退出”。
- 外部链接（隐私政策、短信服务商说明等）用系统浏览器打开，不留在不受控 WebView。
- 文件导入：验证 Android 文件选择器能够选择 JSON；导出应交给系统下载/分享能力，不能假设 WebView 下载行为和 Chrome 一致。

### 7.3 Cookie 与 WebView 验收点

Cookie 是 APK 保持登录的关键。必须在真实 Android 设备验证：

1. 验证码成功后，重启 App 仍登录。
2. 清除 App 数据后，必须回到登录页。
3. 退出登录后，旧 Cookie 不能继续读取 API。
4. 站点打开和 API 请求均在同一 HTTPS 域名，Cookie 正常随请求发送。
5. Android System WebView / Chrome 更新后仍能登录。

如果远程站点在 WebView 上遇到 Cookie 策略问题，优先让站点和 API 同域，并使用 `SameSite=Lax`；不要为了图省事改用在 JavaScript 可读的长期 Bearer Token。

## 8. 分阶段实施计划

### 阶段 A：准备与基线（约半天）

1. 新建分支，例如 `codex/android-apk-auth`。
2. 运行 `npm ci`、`npm run lint`、`npm test`，记录当前通过状态。
3. 在旧站点导出 JSON 备份，并保存在受保护位置。
4. 选择短信服务商，完成账户、实名、签名/模板和 API 凭据准备。
5. 生成 `SESSION_SECRET`、`PHONE_HASH_PEPPER`、`CRON_SECRET` 等随机 Secret，放入 Sites/GitHub Secret 管理；不写入文件。

**完成标准：**当前网站功能正常，存在可恢复备份，短信服务商可向测试手机号发送验证码。

### 阶段 B：抽象与实现应用认证（约 1–2 天）

1. 建立 `app/auth/`（或同等目录），定义 `AppUser` 和 `requireAppUser(request)`。
2. 新增 Drizzle schema 与迁移，实施 `app_users`、`auth_sessions`、`sms_challenges`。
3. 实现请求验证码、验证验证码、获取会话、退出登录 API。
4. 将所有业务 API 从 `requireChatGPTApiUser` 改为新认证函数。
5. 把前端 `SignInScreen` 改为手机号 + 验证码双步骤界面；处理加载、倒计时、错误与重新发送。
6. 删除或隔离 ChatGPT 登录链接与路由依赖；生产代码不应再调用 `/signin-with-chatgpt`。
7. 为认证和授权增加单元/路由测试。

**完成标准：**浏览器中可用白名单手机号登录；未登录访问任意数据 API 得到 401；不同测试帐号互相不能读取资料。

### 阶段 C：部署与单用户数据迁移（约半天）

1. 保存并部署含迁移的新版本；确认 D1 迁移已应用。
2. 在 Sites 设置短信/会话 Secrets，重新部署使环境变量生效。
3. 将站点访问设置为公开，同时确认页面及每个 API 的登录拦截有效。
4. 用手机号登录，导入阶段 A 的 JSON。
5. 人工核对数据并测试设置、导出、测试邮件。
6. 手动运行一次 GitHub Actions，确认 `CRON_SECRET` 保护仍在且提醒没有重复发送。

**完成标准：**浏览器中的手机号帐号能正常使用；原数据已迁入且任务可运行。

### 阶段 D：Capacitor APK（约 0.5–1 天）

1. 安装 Capacitor 依赖、初始化 Android 工程、写入 `server.url`。
2. 配置图标、名称、深色/浅色系统栏与返回键。
3. 处理外链、文件导入、JSON 导出下载/分享。
4. 用 Android Studio 在真机运行，完成第 7.3 节 Cookie 验收。
5. 生成签名 Release APK，记录签名文件和密码的受控保管位置；不要提交 keystore 或密码。

**完成标准：**在目标手机上安装成功，能登录、编辑、导入导出，关闭重开仍保留会话，自动邮件不受影响。

### 阶段 E：收尾与交付（约半天）

1. 跑 `npm run lint` 和 `npm test`。
2. 为认证失败、短信错误、会话失效补人工测试记录。
3. 更新 `README.md` 与 `docs/OPERATIONS.md`：补充手机号登录、短信密钥轮换、APK 更新及恢复流程。
4. 只向自己分发 Release APK；将 APK、keystore、备份 JSON 分别存放，避免放入公开仓库。

## 9. 估算与风险

| 项目 | 预估 |
| --- | --- |
| 纯 APK 壳（仍沿用 ChatGPT 登录，不推荐） | 0.5–1 天，但登录稳定性风险高 |
| 推荐方案：认证改造 + Capacitor + 真机验证 | 约 2–4 个开发日，不含短信服务商审核等待 |
| Android 原生重写 + 后端认证 | 2–4 周以上 |

主要不确定性并非 APK 壳，而是短信服务商的实名、模板审核和短信到达率。若希望最快得到一个可用的个人 APK，可先做“单一密码/PIN + Capacitor”，待短信资源就绪后再替换为验证码；但 PIN 必须只保存为强哈希，且应有安全的重置方式。

## 10. 验收清单

### 认证与安全

- [ ] 未登录请求 `/api/people`、`/api/settings`、导入导出等均返回 401。
- [ ] 非白名单手机号不能发送验证码或登录。
- [ ] 验证码过期、重复使用、连续错误 5 次均被拒绝。
- [ ] 60 秒内重复发送、单手机号和单 IP 高频请求均被限制。
- [ ] Cookie 为 `HttpOnly`、`Secure`、`SameSite=Lax`，没有长期 Token 出现在 Local Storage。
- [ ] API 和日志没有输出手机号明文、验证码、Cookie、Secret。

### 业务连续性

- [ ] 导入后的公历、农历、闰月、2 月 29 日规则和提醒日完全保留。
- [ ] 新增、编辑、暂停、删除人物均只影响当前手机号帐号。
- [ ] JSON 导入/导出正常；导出文件可在新会话恢复。
- [ ] 测试邮件可发送，GitHub Actions 任务成功，重复运行不重复发同一提醒。
- [ ] 网页和 APK 登录同一手机号后数据立即一致。

### Android 体验

- [ ] APK 能在目标 Android 手机正常安装与卸载。
- [ ] 关闭并重新打开 APK 后会话正常；退出或清除数据后必须重新登录。
- [ ] 登录、编辑人物、设置、导入和导出在真机完成验证。
- [ ] 横竖屏、小屏设备、软键盘弹起时，表单不被遮挡。
- [ ] 无网、接口超时和服务器错误有可理解提示，不会丢失未保存表单。

## 11. 给接手 AI 的工作约束

1. 先阅读本文件、`README.md`、`docs/OPERATIONS.md`、`app/chatgpt-auth.ts`、`db/schema.ts` 及全部 `app/api` 路由，再修改代码。
2. 不要删除或重写已有 `drizzle/*.sql`；只能生成新的迁移。
3. 不要把任何真实短信、Resend、Cron、session 或数据库凭据写入仓库、测试输出、截图或 APK。
4. 在没有确认已备份 JSON 前，不要更改生产站点的访问策略或认证方式。
5. 在把 Site 改为公开前，必须先确认所有业务 API 已使用新认证；否则会造成资料泄露风险。
6. 要在真实 Android 设备上验证，不能只在浏览器和模拟器中宣称 APK 可用。
7. 任何涉及生产数据迁移、公开发布、短信费用或 Android 签名的操作，应先向使用者确认。
