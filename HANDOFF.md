# BirthdayReminder / 念念 — AI 接手文档

更新日期：2026-08-27  
工作目录：`D:\Keona_file\小工具`  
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

这是一个“功能主体已写完、验证和线上配置仍需收尾”的版本。下一位 AI 不应假设已经正式上线。

### 4.1 已完成的验证

- `npx tsc --noEmit` 已通过。
- Drizzle 已生成首个迁移：`drizzle/0000_tiny_monster_badoon.sql`。
- 初版页面曾在本地开发服务器返回 HTTP 200。
- 文档中的 Wrangler 本地配置已做过静态/本地校验。

### 4.2 尚未通过的验证

`npm run lint` 当前仍有问题，集中在 `app/BirthdayApp.tsx`：

1. 初始数据加载在 effect 中同步触发状态更新，被新版 React hooks lint 规则拦截。
2. `PersonModal` 内部曾对 props 变量重新赋值，需要改成局部变量。
3. 部分复合 label 需要显式 `htmlFor`/`id` 或 `aria-label`。
4. `autoFocus` 被可访问性规则禁止。
5. `app/api/people/route.ts` 有未使用的 `desc` import。
6. `lib/reminders.ts` 有未使用的 `formatLocalDate` import。

旧的 `tests/rendered-html.test.mjs` 仍是 starter skeleton 测试，必须删除或重写；否则 `npm test` 必然失败。

### 4.3 尚未进行的验证

- 尚未重新执行最终 `npm run lint`。
- 尚未执行最终 `npm test`。
- 尚未执行最终 `npm run build`。
- 尚未用本地 D1 完成一次真实 CRUD → 定时任务 → console 邮件的端到端测试。
- 尚未验证导出/导入往返。
- 尚未验证两次执行相同定时任务不会重复生成成功邮件。
- 尚未部署 OpenAI Sites。

### 4.4 分享卡片

按 Sites 规范曾发起一次 ImageGen 社交分享卡生成，但工具因网络错误失败，没有生成 `public/og.png`。当前 metadata 只设置文字，没有引用不存在的图片；这是安全状态。不要加入通用占位图。

### 4.5 自动邮件的外部依赖

源码已经包含邮件发送和调度入口，但真正发信还需要部署者提供：

- Resend API Key。
- 已验证域名下的发件地址。
- 至少 24 字符的 `CRON_SECRET`。
- GitHub Actions 的 `SITE_URL` 与同一个 `CRON_SECRET`。
- 私有 Sites 还需要用户明确要求生成 SIWC bypass token，再保存为 GitHub Secret `SITES_BYPASS_TOKEN`。

不要把这些值写入仓库。

## 5. 下一位 AI 建议按此顺序继续

### 阶段 A：修复静态检查

1. 重构 `PersonModal` 为可读的多行 JSX。
2. 用局部 `normalizedDraft`，不要修改 props。
3. 所有 label 使用显式 `htmlFor` 和 control `id`。
4. 删除 `autoFocus`。
5. 将初次加载延迟到 effect 回调中的异步任务，或调整数据加载结构以满足 lint。
6. 删除未使用 imports。
7. 运行：

   ```powershell
   npx tsc --noEmit
   npm run lint
   ```

### 阶段 B：补测试

删除或重写 starter 测试，至少覆盖：

1. 公历当天、跨年。
2. 2 月 29 日三种策略。
3. 2020 普通四月初一与闰四月初一不能混淆。
4. 2023 闰二月。
5. 农历小月三十的三种策略。
6. 提前 7 天跨年。
7. `dueReminderDays([7,0])` 在提前日与生日当天的结果。
8. `constantTimeEqual`。
9. 邮件模板不会把用户输入当 HTML 执行。
10. 生产页面 metadata 不包含 starter 标记。

然后运行：

```powershell
npm test
```

### 阶段 C：本地端到端验证

1. 复制 `.env.example` 为 `.env.local`，使用 `EMAIL_MODE=console` 和本地 `CRON_SECRET`。
2. 启动 `npm run dev`。
3. 依次测试 session、创建公历联系人、创建农历联系人、编辑、删除。
4. 调用 `/api/jobs/reminders`，确认 console 邮件和 `notification_log`。
5. 重复调用，确认幂等。
6. 测试导出后重新导入。

注意：开发服务器和构建工具在当前 Windows 沙箱中有时需要允许子进程执行。

### 阶段 D：最终构建与 Sites 发布

1. 保持开发服务器运行。
2. `npm run build` 成功后再发布。
3. 用 Sites 创建私有站点并把 `project_id` 写回 `.openai/hosting.json`。
4. 设置 Sites 运行时变量；没有用户提供的 Resend Key 时，不得假装真实邮件已经可用。
5. 提交精确的已验证源码，打包并保存 Site 版本。
6. 使用 owner-only 私有部署。
7. 部署成功后复用浏览器 tab 打开正式 URL。

### 阶段 E：GitHub 调度配置

1. 仓库 Actions Secrets 设置 `SITE_URL` 和 `CRON_SECRET`。
2. 私有 Site 的 bypass token 只能在用户明确要求后生成。
3. 手动运行一次 workflow，再依赖每小时 schedule。
4. 用户需要自行提供/授权 Resend 凭据，才能实际向真实邮箱发信。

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
