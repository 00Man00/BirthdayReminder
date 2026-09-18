# 念念 Android 实施说明

本文件描述 `codex/android-apk-auth` 分支的实际实现。当前代码尚未部署到生产站点，也未经真实 Android 手机验收。现有生产 Site 仍使用原有的 Sites 门禁与 ChatGPT 身份。

## 实现路线

- 网站继续由 React/Vinext、Cloudflare D1、Resend 和 GitHub Actions 承载。
- 服务端采用单用户访问口令、不透明会话及登录限速。所有业务 API 都从服务端会话取得固定用户 ID。
- Android 工程位于 `android/`，使用系统 WebView 访问同一个 HTTPS Site。CookieManager 保存 HttpOnly 会话 Cookie；外部链接交给系统浏览器；JSON 导入和导出使用 Android 系统文件选择器。
- 没有短信服务商、手机号、验证码或短信费用。访问口令只存在 Sites Secret 中，不写入数据库、仓库或 APK。
- 未采用 Capacitor `server.url`，因为它的远程 URL 主要用于开发 live reload，不适合正式包。

## 服务端配置

在 Sites 环境中设置以下 Secret。不要把真实值提交到 Git，也不要发到聊天或截图中。

| 变量 | 用途 |
| --- | --- |
| `APP_LOGIN_PASSWORD` | 仅自己知道的访问口令，至少 16 个字符；建议由密码管理器随机生成 20 个以上字符 |
| `SESSION_SECRET` | 至少 32 个随机字节，用于登录比较和来源限速的 HMAC |

登录接口为 `POST /api/auth/login`。每个来源在 15 分钟窗口内最多尝试 10 次；来源地址先经 HMAC，再写入 D1。登录成功后创建 30 天有效的随机会话，Cookie 使用 `HttpOnly; Secure; SameSite=Lax`，数据库只保存会话 token 的 SHA-256 摘要。

生日邮件继续使用已有的 Resend 配置。个人用量在服务商免费额度内时没有新增支出；免费额度和服务条款可能变化，仍需偶尔检查服务商控制台。

## 本地开发

从 `.env.example` 复制 `.env.local`，设置一段仅供本机使用的 `APP_LOGIN_PASSWORD` 和随机 `SESSION_SECRET`。本地与生产口令应不同。

```powershell
Copy-Item .env.example .env.local
npx wrangler d1 migrations apply DB --local --persist-to .wrangler/state --config docs/wrangler.local.jsonc
npm run dev
```

应用没有开发环境免登录身份。没有配置两个 Secret 时，登录接口会返回 503，避免意外开放资料。

## 生产迁移顺序

1. 在旧私有站点以原账号导出 JSON，确认文件可读并保存到受保护位置。
2. 记录旧站点的提醒设置。迁移 `0002` 会先暂停既有身份的自动提醒，避免迁移窗口重复发信；导入备份后再由新单用户身份恢复原设置。
3. 审核并发布包含 `drizzle/0002_parallel_daimon_hellstrom.sql` 的代码。
4. 在 Sites Secret 管理中设置 `APP_LOGIN_PASSWORD` 与 `SESSION_SECRET`，保持旧访问设置完成一次受控部署。
5. 验证未登录访问联系人、设置、导入、导出和测试邮件接口均返回 401；`/api/jobs/reminders` 仍独立验证 `CRON_SECRET`。
6. 将 Site 调整为 Android WebView 能公开到达登录页的访问模式。生日数据仍由应用会话保护。
7. 使用访问口令登录，先导出新用户的初始状态，再导入第 1 步 JSON。核对联系人、历法、提醒日、接收邮箱和自动提醒开关。
8. 复核 GitHub Actions 调度和去重，再在真机验收 APK 的登录保持、导入导出及断网处理。

生产数据迁移和 Site 访问策略变更应在执行前由使用者确认。切换访问模式前必须先完成备份和 401 检查。

## APK 构建与安装

Android 工程使用 Android Gradle Plugin 8.13.2、Gradle 8.13、JDK 17 和 Android SDK 36。工作流 `.github/workflows/android-apk.yml` 构建调试 APK，并上传 `app-debug.apk`。从仓库 Actions 运行页下载到 Android 手机后即可安装。

`com.manleo.niannian` 目前为暂定包名。GitHub Actions 的调试签名适合个人测试，不适合作为长期更新渠道。长期使用应创建固定 Release keystore；keystore 和密码不得提交到仓库。

## 真机验收

- 输入正确口令后关闭并重启 APK，会话仍保持；退出或清除应用数据后回到登录页。
- 错误口令不会登录；连续错误尝试会触发 15 分钟限速。
- 未登录访问所有生日资料 API 都被拒绝。
- 添加、编辑、删除联系人后，网页和 APK 显示同一份数据。
- Android 文件选择器可导入 JSON，系统保存器可导出并重新导入完整备份。
- 断网、证书和服务端错误都有明确提示；状态栏、软键盘与小屏布局不会遮挡表单。
- 发送一封测试邮件，并确认计划任务不会重复投递同一提醒。
