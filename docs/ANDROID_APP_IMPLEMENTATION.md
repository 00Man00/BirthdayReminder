# 念念 Android 离线版实施说明

本文件描述 `codex/android-offline-mainland` 分支。该分支针对中国大陆无梯子环境，APK 不再打开 OpenAI Sites，也不再依赖 D1、Resend、GitHub 定时任务或应用登录口令。

## 已实现

- 纯 Android SDK 原生界面，无远程网页运行依赖。
- SQLite 本地联系人和提醒设置。
- 公历、农历、闰月、农历小月及 2 月 29 日策略。
- 每个人独立的提前提醒天数，例如 `7,0`。
- AlarmManager 本地闹钟、系统通知、开机和时间变化后恢复。
- JobScheduler 等待可用网络，并在 SMTP 发送失败后退避重试。
- QQ、163 与自定义 SSL SMTP；测试邮件由使用者在应用内明确触发。
- SMTP 授权码由 Android Keystore 加密；不会写入 SQLite、日志、Git 或 JSON 备份。
- 与原网站 `schemaVersion: 1` 兼容的 JSON 导入导出。

## 构建

Android 工程使用 Android Gradle Plugin 8.13.2、Gradle 8.13、JDK 17、Android SDK 36，最低支持 Android 8.0（API 26）。农历换算依赖 `cn.6tail:lunar:1.7.7`。

```bash
cd android
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

GitHub 工作流 `.github/workflows/android-apk.yml` 会执行相同测试，并分别上传 `app-debug.apk` 与 `app-release-unsigned.apk`。未签名 Release 包只用于本地签名，不能直接安装。

## 正式版签名

长期使用的 Release 密钥已经在本机生成，并保存在 Git 忽略的 `backups/signing/` 目录中。密钥和凭据不会上传到 GitHub。正式安装包使用 APK Signature Scheme v2、v3 签名，签名证书 SHA-256 为：

```text
46:8C:46:8A:E0:20:33:3E:BE:37:2B:CB:21:E7:88:34:55:55:1C:3A:19:84:BE:DE:5B:B5:06:AC:21:94:B1:66
```

以后发布更新时必须继续使用同一个 `.p12` 密钥，否则 Android 无法覆盖安装并保留应用数据。请把 `backups/signing/niannian-release.p12` 和 `backups/signing/niannian-release-credentials.txt` 一起备份到安全位置，不要只保留其中一个文件。

## 首次使用

1. 安装 APK，允许通知权限。
2. 点击首页红色提示，允许“闹钟和提醒”；不授权也能使用，但系统可能延迟通知。
3. 点击“导入”，选择原网站导出的 JSON；也可以直接逐个添加。
4. 进入“提醒设置”，选择 QQ 或 163 邮箱，填写发件邮箱、SMTP 授权码和收件邮箱。
5. 点击“发送测试邮件”。收到后保存设置并关闭应用，后台提醒仍会保留。

## SMTP 注意事项

- 授权码是邮箱后台单独生成的字符串，不是邮箱登录密码。
- 当前自定义 SMTP 使用 SSL 直连，默认端口为 465；不支持只提供 STARTTLS 587 的服务器。
- 更换手机或清除应用数据后，需要重新填写授权码。
- JSON 备份包含姓名、生日、备注和普通设置，应保存在私密位置；它不会包含 SMTP 授权码。

## 真机验收清单

- [ ] 不开梯子、断开网络仍能打开应用并查看和编辑联系人。
- [ ] 原 JSON 的人物数量、历法和提醒天数导入正确。
- [ ] 公历跨年、2 月 29 日、农历闰月和农历三十计算正确。
- [ ] 系统通知权限与“闹钟和提醒”权限均已允许。
- [ ] QQ/163 SMTP 测试邮件到达指定收件箱。
- [ ] 同一生日节点不会重复发送邮件。
- [ ] 手机重启后提醒仍存在。
- [ ] 关闭网络时系统通知照常出现；恢复网络后失败邮件会重试。
