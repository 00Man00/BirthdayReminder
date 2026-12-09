# 念念 · Android 联网版（历史方案）

> **历史归档** · 此分支保存历史 Android WebView 联网版和访问口令方案，已归档并停止维护。下方为保留的历史说明。 [当前 Android 原生离线版](https://github.com/00Man00/BirthdayReminder/tree/main)。

此分支记录 Android WebView 与访问口令方案，应用依赖 Web 站点。当前 Android 版本见 [离线版说明](https://github.com/00Man00/BirthdayReminder/blob/main/README.md)，原 Web 版入口见 [Web 归档](https://github.com/00Man00/BirthdayReminder/tree/archive/web-online)。

**念念**是一款不会要求你每天登录检查的生日提醒工具：把重要的人和生日存好，系统会按每个人的提醒计划自动计算下一次生日，并通过邮件提醒你准备礼物或当天送上祝福。

> 仓库：`00Man00/BirthdayReminder`  
> 技术栈：Vinext / React、Cloudflare D1、OpenAI Sites、Resend、GitHub Actions

> 本分支保留访问口令登录方案的历史文档。Web 版维护流程见 [Web 归档的运维指南](https://github.com/00Man00/BirthdayReminder/blob/archive/web-online/docs/OPERATIONS.md)。

## 能做什么

- 添加、编辑和删除人物，记录姓名、关系、备注与生日。
- 同时支持公历（新历）和农历；农历生日可标记闰月。
- 每个人单独配置提醒日，例如 `[7, 0]` 表示提前 7 天准备礼物、生日当天再次提醒。
- 根据公历或农历规则自动计算并更新“下一次生日”，跨年无需手工调整。
- 使用 Resend 发邮件；本地开发可使用 `EMAIL_MODE=console`，只在终端预览而不真正发送（预览包含测试收件信息，请保持终端私密）。
- 定时任务在后台运行，无需每天打开网站；发送记录用于避免同一提醒重复投递。
- 使用仅自己知道的访问口令登录，30 天内通常无需重复输入；认证不依赖短信服务，也没有验证码费用。
- 接收邮箱保存在 D1 中；首次登录后设置邮箱并开启提醒。
- 支持 JSON 导入和导出，适合备份、换电脑或迁移到新部署。
- 部署后可在浏览器和 Android APK 中访问，登录后看到同一份数据。

## 开始之前

- Node.js `>= 22.13.0`
- npm
- 如需真实邮件：[Resend](https://resend.com/) 账号、API Key 和已验证的发信域名
- 如需持续后台提醒：一个已部署且可从互联网访问的站点，以及 GitHub Actions 或其他外部调度器

## 本地快速启动

1. 安装依赖并创建本地配置：

   ```bash
   npm ci
   cp .env.example .env.local
   ```

   Windows PowerShell 可使用：

   ```powershell
   Copy-Item .env.example .env.local
   ```

2. 在 `.env.local` 中保留 `EMAIL_MODE=console`，设置至少 16 个字符的本地 `APP_LOGIN_PASSWORD`，并为 `SESSION_SECRET` 和 `CRON_SECRET` 分别设置随机长值。首次需要真实发信时再填写 Resend 配置。

3. 确认 `.openai/hosting.json` 的 D1 逻辑绑定为 `DB`，再应用本地迁移：

   ```bash
   npx wrangler d1 migrations apply DB --local --persist-to .wrangler/state --config docs/wrangler.local.jsonc
   ```

4. 启动开发服务器：

   ```bash
   npm run dev
   ```

   打开终端显示的本地地址，使用 `.env.local` 中的访问口令登录。应用没有免登录的开发身份；本地与生产应使用不同口令。

数据库结构有变化时先生成并检查迁移，再重新应用：

```bash
npm run db:generate
npx wrangler d1 migrations apply DB --local --persist-to .wrangler/state --config docs/wrangler.local.jsonc
```

不要把 `drizzle/` 中已经执行过的迁移改名或重写；应生成新的迁移文件。托管部署会使用仓库中已提交的迁移。

## 配置邮件

1. 在 Resend 添加并验证自己控制的域名。`resend.dev` 只适合向 Resend 账号自己的邮箱测试；向其他地址发送前应验证自有域名。
2. 创建仅用于本项目的 API Key。
3. 配置：

   ```dotenv
   EMAIL_MODE=resend
   RESEND_API_KEY=re_xxxxxxxxx
   RESEND_FROM_EMAIL="念念 <birthday@updates.example.com>"
   ```

4. 本地先把某个测试生日设为临近日期，再手动调用任务接口。生产密钥只应放在 Sites 的运行时环境设置中，绝不能提交到 Git。

发件人格式和域名要求可参考 [Resend 发件人说明](https://resend.com/docs/knowledge-base/how-do-I-create-an-email-address-or-sender-in-resend)。

## 自动提醒：GitHub Actions

仓库内的 [`.github/workflows/reminders.yml`](.github/workflows/reminders.yml) 会在每小时第 5 分钟调用一次；北京时间 09:20、09:35、09:50 还会额外检查：

```text
POST {SITE_URL}/api/jobs/reminders
Authorization: Bearer {CRON_SECRET}
```

北京时间 09:05 是默认 09:00 设置后最早计划的检查时刻，并非邮件到达保证。选择非整点是为了避开 Actions 高峰；额外检查能降低首轮延迟或漏跑的影响。服务端按用户时区、日期、提醒计划和发送记录决定是否真正发信，因此定时器可以安全地周期性触发。若前一天的节点全部漏跑，次日会在设置的开始时间后补发一次，并在邮件中说明；再早的节点不会自动追补。

仓库缺少 `SITE_URL`、`CRON_SECRET` 或私有站点所需的
`SITES_BYPASS_TOKEN` 时，定时任务会安全暂停并显示 Notice，不会每小时制造一次
失败邮件。三个值都配置后才会调用提醒接口；此后的认证、网络、接口或提醒扫描
内部错误仍会正常标记为失败，便于及时发现真实故障。

在 GitHub 仓库的 **Settings → Secrets and variables → Actions** 添加 Repository secrets：

| Secret | 必填 | 说明 |
| --- | --- | --- |
| `SITE_URL` | 是 | 已部署站点的 HTTPS 根地址，不要带 `/api/...` |
| `CRON_SECRET` | 是 | 与 Sites 运行时中的 `CRON_SECRET` 完全一致，建议至少 32 个随机字节 |
| `SITES_BYPASS_TOKEN` | 私有站点需要 | 绕过 Sites 私有访问门禁的 bearer token |

私有 Sites 的 `SITES_BYPASS_TOKEN` **不会自动产生**。站点所有者必须明确要求 Sites 生成它，再手工保存到 GitHub Secret；生成新令牌会轮换并立即使旧令牌失效。工作流仅在此 Secret 非空时发送 `OAI-Sites-Authorization: Bearer …`，任务接口仍会另外校验 `CRON_SECRET`。

将 Sites 访问模式完成安全迁移并改为公开后，在 GitHub Repository Variables 设置 `SITES_ACCESS_MODE=public`，此时工作流不再要求绕过令牌；未设置时按私有站点处理。不要在业务 API 鉴权和数据备份确认之前设为 `public`。

提交工作流到默认分支后，在 **Actions → 念念生日提醒 → Run workflow** 手动运行一次，确认成功后再依赖定时执行。工作流不会打印密钥或响应正文。

GitHub 的计划任务不是实时 SLA：它只从默认分支运行，在高负载时可能延迟或被丢弃；公开仓库连续 60 天无活动时计划任务还会被自动停用。邮件服务与收件箱投递还可能增加延迟，所以不能承诺北京时间 09:00 整收到。详见 [GitHub schedule 说明](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#schedule)。对时间可靠性要求更高时，可改用持续运行的外部调度器；直接部署到 Cloudflare Workers 的维护者也可以增加 [Cloudflare Cron Trigger](https://developers.cloudflare.com/workers/configuration/cron-triggers/)，但当前仓库没有默认启用 `scheduled()` 入口。

## 部署与跨设备使用

推荐部署到 OpenAI Sites：

1. 先在现有私有站点导出 JSON 备份，并在迁移窗口内暂停旧账号的自动提醒。
2. 在 Sites Secret 管理中配置 `APP_LOGIN_PASSWORD`、`SESSION_SECRET`，以及既有邮件与任务变量。
3. 发布包含新增 `drizzle/` 迁移和新认证的版本；先保持 Sites 私有访问设置。
4. 确认业务 API 未登录均返回 401，再将 Site 设置为可公开打开。页面可访问不代表生日资料可访问。
5. 用私人访问口令登录后导入原 JSON，核对资料与提醒，再调整 GitHub Actions 的访问模式并进行端到端验收。

完整步骤与 Android 真机验收见 [Android 实施说明](docs/ANDROID_APP_IMPLEMENTATION.md)。

完整的发布、迁移、备份、轮换密钥和回滚步骤见 [运维与迁移指南](docs/OPERATIONS.md)。

## JSON 备份与迁移

- 在应用中选择“导出数据”，下载当前账号的 JSON；该文件包含人物和生日等隐私数据，默认**没有加密**。
- 将文件保存到受保护的位置，不要提交到 GitHub、聊天附件或公开网盘。
- 在新设备访问迁移后的同一站点时无需迁移；使用同一访问口令登录即可。
- 只有更换站点/数据库，或需要恢复历史数据时，才在目标账号中使用“导入数据”。导入前先导出目标账号现有数据作为回滚点。

## Docker：本地可移植预览

```bash
cp .env.example .env
docker compose up --build
```

Windows PowerShell：

```powershell
Copy-Item .env.example .env
docker compose up --build
```

Compose 会把本地 Wrangler/D1 状态保存到命名卷。这个容器使用 `vinext dev`，适合换电脑后的本地预览和开发；可用下列目标额外验证生产构建：

```bash
docker build --target build-check -t birthday-reminder-build-check .
```

当前 D1 绑定由 Sites/Cloudflare 运行时注入，而普通 Node `vinext start` 不会提供同等的生产 D1 绑定，所以这里没有把 Docker 宣称为受支持的生产部署。Compose 也不会自己定时发邮件；真实后台提醒仍需部署站点并配置 GitHub Actions/外部调度器。详见 [运维与迁移指南](docs/OPERATIONS.md#docker-边界)。

## 验证

```bash
npm run lint
npm test
```

本地测试任务接口（`EMAIL_MODE=console` 时不会真实发信）：

```bash
curl --fail-with-body --request POST \
  --header "Authorization: Bearer YOUR_LOCAL_CRON_SECRET" \
  --header "Content-Type: application/json" \
  --data '{}' \
  http://localhost:3000/api/jobs/reminders
```

还应手工验证：公历跨年、农历跨年、农历闰月、`[7, 0]` 两次提醒、重复触发不重复发送、未登录数据 API 返回 401、JSON 导入导出往返及真机登录保持。

## 常见问题

- **提示 D1 binding `DB` 不存在**：检查 `.openai/hosting.json` 是否为 `"d1": "DB"`，并重新启动开发服务器或重新部署。
- **本地提示没有表**：重新执行本地 `d1 migrations apply` 命令；命令必须使用同一个 `.wrangler/state` 持久化目录。
- **定时任务返回 401**：确认 GitHub 与 Sites 中的 `CRON_SECRET` 完全一致。私有站点若先返回登录页，还要检查 `SITES_BYPASS_TOKEN` 是否缺失或已被轮换。
- **Resend 返回 403**：发件地址通常不在已验证域名，或仍在用只允许测试账号收件的 `resend.dev`。
- **没有收到邮件**：先看 Actions 最近一次运行，再核对人物的下一次生日、提醒日、收件邮箱和垃圾邮件箱；用 `EMAIL_MODE=console` 在本地确认匹配结果。
- **任务偶尔晚到**：GitHub schedule 允许延迟；北京时间 09 点增加了检查次数，次日还可补发前一天漏掉的节点，但对严格时效应使用更可靠的外部调度器。
- **换设备后看不到数据**：确认打开的是同一 Site 并已使用访问口令登录；从旧 ChatGPT 身份迁移时需要先导出再导入。

更多排查顺序和安全注意事项见 [docs/OPERATIONS.md](docs/OPERATIONS.md)。

## 安全与隐私

姓名、关系、生日和收件邮箱都是敏感个人信息。Android 登录页需要可公开打开，但所有资料 API 必须依赖应用会话授权；定期导出备份。不要在日志中输出生日清单、邮件正文、访问口令、Cookie、API Key 或 `CRON_SECRET`。JSON 导出、D1 数据和发送给 Resend 的邮件内容会进入各自的存储/处理边界。

安全模型、密钥轮换和事件处置详见 [运维与迁移指南](docs/OPERATIONS.md#隐私与安全清单)。

## 许可证

项目自有代码采用 [PolyForm Noncommercial License 1.0.0（非商业许可）](LICENSE)。
