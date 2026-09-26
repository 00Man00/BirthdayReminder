# 念念 BirthdayReminder — Android 离线版交接文档

更新日期：2026-09-26  
工作目录：`E:\my_project\BirthdayReminder`  
GitHub：`00Man00/BirthdayReminder`  
当前开发分支：`codex/android-offline-mainland`  
当前 PR：<https://github.com/00Man00/BirthdayReminder/pull/2>（Draft，尚未合并）

> 新对话接手时，请先完整阅读本文件和 `docs/ANDROID_APP_IMPLEMENTATION.md`。当前重点是继续改进 Android 离线版，不要重新采用 `chatgpt.site` WebView 方案。

## 1. 用户的最终目标

用户只打算自己使用，目标是一个长期可用的 Android 生日提醒软件：

- 在中国大陆普通网络下可打开、可编辑资料，不需要梯子。
- 不依赖被大陆网络拦截的 `chatgpt.site`。
- 不使用付费短信、付费邮件 API 或手机号验证码。
- 在手机本地保存朋友、家人的生日资料。
- 支持公历、农历、闰月、小月、2 月 29 日等规则。
- 在设定日期通过 Android 系统通知提醒。
- 可选地通过用户自己的 QQ/163 邮箱 SMTP 发邮件提醒。
- 支持 JSON 导入导出，换手机时能够迁移。

不需要多用户系统、短信登录、云同步或应用商店发布。当前优先级是：可靠、免费、易用、能在用户自己的安卓手机长期运行。

## 2. 为什么改成离线 Android

项目最初是 Vinext/React + D1 + OpenAI Sites + Resend 的网页应用，后来又做过加载 Sites 地址的 WebView APK。用户在中国大陆手机网络和 Chrome 中访问 `chatgpt.site` 时均被 Cloudflare 拦截，开启梯子后才可能访问。

因此当前分支已把 APK 改成真正的原生离线应用：

- APK 不加载远程网页。
- 查看、添加、编辑、删除联系人不需要网络。
- 生日计算、提醒计划和系统通知均在手机上完成。
- 只有发送邮件时需要普通互联网连接。
- 邮件由用户自己的国内邮箱 SMTP 发送，不经过 Resend 或项目服务器。

历史网页代码仍保留在仓库中，但不是当前 Android 正式方案。不要为了复用网页 UI 又把 APK 改回远程 WebView。

## 3. 当前已经完成的 Android 功能

- 原生 Java/Android SDK 界面，无 Compose、无远程网页。
- SQLite 本地联系人、设置和发送记录。
- 添加、编辑、删除联系人。
- 公历和农历生日计算。
- 农历闰月、小月处理策略。
- 公历 2 月 29 日处理策略。
- 每个人独立的提前提醒节点，例如 `7,0`。
- AlarmManager 本地提醒。
- Android 系统通知。
- 手机重启、时间或时区变化后重新安排提醒。
- JobScheduler 等待网络后发送 SMTP 邮件，并在失败时退避重试。
- QQ 邮箱、163 邮箱和自定义 SSL SMTP。
- SMTP 授权码通过 Android Keystore + AES-GCM 加密保存在本机。
- 授权码不会写入 SQLite、日志、Git 或 JSON 备份。
- 与原网站 `schemaVersion: 1` 兼容的 JSON 导入导出。
- 固定 Release 密钥签名，后续版本可以覆盖安装并保留数据。

## 4. 用户刚刚完成的真机验证

2026-09-26，用户已在正式 APK 中完成 QQ SMTP 配置，并确认：

- QQ 邮箱 SMTP 联通成功。
- 可以使用自己的 QQ 邮箱给自己发送“念念测试邮件”。

这只证明了手动测试邮件链路。以下项目仍需要后续真机验收：

- 到实际提醒时间后，系统通知是否准时出现。
- 到实际提醒时间后，后台邮件是否自动发送。
- 锁屏、强制结束界面或长时间不打开应用后的行为。
- 手机重启后提醒是否恢复。
- 关闭网络时本地通知是否正常，恢复网络后邮件是否重试。
- 手机厂商省电策略是否限制后台任务。

## 5. 当前界面已知需要改进

用户明确表示 App 还有很多地方需要修改，但尚未在本对话逐项列出。下一段对话应先让用户描述最影响使用的页面或流程，再分批改动。

已经明确暴露的体验问题：

- 邮箱设置页直接显示“发件邮箱”“SMTP 授权码”等术语，首次使用不够直观。
- 用户不知道网页端为何不需要 SMTP，而离线版需要。
- QQ 邮箱应提供更明确的引导：发件邮箱可与收件邮箱相同，授权码不是登录密码。
- 可以考虑增加首次使用向导、QQ/163 获取授权码说明、字段示例和更清楚的测试/保存状态。
- 当前主要界面集中在一个原生 `MainActivity` 中，继续增加功能前可能需要适度拆分，避免单文件持续膨胀。

不要把上述建议当成用户已经确认的完整改版需求。下一对话应根据用户实际反馈确定顺序。

## 6. 关键源码

Android 工程位于 `android/`。

- `android/app/src/main/java/com/manleo/niannian/MainActivity.java`
  - 原生界面、联系人表单、提醒设置、SMTP 设置、导入导出入口。
- `BirthdayDatabase.java`
  - SQLite 数据和设置。
- `BirthdayCalculator.java`
  - 公历、农历和下一次生日计算。
- `ReminderScheduler.java`
  - AlarmManager 调度。
- `ReminderReceiver.java`
  - 提醒触发、系统通知及邮件任务入口。
- `EmailJobService.java`
  - JobScheduler 邮件发送和重试。
- `SmtpClient.java`
  - SSL SMTP 协议实现。
- `SecretStore.java`
  - Android Keystore 加密保存 SMTP 授权码。
- `BackupManager.java`
  - JSON 导入导出。
- `BootReceiver.java`
  - 重启及时间变化后恢复提醒。
- `AppSettings.java`、`Person.java`
  - 设置与联系人模型。
- `android/app/src/test/java/com/manleo/niannian/BirthdayCalculatorTest.java`
  - 生日日期单元测试。
- `android/app/src/main/AndroidManifest.xml`
  - 权限、Receiver、Service 声明。
- `.github/workflows/android-apk.yml`
  - Android 测试、Debug 和未签名 Release 构建。
- `docs/ANDROID_APP_IMPLEMENTATION.md`
  - Android 实施和验收说明。

## 7. 版本、构建与验证结果

当前 Android 版本：

- `applicationId`: `com.manleo.niannian`
- `versionCode`: `2`
- `versionName`: `0.2.0`
- `minSdk`: `26`（Android 8.0）
- `targetSdk`: `35`
- `compileSdk`: `36`
- Android Gradle Plugin：`8.13.2`
- Gradle：`8.13`
- 农历库：`cn.6tail:lunar:1.7.7`

已完成验证：

- Web 侧原有测试：20 项通过，生产构建通过。
- Android 日期测试：5 项通过。
- GitHub Actions 构建 #8 成功：
  <https://github.com/00Man00/BirthdayReminder/actions/runs/36236282747>
- Debug APK 与未签名 Release APK 均成功生成。
- 正式 APK 使用固定本地密钥完成 APK Signature Scheme v2/v3 签名。
- 使用 Google `apksig 8.13.2` 验证通过。
- 解压扫描最终 APK 的全部 ZIP 条目，未发现 `chatgpt.site` 或旧 Sites 地址。

正式 APK SHA-256：

```text
77A4423D662DCE5BD15B00A7527BA8EDBECFC6011B8037801F405C15F1B6CC8D
```

签名证书 SHA-256：

```text
46:8C:46:8A:E0:20:33:3E:BE:37:2B:CB:21:E7:88:34:55:55:1C:3A:19:84:BE:DE:5B:B5:06:AC:21:94:B1:66
```

## 8. 本地交付文件

最终用户安装目录：

```text
E:\my_project\BirthdayReminder\backups\install\
```

其中只保留：

- `niannian-offline-v0.2.0-release.apk`：正式签名 APK。
- `niannian-data-backup.json`：从原网站导出的 `schemaVersion: 1` 数据，目前包含 1 个人物。
- `安装说明.txt`：首次安装和配置说明。

Debug、未签名 APK 和旧下载副本已移到：

```text
E:\my_project\BirthdayReminder\backups\build-artifacts\
```

## 9. Release 签名密钥

签名文件只保存在本机，整个 `backups/` 目录受 `.gitignore` 排除：

```text
backups/signing/niannian-release.p12
backups/signing/niannian-release-credentials.txt
backups/signing/niannian-release-certificate.txt
```

严格规则：

- 不要读取、打印、复制到聊天或提交凭据文件中的密码。
- 不要把 `.p12`、credentials、用户 JSON、APK 上传到 Git 仓库。
- 后续正式 APK 必须继续使用同一个 `.p12` 签名。
- 发布更新时递增 `versionCode`，否则 Android 可能拒绝覆盖安装。
- 丢失密钥后无法用新签名覆盖安装现有 App，同时保留原 App 数据。

旧 WebView/Debug APK 与当前 Release APK 的签名不同，所以从旧版迁移到 `0.2.0` 时需要先卸载旧版。以后只要保持当前 Release 密钥，升级不再需要卸载。

## 10. Git 与 PR 状态

远程工作通过新分支和 Draft PR 进行，没有合并到 `main`：

- 分支：`codex/android-offline-mainland`
- PR：<https://github.com/00Man00/BirthdayReminder/pull/2>
- 远程已知 HEAD：`19ed2c234acfcaaa1458ea4b9fa9f81675178d1f`
- 本地 HEAD：`cf42997`（内容包含相同的构建工作流和签名文档）

注意：本机到 GitHub 的 Git HTTPS 连接曾间歇性失败，因此有两次修改通过 GitHub connector 直接提交。远程包含 connector 生成的等价提交，导致本地与远程提交历史 SHA 不完全相同；本地 `origin/...` 跟踪引用也可能陈旧并显示 `ahead 2`。

下一次开始写代码前：

1. 先执行 `git status`，保护所有现有本地文件。
2. 网络恢复后执行 `git fetch origin codex/android-offline-mainland`。
3. 比较本地、远程内容和提交图后再同步。
4. 不要 force push，不要为了对齐 SHA 丢弃未检查的文件。
5. 如果同步容易混乱，优先从远程分支创建新的受管 worktree，再开展下一批修改。

## 11. 邮件配置现状

备份中的提醒收件地址是 QQ 邮箱。App 的 QQ 设置应为：

```text
SMTP host: smtp.qq.com
端口: 465
发件邮箱: 用户完整的 QQ 邮箱
SMTP 授权码: QQ 邮箱开启 IMAP/SMTP 后生成的授权码
收件邮箱: 可以与发件邮箱相同
```

用户已经自行填写并测试成功。不要要求用户在聊天中粘贴邮箱授权码。

网页端过去由服务器和 Resend 代发邮件，所以用户不需要 SMTP。离线版为了免费、无梯子和不依赖项目服务器，改为手机使用用户自己的邮箱发送。

## 12. 历史网页提醒

旧网页/Sites 部署和服务器邮件提醒作为迁移保险仍可能处于启用状态。用户刚确认的是离线 App 的手动 SMTP 测试，尚未确认一次真实的定时生日提醒完整触发。

在关闭旧线上提醒前应先完成一次离线版定时提醒验收。确认系统通知和自动 SMTP 邮件都正常后，再处理旧提醒，以免出现：

- 过早关闭导致漏提醒；或
- 两套系统同时运行导致重复邮件。

不要未经核对就删除线上联系人、D1 数据、Secrets 或工作流。

## 13. 下一段对话建议流程

1. 读取本文件和 `docs/ANDROID_APP_IMPLEMENTATION.md`。
2. 查看当前分支、PR 和工作区状态，不要直接切换或重置。
3. 请用户按影响程度列出最想修改的 3～5 个问题，截图可以作为界面反馈参考。
4. 将需求分为界面、数据、提醒可靠性和邮件设置四类。
5. 在 `codex/android-offline-mainland` 或从其远程 HEAD 创建的工作树中修改。
6. 对日期、调度或导入逻辑的变化补充有意义的测试；纯文案和低风险布局改动不必机械增加测试。
7. 运行 Android CI，生成未签名 Release APK。
8. 在本机使用既有固定密钥签名并用 apksig 验证。
9. 递增版本号，提供可覆盖安装的正式 APK，不要让用户重新卸载而丢失本地数据。
10. 在用户完成真实定时提醒验收后，再决定是否关闭历史网页提醒。

## 14. 给新对话的推荐开场指令

用户可以在新对话中直接发送：

```text
请先阅读 E:\my_project\BirthdayReminder\HANDOFF.md 和
E:\my_project\BirthdayReminder\docs\ANDROID_APP_IMPLEMENTATION.md，
继续修改念念 Android 离线版。不要改回远程 WebView，也不要提交任何签名密钥或邮箱授权码。
我接下来会逐项说明希望修改的问题。
```

