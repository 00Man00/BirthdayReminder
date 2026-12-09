# 念念 · BirthdayReminder

> **历史归档** · 此分支保存念念最早的 Web 在线版，已归档并停止维护。下方为保留的历史说明。 [当前 Android 原生离线版](https://github.com/00Man00/BirthdayReminder/tree/main)。

念念是一款支持公历和农历的生日提醒工具。把亲友的生日记下来，提前留出时间准备礼物，生日当天也能记得送上祝福。送过什么，也可以按人和年份记下来。

**当前源码 · Android 离线版 v0.12.0** · Android 8.0+ · 无需登录

[Android 使用与构建说明](https://github.com/00Man00/BirthdayReminder/blob/main/README.md) · [v0.12.0 源码](https://github.com/00Man00/BirthdayReminder/tree/e386e31eb661d6639c27d5d62d681817d4b382a4)

## 下载与安装

- **体验 v0.12.0** · 在 [GitHub Actions 构建](https://github.com/00Man00/BirthdayReminder/actions/runs/47639524889) 的 Artifacts 中下载 `app-debug.apk`，解压后打开 APK。下载需登录 GitHub，构建产物有保留期限。调试包和正式包使用不同签名，已装正式版时无法用调试包覆盖安装。
- **下载 v0.9.2 正式版** · [签名安装包（ZIP）](https://github.com/00Man00/BirthdayReminder/releases/download/v0.9.2/niannian-android-v0.9.2-noncommercial.zip)。解压后打开 APK。

## 产品体验

- **记生日** · 支持公历、农历和闰月，可为每个人设置提前几天提醒。
- **收提醒** · 支持系统通知、桌面生日倒计时小组件和可选的 SMTP 邮件。点开通知可查看本次生日详情、选择「晚点提醒」或「标记已祝福」。提醒设置里可查看下一次提醒时间，并安排一条测试通知。
- **记礼物** · 在联系人列表点开生日详情，可查看最近送过什么、记下今年的礼物，或按年份回看礼物记录。
- **备份与迁移** · 联系人和礼物记录保存在手机本地，可用 JSON 导入导出，也可导入早期网页版的兼容备份。

## v0.12.0 更新

在联系人列表里点开联系人即可进入生日详情。详情页会显示最近一次礼物记录，点「记一笔」就能添加，点「查看记录」可按年份回顾。

新增礼物时，默认归到当前所看的那次生日，也可手动改年份。填礼物名称即可保存，金额可选。店铺或平台、商品链接和备注放在「更多」里，商品链接会随礼物一起备份。

<img src="https://raw.githubusercontent.com/00Man00/BirthdayReminder/58cbe9f93439f00de2166d8f8f6d54c426274fe3/docs/images/android-v0.9.2-widget-settings.png" alt="念念小组件设置，展示底色与照片调节" width="270">

*小组件示意图，截于 Android v0.9.2，使用示例资料。*

## 产品是怎么迭代的

第一版先用 Web 完成「记录生日 → 计算下一次生日 → 发邮件提醒」的流程。联网 Android 版尝试用手机入口和访问口令简化登录，仍依赖站点访问。为适应中国大陆的网络环境，离线版把联系人存储、日期计算和通知调度放到手机上，邮件作为可选功能。

| 分支 | 用途 |
| --- | --- |
| [archive/web-online](https://github.com/00Man00/BirthdayReminder/tree/archive/web-online) | 原始 Web 版。使用 ChatGPT 登录、Cloudflare D1 和 Resend。 |
| [archive/android-webview](https://github.com/00Man00/BirthdayReminder/tree/archive/android-webview) | 历史 Android 联网方案。通过 WebView 打开站点，使用访问口令。 |
| [main](https://github.com/00Man00/BirthdayReminder/tree/main) | 当前原生 Android 版。SQLite 本地存储，支持系统通知和可选 SMTP 邮件。 |

Web 版的本地运行、部署与验证步骤见 [Web 版使用与部署指南](docs/WEB.md)，日常维护见 [运维与迁移指南](docs/OPERATIONS.md)。

## 许可证

项目自有代码采用 [PolyForm Noncommercial License 1.0.0（非商业许可）](LICENSE)。
