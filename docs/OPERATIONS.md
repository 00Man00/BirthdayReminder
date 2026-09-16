# 念念运维、迁移与备份指南

本文面向 `BirthdayReminder` 的站点所有者。日常使用者通常只需在应用内维护人物，并定期导出 JSON。

手机号与 Android 版本的生产迁移尚未完成；迁移窗口与真机检查请先阅读 [Android 实施说明](ANDROID_APP_IMPLEMENTATION.md)。现有线上私有 Site 仍使用旧 ChatGPT 身份，以下手机号步骤只适用于新版本上线后。

## 运行组成

一次完整的生产提醒依赖四部分：

1. OpenAI Sites 承载 Vinext 应用；新版本使用应用会话和手机号验证码确认身份。
2. Cloudflare D1 通过逻辑绑定 `DB` 保存用户、人物、提醒设置和发送记录。
3. Resend 根据应用发出的请求投递邮件。
4. GitHub Actions（或另一个外部调度器）定期调用受保护的 `/api/jobs/reminders`。

站点正常打开不代表后台提醒已经启用。部署完成后必须单独配置邮件环境变量和调度器，并执行一次端到端测试。

## 生产发布清单

### 1. 发布前

- `npm ci`
- `npm run lint`
- `npm test`
- 确认 `.openai/hosting.json` 只声明逻辑 D1 绑定 `DB`，不含密钥或真实数据库 ID。
- 如修改了 `db/schema.ts`，执行 `npm run db:generate`，阅读新增的 `drizzle/*.sql`，再提交迁移。
- 确认 `.env*`、本地 D1、导出文件和日志没有进入 Git：`git status --ignored --short`。

### 2. Sites 运行时环境

| Key | 推荐属性 | 生产值 |
| --- | --- | --- |
| `EMAIL_MODE` | 普通环境变量 | `resend` |
| `RESEND_API_KEY` | Secret | 独立、最小权限的 Resend API Key |
| `RESEND_FROM_EMAIL` | 普通环境变量 | `念念 <birthday@已验证域名>` |
| `CRON_SECRET` | Secret | 至少 32 个随机字节 |
| `ALLOWED_PHONE_NUMBERS` | Secret | 仅允许登录的 E.164 手机号清单 |
| `PHONE_HASH_PEPPER`、`SESSION_SECRET` | Secret | 两段各至少 32 随机字节 |
| `ALIYUN_ACCESS_KEY_ID`、`ALIYUN_ACCESS_KEY_SECRET` | Secret | 限定 `dysms:SendSms` 的阿里云 RAM 凭据 |
| `ALIYUN_SMS_SIGN_NAME`、`ALIYUN_SMS_TEMPLATE_CODE` | 环境变量 | 已审核通过的验证码签名与模板 |

运行时值应由 Sites 管理，不要写进 `.openai/hosting.json`。修改运行时环境后，保存并部署一个版本以应用新的环境修订。

### 3. 调度器

在 GitHub Actions 中设置 `SITE_URL` 和同值的 `CRON_SECRET`。如果私有站点的登录门禁会拦截身份为空的调度请求，站点所有者还需要明确生成 SIWC bypass bearer token，并把它设置为 `SITES_BYPASS_TOKEN`。

将 Site 安全迁移为可公开打开后，在 GitHub Repository Variables 设置 `SITES_ACCESS_MODE=public`；工作流此时不再要求绕过令牌。未设该变量时按私有站点处理，避免迁移前因缺少令牌每小时触发失败。

工作流会在上述任一 Secret 缺失时安全暂停并显示 Notice，而不是让每小时任务失败并反复发送失败通知。完成全部配置后，实际调用中的认证、网络、接口错误或提醒扫描内部失败仍会使工作流失败。

绕过令牌拥有跳过登录门禁的能力，应视为高敏感凭据。它本身不替代接口的 `CRON_SECRET`。生成新令牌会立即使旧令牌失效，因此轮换后必须同步更新 GitHub Secret。

在 GitHub 的 Actions 页面手动运行“念念生日提醒”。成功标准：

- 工作流返回 HTTP 2xx。
- 任务接口未返回登录 HTML 或 401。
- 一个已到提醒日的测试人物只收到一封邮件。
- 在一小时内再次手动运行不会重复发送同一阶段的提醒。
- 数据库中的下一次生日仍与生日历法规则一致。

应用内“发送测试邮件”按账号限制为每分钟最多一次，防止误点或异常请求消耗邮件额度；真实生日提醒不受该测试限流影响。

### 4. 上线后

- 删除或修改测试人物。
- 检查一次 Resend 投递结果与垃圾邮件分类。
- 为 Actions 失败配置仓库通知。
- 记录下一次密钥轮换日期和负责人员。

## 定时任务的可靠性

仓库工作流每小时第 5 分钟运行一次，并在北京时间 09:20、09:35、09:50 增加三次检查。默认提醒设置为北京时间 09:00 时，09:05 是首个计划检查点，不是邮件送达时刻。生日提醒按用户所在时区的日期计算；同一天的普通排队延迟仍可发送，发送记录负责去重。如果前一天的提醒节点全部漏跑，次日会补发最近的一个仍有意义的节点，并在邮件中说明延迟；超过一天不自动追补，避免突然发送陈旧提醒。

仍需了解 GitHub Actions 的边界：

- `schedule` 只运行默认分支中的工作流版本。
- 平台高负载时可能延迟，极端情况下任务会被丢弃。
- 公开仓库 60 天没有仓库活动时，计划工作流会被自动停用。
- GitHub Actions 不是严格准点的生产 SLA。
- 收件箱到达时间还取决于 Resend 与收件邮箱；不能承诺 09:00 整送达。

建议每月至少检查一次最近的计划运行。如果提醒属于关键业务，应使用有监控和重试保证的专用调度器。

### Cloudflare Cron 备选

直接维护 Cloudflare Workers 部署时，可在 Worker 中增加 `scheduled()` handler，并在 Wrangler 配置的 `triggers.crons` 中设置周期。Cron Trigger 使用 UTC。当前 Sites 版本只暴露 HTTP 任务入口，没有默认启用 `scheduled()`；启用前应把“扫描、发送、去重”逻辑抽成 HTTP 与 scheduled handler 共用的服务，并重新做端到端验证。不要同时启用两个调度器，除非数据库去重和告警已经验证。

官方说明：[Cloudflare Cron Triggers](https://developers.cloudflare.com/workers/configuration/cron-triggers/)。

## 备份策略

### 推荐：账号级 JSON

应用内 JSON 导出是 Sites 部署的主要可移植备份：

- 每次大量编辑、批量导入和迁移前导出。
- 平时至少每月导出一次；重要数据可提高频率。
- 文件名建议包含站点和日期，例如 `niannian-2026-08-20.json`。
- 将文件放入加密磁盘、密码管理器附件或其他受控备份位置。
- 至少做一次恢复演练，确认目标账号能够导入且记录数量、历法和提醒日一致。

JSON 默认未加密，里面可能有真实姓名、关系、生日、备注和邮箱。不要提交到仓库；`.gitignore` 只是最后一道防线，不等于加密或访问控制。

### 运维级 D1 备份

如果部署者直接拥有对应 Cloudflare D1 资源，可以使用该平台的导出/时间点恢复能力作为第二层备份。OpenAI Sites 管理的真实资源不应通过猜测 ID 或把 ID 写入仓库来操作；无法确认所有权和恢复路径时，以应用内 JSON 为准，并通过 Sites 的正式支持/管理入口处理整库恢复。

恢复数据库前应停止调度器，先保存当前状态，再执行恢复；恢复后手动运行一次只读检查和一次测试提醒，最后重新启用调度器。

## 换电脑

### 继续使用已部署站点

无需复制数据库。打开相同的 Sites URL，或安装对应 Android APK，用同一手机号登录即可。若数据为空，先核对是否打开了另一个 Site，或旧 ChatGPT 账号的 JSON 是否尚未导入。

### 继续本地开发

1. 在新电脑克隆 `BirthdayReminder`。
2. 安装兼容版本的 Node.js，再执行 `npm ci`。
3. 从 `.env.example` 新建本地环境文件；不要通过 Git 传输旧密钥。
4. 执行本地迁移并运行 `npm run dev`。
5. 如需旧的测试数据，通过应用 JSON 导入；这比复制 `.wrangler` 内部文件更稳定。

## 迁移到新 Site 或新数据库

1. 在旧站点导出每个需要迁移的账号，并安全保存 JSON。
2. 暂停旧仓库的计划工作流，避免迁移期间继续发信。
3. 发布代码到新 Site，让 Sites 连接新的 `DB` 绑定并应用 `drizzle/` 迁移。
4. 在新 Sites 环境重新设置邮件和 Cron 变量；不要复制包含密钥的文件。
5. 用目标白名单手机号登录新站点，先导出其空白/现有状态作为回滚点，再导入旧站点 JSON。
6. 比较人物数量、历法、闰月标记、提醒日、下一次生日和收件邮箱。
7. 把 GitHub `SITE_URL` 更新为新地址，设置/轮换 `CRON_SECRET`。私有站点还要为新 Site 明确生成新的 bypass token；安全迁移到公开访问后设 `SITES_ACCESS_MODE=public`。
8. 手动运行工作流，确认测试提醒与去重，再启用计划运行。
9. 保留旧站点只读观察一段时间；确认无误后再按组织的数据保留政策下线。

从旧 ChatGPT 身份迁移到手机号身份，用户 ID 一定变化。JSON 导入会把资料归属到当前手机号账号，这是迁移流程中不能跳过的步骤。旧身份对应的提醒应在迁移窗口暂停，防止重复发送。

## 回滚

- **代码问题**：部署上一个已验证的 Sites 版本。若新迁移是向前兼容的，通常无需立即回退数据库结构。
- **迁移问题**：暂停调度，保留错误现场，使用已验证的 D1 恢复能力或导入迁移前 JSON。不要手工删除生产表来“重试”。
- **邮件错误**：先暂停 Actions 或把生产 `EMAIL_MODE` 切换为安全模式并重新部署，再调查收件人选择与去重记录。
- **密钥泄露**：立即轮换对应凭据；Sites bypass token 的轮换会使旧 token 失效。同步更新调度器后手动验证。

## 隐私与安全清单

- 手机号版本的页面可公开打开；所有生日资料接口必须先由服务端验证应用会话，再按用户 ID 过滤，不信任客户端提交的 owner/user ID。
- 会话 Cookie 使用 `HttpOnly; Secure; SameSite=Lax`。数据库仅存会话 token 哈希和手机号 HMAC；不得在日志记录明文号码或验证码。
- 调度入口始终要求应用 `CRON_SECRET`；Site 仍私有时还需 Sites 绕过令牌。
- API Key、Cron secret、bypass token 只存入 Sites/GitHub 的 Secret 管理，不进入 Git、镜像层、日志、截图或工单。
- 为 Resend 使用项目专用 Key；离职、权限变更或疑似泄露时轮换。
- 日志只保留任务计数和错误类别，避免姓名、完整生日、收件邮箱及邮件正文。
- JSON 导出按敏感个人数据处理，设置保存期限，到期安全删除。
- 在收集他人生日、关系和备注前取得适当同意，并遵守适用地区的隐私和数据保留要求。

## Docker 边界

`Dockerfile` 的默认 `development` target 运行 `vinext dev`，Cloudflare Vite 插件会提供本地 D1 绑定，Wrangler 状态保存在 Compose 命名卷。它适用于本地开发、演示和跨电脑重建开发环境。

`build-check` target 只验证 `vinext build`。普通 Node `vinext start` 不会自动注入由 Sites/Cloudflare 管理的生产 D1 绑定，因此本仓库不把 Docker 标记为完整生产运行方式。即使把网站暴露到公网，Compose 也不包含调度器、TLS、邮件监控、备份或 Sites 身份门禁。

清理 Compose 命名卷会删除容器内本地 D1 数据。执行任何卷删除操作前，先从应用导出 JSON 并确认备份可读。

## 排查顺序

### 工作流失败

1. 在 GitHub Actions 手动运行，记录 HTTP 状态，不要把 secrets 粘贴到 issue。
2. 401：比较 Sites 与 GitHub 的 `CRON_SECRET`；私有站点再检查 bypass token 是否属于当前 Site、是否刚被轮换。
3. 404：`SITE_URL` 应是站点根地址，路由固定为 `/api/jobs/reminders`。
4. 5xx：查看 Sites 服务端日志的错误类别；先检查 D1 绑定和迁移，再检查 Resend。
5. 超时：检查站点部署状态和外部网络；工作流会有限重试，但不应无限重试以免放大发信风险。

### 页面或数据失败

1. 检查 `.openai/hosting.json` 的 `d1` 是否为 `DB`。
2. 本地使用同一个 `--persist-to .wrangler/state` 目录执行迁移。
3. 生产确认包含最新 `drizzle/*.sql` 的版本已经部署。
4. 只在有备份时尝试导入；不要用另一个账号的数据是否可见来测试，因为正确结果应当是不可见。

### 邮件失败

1. 本地改用 `EMAIL_MODE=console`，确认任务能找到应提醒记录。
2. 检查 `RESEND_FROM_EMAIL` 的域名已验证，格式为 `名称 <地址>`。
3. 检查收件地址和 Resend 投递事件；不要在共享日志中展示完整地址。
4. 检查发送记录。已经标记成功的提醒不会因重复触发再次发送；不要直接删除去重记录来重发真实邮件。

## 例行维护建议

| 频率 | 项目 |
| --- | --- |
| 每周 | 查看 Actions 是否持续成功、Resend 是否有异常退信 |
| 每月 | 导出 JSON、抽查下一次农历/公历生日、确认计划工作流未停用 |
| 每季度 | 恢复演练、依赖升级与安全检查、复核站点访问权限 |
| 人员或权限变化时 | 轮换 Resend Key、Cron secret、Sites bypass token，复核 GitHub/Sites 管理员 |
