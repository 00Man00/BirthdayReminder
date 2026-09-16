# 念念 Android 实施说明

本文件描述 `codex/android-apk-auth` 分支的实际实现。当前代码尚未部署到生产站点，也未经真实 Android 手机验收。现有生产站点仍使用私有 Sites 门禁与 ChatGPT 身份，不能直接作为新 APK 的最终登录服务。

## 实现路线

- 网站继续由 React/Vinext、Cloudflare D1、Resend 和 GitHub Actions 承载。
- 服务端新增手机号验证码、应用用户、不透明会话及限流。业务 API 从会话取得用户 ID。
- Android 工程在仓库 `android/`，使用系统 WebView 访问同一个 HTTPS Site。CookieManager 保存 HttpOnly 会话 Cookie；外部链接交给系统浏览器；JSON 导入使用系统文件选择器，导出使用系统文件保存器。
- 未采用 Capacitor `server.url`：其官方文档明确说明远程 URL 仅为开发 live reload 用途。

## 服务端配置

在 Sites 环境设置以下变量。所有实际号码和凭据仅存入 Sites Secret 管理，不提交 Git，也不要发到聊天里。

| 变量 | 用途 |
| --- | --- |
| `ALLOWED_PHONE_NUMBERS` | 允许登录的号码，逗号分隔的 E.164 中国大陆号码，例如 `+86...` |
| `PHONE_HASH_PEPPER` | 至少 32 随机字节，用于手机号和 IP 的 HMAC |
| `SESSION_SECRET` | 至少 32 随机字节，用于验证码挑战的 HMAC |
| `ALIYUN_ACCESS_KEY_ID`、`ALIYUN_ACCESS_KEY_SECRET` | 仅具备 `dysms:SendSms` 权限的阿里云 RAM AccessKey |
| `ALIYUN_SMS_SIGN_NAME`、`ALIYUN_SMS_TEMPLATE_CODE` | 已审核通过的验证码签名与模板；模板使用 `${code}` 变量 |

阿里云短信的 `SendSms` API 收取实际发送费用。请求接口对同一手机号实行 60 秒冷却、一小时最多 5 次，对同一来源 IP 一小时最多 20 次；验证码有效期 5 分钟，最多试错 5 次，使用后立即失效。非白名单号码不会发短信。生产界面仍需验证可用性，尤其是实际短信送达和失败行为。

本地预览可以在私有 `.env.local` 中设置 `SMS_MODE=local` 和自选的六位 `SMS_DEV_CODE`，并设置测试号码白名单与两个随机 Secret。只有 `NODE_ENV=development` 且请求地址为 localhost 时才启用；本地模式不发短信，也不向日志输出测试码。不要在生产 Sites 配置本地模式。

## 生产迁移顺序

1. 在旧私有站点以原账号导出 JSON，确认文件可读并放到受保护位置。现有生产联系人可能已由使用者新增，不能假定数据为空。
2. 在旧站点关闭自动提醒，避免旧 ChatGPT 用户与新手机号用户在迁移窗口内同时触发相同生日邮件。记录当前设置，供回滚使用。
3. 在分支上完成静态检查、测试、D1 新迁移审核和业务 API 401 验证。只新增 `drizzle/0002_green_namor.sql`，不更改已有迁移。
4. 配置阿里云、白名单和会话 Secret；发布新代码到受控的 Sites 版本。先保持旧的私有访问设置。
5. 确认所有业务 API 都只能从应用会话取身份，未登录一律返回 401，然后再把 Site 改为可公开打开。`/api/jobs/reminders` 仍须独立检查 `CRON_SECRET`。
6. 用白名单手机号登录，先导出新账号的初始数据，再导入第 1 步 JSON。核对联系人、历法、提醒日、接收邮箱和自动提醒开关。
7. 复核 GitHub Actions 调度和去重，之后在真机验收 APK 的 Cookie、导入导出及断网处理。

生产数据迁移、访问策略变更、真实短信费用和签名 Release APK 均应在具体操作前取得使用者确认。

## APK 构建与安装

Android 工程使用 Android Gradle Plugin 8.13.2、Gradle 8.13、JDK 17 和 Android SDK 36。当前工作电脑尚未安装 Android SDK，因此分支工作流 `.github/workflows/android-apk.yml` 在 GitHub Actions 构建调试 APK，并上传 `niannian-debug-apk`。在该仓库的 Actions 运行页下载 `app-debug.apk` 到 Android 手机，即可安装调试包。调试包会访问 `android/app/build.gradle` 中配置的 HTTPS Site；正式服务上线前，该网址仍会展示旧的 Sites 私有登录门禁。

`com.manleo.niannian` 目前为暂定包名，首次签名正式发布前应确认。GitHub Actions 的调试签名可能每次不同，适合安装验收，不适合作为长期更新渠道。正式分发需要固定 Release keystore，且不得提交 keystore 或密码。`android/.gradle`、构建输出、本地 SDK 路径和签名文件已由 `.gitignore` 排除。

## 真机验收

- 验证码登录后关闭并重启 APK，仍保持同一账号；退出及清除 App 数据后必须回到登录页。
- 未登录访问联系人、设置、导入、导出和测试邮件接口均被拒绝。
- 在真机添加、编辑、删除联系人，验证公历/农历规则与网站看到同一份数据。
- Android 文件选择器能导入 JSON，系统保存器能导出并重新导入完整 JSON。
- 断网、证书错误和服务端失败有明确提示；状态栏、软键盘和小屏布局不挡住表单。
- GitHub Actions 自动提醒继续运行，迁移窗口内不会重复给同一生日发信。
