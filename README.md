# 念念 · BirthdayReminder

**念念**是一款不会要求你每天登录检查的生日提醒工具：把重要的人和生日存好，系统会按每个人的提醒计划自动计算下一次生日，并通过邮件提醒你准备礼物或当天送上祝福。

> 仓库：`00Man00/BirthdayReminder`  
> 技术栈：Vinext / React、Cloudflare D1、OpenAI Sites、Resend、GitHub Actions

## 能做什么

- 添加、编辑和删除人物，记录姓名、关系、备注与生日。
- 同时支持公历（新历）和农历；农历生日可标记闰月。
- 每个人单独配置提醒日，例如 `[7, 0]` 表示提前 7 天准备礼物、生日当天再次提醒。
- 根据公历或农历规则自动计算并更新“下一次生日”，跨年无需手工调整。
- 使用 Resend 发邮件；本地开发可使用 `EMAIL_MODE=console`，只在终端预览而不真正发送（预览包含测试收件信息，请保持终端私密）。
- 定时任务在后台运行，无需每天打开网站；发送记录用于避免同一提醒重复投递。
- 使用 ChatGPT 登录。人物、设置和发送记录按稳定的 Sites 用户 ID 隔离，同一站点中的其他账号不能读取或修改你的数据。
- 接收邮箱按用户保存在 D1 中，可以与 ChatGPT 登录邮箱不同；新用户默认使用登录邮箱。
- 支持 JSON 导入和导出，适合备份、换电脑或迁移到新部署。
- 部署后可在电脑、手机和平板浏览器访问；在同一个站点使用同一个 ChatGPT 账号即可看到同一份数据。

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

2. 在 `.env.local` 中保留 `EMAIL_MODE=console`，并把 `CRON_SECRET` 换成一段仅用于本机的长随机值。首次需要真实发信时再填写 Resend 配置。

3. 确认 `.openai/hosting.json` 的 D1 逻辑绑定为 `DB`，再应用本地迁移：

   ```bash
   npx wrangler d1 migrations apply DB --local --persist-to .wrangler/state --config docs/wrangler.local.jsonc
   ```

4. 启动开发服务器：

   ```bash
   npm run dev
   ```

   打开终端显示的本地地址。开发环境没有 Sites 身份头时，应用使用仅限本地的开发身份；它不是生产账号系统。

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
| `SITES_BYPASS_TOKEN` | 仅私有站点需要 | 绕过“使用 ChatGPT 登录”页面的 Sites bearer token |

私有 Sites 的 `SITES_BYPASS_TOKEN` **不会自动产生**。站点所有者必须明确要求 Sites 生成它，再手工保存到 GitHub Secret；生成新令牌会轮换并立即使旧令牌失效。工作流仅在此 Secret 非空时发送 `OAI-Sites-Authorization: Bearer …`，任务接口仍会另外校验 `CRON_SECRET`。

提交工作流到默认分支后，在 **Actions → 念念生日提醒 → Run workflow** 手动运行一次，确认成功后再依赖定时执行。工作流不会打印密钥或响应正文。

GitHub 的计划任务不是实时 SLA：它只从默认分支运行，在高负载时可能延迟或被丢弃；公开仓库连续 60 天无活动时计划任务还会被自动停用。邮件服务与收件箱投递还可能增加延迟，所以不能承诺北京时间 09:00 整收到。详见 [GitHub schedule 说明](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#schedule)。对时间可靠性要求更高时，可改用持续运行的外部调度器；直接部署到 Cloudflare Workers 的维护者也可以增加 [Cloudflare Cron Trigger](https://developers.cloudflare.com/workers/configuration/cron-triggers/)，但当前仓库没有默认启用 `scheduled()` 入口。

## 部署与跨设备使用

推荐部署到 OpenAI Sites：

1. 以私有站点发布，并让 Sites 为逻辑绑定 `DB` 创建/连接 D1；不要把真实数据库 ID 写进 `.openai/hosting.json`。
2. 在 Sites 运行时环境中设置 `EMAIL_MODE=resend`、`RESEND_API_KEY`、`RESEND_FROM_EMAIL` 和 `CRON_SECRET`，敏感值标为 Secret。
3. 保存并部署包含 `drizzle/` 迁移的新版本；运行时环境变更后也要重新部署一个已保存版本才会生效。
4. 按上一节配置 GitHub Actions，并先手动触发验证。

Sites 提供 ChatGPT 身份和 D1 数据持久化。账号隔离以“同一个 Site 内的用户 ID”为边界：同一用户在不同 Site 的 ID 也不同。因此迁移到新 Site 时，请在旧站点导出 JSON，再在新站点用目标账号导入，不能假定账号 ID 会自动对应。

完整的发布、迁移、备份、轮换密钥和回滚步骤见 [运维与迁移指南](docs/OPERATIONS.md)。

## JSON 备份与迁移

- 在应用中选择“导出数据”，下载当前账号的 JSON；该文件包含人物和生日等隐私数据，默认**没有加密**。
- 将文件保存到受保护的位置，不要提交到 GitHub、聊天附件或公开网盘。
- 在新设备访问原站点时无需迁移；登录同一个 ChatGPT 账号即可。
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

还应手工验证：公历跨年、农历跨年、农历闰月、`[7, 0]` 两次提醒、重复触发不重复发送、不同 ChatGPT 账号互不可见、JSON 导入导出往返。

## 常见问题

- **提示 D1 binding `DB` 不存在**：检查 `.openai/hosting.json` 是否为 `"d1": "DB"`，并重新启动开发服务器或重新部署。
- **本地提示没有表**：重新执行本地 `d1 migrations apply` 命令；命令必须使用同一个 `.wrangler/state` 持久化目录。
- **定时任务返回 401**：确认 GitHub 与 Sites 中的 `CRON_SECRET` 完全一致。私有站点若先返回登录页，还要检查 `SITES_BYPASS_TOKEN` 是否缺失或已被轮换。
- **Resend 返回 403**：发件地址通常不在已验证域名，或仍在用只允许测试账号收件的 `resend.dev`。
- **没有收到邮件**：先看 Actions 最近一次运行，再核对人物的下一次生日、提醒日、收件邮箱和垃圾邮件箱；用 `EMAIL_MODE=console` 在本地确认匹配结果。
- **任务偶尔晚到**：GitHub schedule 允许延迟；北京时间 09 点增加了检查次数，次日还可补发前一天漏掉的节点，但对严格时效应使用更可靠的外部调度器。
- **换电脑后看不到数据**：如果访问的是原部署，请确认登录了同一个 ChatGPT 账号；如果创建了新 Site，需要从旧 Site 导出再导入。

更多排查顺序和安全注意事项见 [docs/OPERATIONS.md](docs/OPERATIONS.md)。

## 安全与隐私

姓名、关系、生日和收件邮箱都是敏感个人信息。生产环境应保持站点私有，最小化共享范围，并定期导出备份。不要在日志中输出生日清单、邮件正文、API Key、`CRON_SECRET` 或 Sites 绕过令牌。JSON 导出、D1 数据和发送给 Resend 的邮件内容会进入各自的存储/处理边界；部署者应据此告知使用者并遵守适用的隐私规则。

安全模型、密钥轮换和事件处置详见 [运维与迁移指南](docs/OPERATIONS.md#隐私与安全清单)。

## 许可证 | License
本项目采用 PolyForm Noncommercial License 1.0.0。
- 欢迎个人学习、研究及非商业使用。
- 允许在许可证规定的范围内修改和分享源码。
- 未经权利人另行授权，不得进行商业使用。
This project is licensed under the PolyForm Noncommercial License 1.0.0. Commercial use requires separate authorization from the rights holder.

Copyright © 2026 00Man00.
