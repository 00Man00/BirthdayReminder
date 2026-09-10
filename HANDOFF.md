# BirthdayReminder / 念念 — AI 接手文档

更新日期：2026-09-10
工作目录：`E:\my_project\BirthdayReminder`
目标仓库：`https://github.com/00Man00/BirthdayReminder.git`

## 1. 项目背景

用户希望得到一个无需每天打开、能自动通过邮件提醒生日的跨设备工具。核心需求如下：

1. 添加、编辑、删除联系人。
2. 联系人字段包括姓名、关系、生日、公历/新历或农历、闰月规则、备注等。
3. 可按联系人配置多个提醒节点，例如提前 7 天购买礼物、生日当天再次提醒。
4. 后台定期自动检查并发邮件，不依赖用户每天登录。
5. 每年自动计算下一次生日，公历、农历、闰月和跨年都不能要求人工更新。
6. 可在其他电脑或设备上使用，支持备份、导入和迁移。
7. 尽可能提供账号功能，让不同用户的数据彼此隔离。

产品名称确定为「念念」，主文案为“记住重要的人，准时送达心意”。

## 2. 已选择的技术方案

- 前端与服务端：TypeScript、React、Vinext。
- 托管目标：OpenAI Sites / Cloudflare Workers 兼容构建。
- 数据库：Cloudflare D1，逻辑绑定名为 `DB`。
- 账号：Sites 提供的 Sign in with ChatGPT；服务端以 `oai-authenticated-user-id` 隔离数据。
- 农历转换：锁定 `tyme4ts@1.5.2`，不自研农历算法。
- 邮件：通过 Resend HTTPS API 发送，运行时变量为 `RESEND_API_KEY`、`RESEND_FROM_EMAIL`。
- 后台调度：GitHub Actions 每小时调用受 `CRON_SECRET` 保护的 `/api/jobs/reminders`。
- 迁移：Drizzle schema 与 SQL migration。
- 跨设备：同一 Site 登录同一账号自动同步；跨 Site 使用 JSON 导出/导入。
- 本地可移植预览：Docker Compose + 本地 Wrangler/D1 状态卷。

## 3. 已完成的内容

### 3.1 页面与交互

- 响应式中文界面，包含概览、联系人、提醒计划、设置。
- 添加/编辑联系人弹窗。
- 公历与农历切换。
- 农历闰月策略、小月策略、公历 2 月 29 日策略。
- `[7, 0]` 等多提醒节点配置。
- 联系人搜索、关系筛选、删除确认。
- 邮件设置、测试邮件入口。
- JSON 导出与导入入口。
- ChatGPT 登录和退出入口。
- PWA manifest 与移动端布局。

主要文件：

- `app/BirthdayApp.tsx`
- `app/page.tsx`
- `app/layout.tsx`
- `app/globals.css`

### 3.2 数据与 API

- D1 数据表：
  - `user_settings`
  - `people`
  - `notification_log`
- 所有联系人读写均带 `user_id` 所有权条件。
- 已实现 API：
  - `GET/POST /api/people`
  - `GET/PUT/DELETE /api/people/[id]`
  - `GET /api/session`
  - `GET/PUT /api/settings`
  - `GET /api/export`
  - `POST /api/import`
  - `POST /api/test-email`
  - `POST /api/jobs/reminders`
- 本地开发环境仅在 `localhost` 且 `NODE_ENV=development` 时使用固定开发身份；生产环境不会启用。
- 备份导入不接受外部文件携带的 ID 或所有者字段，会生成新 ID 并绑定当前用户。

主要文件：

- `db/schema.ts`
- `db/index.ts`
- `lib/birthday.ts`
- `lib/people.ts`
- `lib/users.ts`
- `lib/email.ts`
- `lib/reminders.ts`
- `app/api/**`

### 3.3 生日与提醒逻辑

- 公历普通生日和跨年。
- 2 月 29 日三种策略：2 月 28 日、3 月 1 日、仅闰年。
- 农历普通月份与闰月分离。
- 闰月生日三种策略：有同名闰月优先、每年普通同月、仅同名闰月年份。
- 农历三十遇小月：月末、下月初一、跳过当年。
- 按用户时区计算本地日期。
- 提前提醒和当天提醒分别使用独立唯一键，不会互相覆盖。
- `notification_log` 与 Resend `Idempotency-Key` 共同降低重复发送风险。
- 计划任务延迟到提醒小时以后仍可补发；成功记录不会重复发送，失败最多重试 3 次。

### 3.4 交付与运维资料

- 中文 `README.md`。
- `.env.example`。
- GitHub Actions 定时任务。
- Dockerfile 与 `docker-compose.yml`。
- `docs/OPERATIONS.md`。
- `docs/wrangler.local.jsonc`。
- MIT License。
- `.gitignore` 已排除依赖、构建产物、本地 D1、日志、备份和真实环境变量。

## 4. 当前状态与已知问题

这是一个“迁移、私有部署、真实邮件和外部调度均已接通”的版本。旧 Site 曾成功发布，但当前账号已无法访问，不能再作为可用生产部署；生产使用下方记录的新私有 Site。

### 4.0 旧 Site 失联与迁移记录

- 旧正式地址：<https://niannian-birthday-reminder-00man00.nhubao6n6.chatgpt.site>。
- 旧 Sites `project_id`：`appgprj_6a9143ef214881919ec3fb0dc6fd4678`。
- 2026-09-09 使用当前账号复核旧 `project_id`，Sites 返回 `project_not_found`（HTTP 404）；网页端与 Codex 桌面端的 Sites 列表也均为空，旧网址不可访问。
- 用户确认旧站没有需要恢复的生产联系人数据，并授权在复核失败后只创建一个新的 owner-only 私有 Site，继续使用现有应用源码和新的 D1 `DB` 绑定。
- 不再对旧项目重试，不将旧 `project_id` 当作可恢复资源。旧网址和旧项目 ID 仅作为迁移历史保留。

### 4.0.1 新 Site 迁移状态

- 新 Sites `project_id`：`appgprj_6aa0b2e889ec81918a8f9362ffee7d55`。
- 新 Site 正式地址：<https://niannian-birthday-reminder-00man00-v2.man-leo-man-leo-man.chatgpt.site>。
- 新项目已于 2026-09-09 创建，继续使用 D1 逻辑绑定 `DB`，R2 保持未启用。
- 2026-09-10 Sites 版本 2 已成功发布，运行时环境修订号为 6。
- 访问范围保持 `custom` owner-only：仅当前所有者账号可访问，无共享用户、外部访客或群组。

### 4.1 已完成的验证

- `npx tsc --noEmit` 已通过。
- `npm run lint` 已通过，无错误或警告。
- `npm test` 已通过；现有 14 项核心测试覆盖公历跨年、2 月 29 日三种策略、2020 闰四月、2023 闰二月、农历小月三种策略、提前 7 天跨年、提醒幂等键、恒定时间密钥比较、邮件 HTML 转义、生产元数据与提醒收件邮箱校验。
- `npm test` 内含的 `npm run build` 已通过，所有页面和 API 路由均产出 Cloudflare Worker 兼容构建。
- 本地页面返回 HTTP 200。
- 本地 D1 真实链路已验证：session → 创建公历/农历人物 → 编辑 → 导出 → 导入 → 未授权任务返回 401 → console 邮件 → 重复执行不重复发送 → 精确清理测试数据。
- 端到端验证结束后，本地联系人恢复为 0；临时人物均按创建时返回的 UUID 删除。
- Drizzle 首个迁移保存在 `drizzle/0000_tiny_monster_badoon.sql`。
- 已使用真实 ChatGPT 账号登录生产站点；测试联系人刷新后仍存在，证明生产 D1 持久化正常。
- 提醒收件邮箱可与 ChatGPT 登录邮箱分开配置，当前生产设置已保存用户指定的收件邮箱并通过刷新验证。
- `POST /api/test-email` 返回 HTTP 200，Resend 已接受真实测试邮件。
- GitHub Actions #77 首次手动扫描结果为 `due=1, sent=1, skipped=0`；#78 在数分钟内再次扫描为 `due=1, sent=0, skipped=1`，证明去重有效。
- SIWC bypass token 安全轮换并更新 GitHub Secret 后，Actions #80 再次成功，结果仍为 `due=1, sent=0, skipped=1`。

### 4.2 本轮修复

- `PersonModal` 已改为可维护的多行 JSX，不再修改 props，并补全 label/control 关联、按钮 pressed 状态和字段 ID。
- 首次加载不再在 effect 主体中同步触发级联状态更新。
- 邮件模板与提醒日期判断拆成无数据库依赖的纯逻辑模块，便于单元测试。
- 修复过期提前提醒：生日当天只触发当天节点，不会再补发一封文案仍写着“还有 7 天”的错误邮件。
- 已生成并接入 `public/og.png` 品牌分享卡，Open Graph 与 X 元数据均引用该资源。
- 首页和设置页现在根据服务端返回的粗粒度运行状态显示“邮件服务待配置”“定时任务待配置”或“已就绪”，不会再在生产环境尚未接通邮件时误报“正在守候”；响应不会暴露任何密钥值。
- GitHub Actions 缺少 `SITE_URL`、`CRON_SECRET` 或私有站点的 `SITES_BYPASS_TOKEN` 时会安全暂停并成功结束，不再每小时制造一封 FAIL 通知；配置齐全后，真实网络、认证、接口或扫描失败仍会被正确标记为失败。
- 此前新增运行状态与工作流回归测试，当时共 13 项逻辑/安全测试。
- 提醒收件邮箱不再被每次登录时的 ChatGPT 账号邮箱覆盖；`user_settings.email` 现在由用户独立维护并保存在 D1。
- 登录身份邮箱与提醒收件邮箱已在 `/api/session` 和前端状态中明确分离，同时补充邮箱规范化与校验测试；当前共 14 项逻辑/安全测试。

### 4.3 仍需用户确认或清理

- Sites 已配置 `EMAIL_MODE=resend`、Secret `RESEND_API_KEY`、`RESEND_FROM_EMAIL` 与 Secret `CRON_SECRET`；GitHub Actions 已配置 `SITE_URL`、同值 `CRON_SECRET` 与当前 `SITES_BYPASS_TOKEN`。任何秘密值均未写入仓库或本文档。
- Resend 已接受测试邮件，仍需用户从收件箱确认邮件实际送达（必要时检查垃圾邮件）。
- 生产 D1 中暂留一条名为“部署验收测试”的测试联系人，用于完成发送与去重验收；获得删除确认后应将其删除。
- Actions #79 曾在 bypass token 安全轮换窗口内因旧令牌返回 HTTP 401；GitHub Secret 随后已更新，#80 已验证恢复成功。后续定时运行不应再因缺少或不匹配配置反复失败。

### 4.4 历史发布与当前仓库状态

- 旧 Sites 版本：1（历史记录；项目现已不可访问）。
- 旧发布状态：曾为 `succeeded`。
- 旧正式地址：<https://niannian-birthday-reminder-00man00.nhubao6n6.chatgpt.site>（现不可访问）。
- 旧访问范围：owner-only 私有站点。
- 旧部署源码提交：`b3cb01c34362184e5b444324bd288d8056bfb864`。
- 已发布的应用源码提交为 `e0a59022f1610a630f404121221b9f5233b1f04e`（`Allow configurable reminder recipient email`）；最终交接文档提交后应再次发布该准确 `main` 提交。

### 4.5 分享卡片

Sites 规范要求的品牌分享卡已经生成并保存为 `public/og.png`，中文文案为“念念 / 记住重要的人，准时送达心意。”，未包含任何用户资料。`app/layout.tsx` 已设置 Open Graph 与 X 图片元数据。

### 4.6 自动邮件的外部依赖

源码已经包含邮件发送和调度入口，但真正发信还需要部署者提供：

- Resend API Key。
- 已验证域名下的发件地址。
- 至少 24 字符的 `CRON_SECRET`。
- GitHub Actions 的 `SITE_URL` 与同一个 `CRON_SECRET`。
- 私有 Sites 还需要用户明确要求生成 SIWC bypass token，再保存为 GitHub Secret `SITES_BYPASS_TOKEN`。

不要把这些值写入仓库。

## 5. 下一位 AI 建议按此顺序继续

1. 复用 `.openai/hosting.json` 中已有的 `project_id`，不要再次调用 `create_site`。
2. 先确认用户是否收到测试邮件；不要要求用户在聊天中粘贴任何 API Key 或 Secret。
3. 获得用户删除确认后，仅删除生产 D1 中名为“部署验收测试”的测试联系人。
4. 检查删除后的联系人列表为空，并保持用户已保存的收件邮箱设置。
5. 后续源码改动仍须先完成 `npm run lint`、`npx tsc --noEmit --incremental false`、`npm test`，再提交、推送、打包和部署准确提交。

## 6. 安全边界

- 绝不提交 `.env`、`.env.local`、`.dev.vars`、API Key、Cron Secret、SIWC bypass token。
- 生产 API 不能使用本地开发身份。
- 每条联系人查询/更新/删除都必须带当前 `user_id`。
- 定时任务响应只能返回统计数字，不能返回姓名、生日或邮箱。
- 导出 JSON 含隐私数据，不应放进仓库。
- 不要使用 force push，不要覆盖远程已有历史。
- 若目标 GitHub 仓库非空，先拉取并检查冲突，再决定合并方式。

## 7. 当前关键命令

```powershell
npm ci
npx tsc --noEmit
npm run lint
npm test
npm run dev
npm run build
npm run db:generate
```

本地迁移参考：

```powershell
npx wrangler d1 migrations apply DB --local --persist-to .wrangler/state --config docs/wrangler.local.jsonc
```

## 8. 接手原则

优先保证以下真实链路，而不是继续增加界面功能：

```text
账号登录 → 保存联系人 → 计算下一次公历/农历生日
        → 命中提前/当天提醒 → 幂等发邮件 → 自动计算下一年
```

完成标准是：静态检查和测试通过、本地链路验证通过、部署成功，并且清楚区分“代码已支持邮件”和“真实邮件凭据已配置”。

