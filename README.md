# 念念 · BirthdayReminder

念念是一款支持公历和农历的生日提醒工具。把亲友的生日记下来，提前留出时间准备礼物，生日当天也能记得送上祝福。

**当前产品 · Android 离线版 v0.9.2** · Android 8.0+ · 无需登录

[Android 使用与构建说明](https://github.com/00Man00/BirthdayReminder/blob/codex/android-offline-mainland/README.md) · [v0.9.2 源码](https://github.com/00Man00/BirthdayReminder/tree/f3b6bee29c2568e0cf3423a7f5e14a433fe4e37d) · [v0.9.2 发布说明](https://github.com/00Man00/BirthdayReminder/releases/tag/v0.9.2)

[下载 Android v0.9.2 签名安装包](https://github.com/00Man00/BirthdayReminder/releases/download/v0.9.2/niannian-android-v0.9.2.zip)。下载后解压 ZIP，打开其中的 APK。

## 产品体验

- **记录生日** · 支持公历、农历与闰月，可为每个人单独设置提前几天提醒。
- **接收提醒** · 通过 Android 系统通知提醒，桌面小组件可显示最近生日的倒计时。v0.9.2 增加了三种底色，以及照片透明度与模糊程度的实时预览。
- **备份和迁移** · 可导出本地 JSON，也能导入早期网页版的兼容备份。需要邮件提醒时，可配置 QQ、163 或自定义 SSL SMTP，发送邮件时需要联网。

<img src="https://raw.githubusercontent.com/00Man00/BirthdayReminder/58cbe9f93439f00de2166d8f8f6d54c426274fe3/docs/images/android-v0.9.2-widget-settings.png" alt="念念 Android v0.9.2 小组件设置界面，展示三种底色、照片透明度和模糊程度的实时预览" width="270">

*Android v0.9.2 小组件设置截图，使用示例资料。*

## 产品是怎么迭代的

第一版先用 Web 完成「记录生日 → 计算下一次生日 → 发邮件提醒」的流程。联网 Android 版尝试用手机入口和访问口令简化登录，仍依赖站点访问。为适应中国大陆的网络环境，离线版把联系人存储、日期计算和通知调度放到手机上，邮件作为可选功能。

| 分支 | 用途 |
| --- | --- |
| [main](https://github.com/00Man00/BirthdayReminder/tree/main) | 默认分支、作品集入口和原始 Web 版。使用 ChatGPT 登录、Cloudflare D1 和 Resend。 |
| [codex/android-apk-auth](https://github.com/00Man00/BirthdayReminder/tree/codex/android-apk-auth) | 历史 Android 联网方案。通过 WebView 打开站点，使用访问口令。 |
| [codex/android-offline-mainland](https://github.com/00Man00/BirthdayReminder/tree/codex/android-offline-mainland) | 当前原生 Android 版。SQLite 本地存储，支持系统通知和可选 SMTP 邮件。 |

Web 版的本地运行、部署与验证步骤见 [Web 版使用与部署指南](docs/WEB.md)，日常维护见 [运维与迁移指南](docs/OPERATIONS.md)。

## 许可证

00Man00 有权授权的项目自有代码采用 [PolyForm Noncommercial License 1.0.0](LICENSE)。第三方组件沿用各自的许可证。此前有效授予的许可继续按原条款适用，原 MIT 文本见 [历史许可](LICENSE-MIT-HISTORY)。
