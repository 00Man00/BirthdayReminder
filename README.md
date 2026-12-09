# 念念 · BirthdayReminder

念念是一款离线 Android 生日提醒工具。把亲友的生日、喜好和送过的礼物记在手机里，到日子前留出时间准备，生日当天也能记得送上祝福。

**v0.15.0** · Android 8.0+ · 无需登录

## 能做什么

- **记生日、收提醒** · 支持公历、农历和闰月，可给每位亲友设置不同的提醒节点。点开系统通知可以查看生日详情、稍后再提醒，或标记已祝福。
- **在桌面看倒计时** · 添加「念念」小组件，查看最近生日。可以更换底色、设置背景照片并调节透明度和模糊程度。
- **记录礼物和灵感** · 在生日详情记录送过的礼物，按年份回看。在礼物灵感库里先收藏想法，选定亲友或实际送出后可以关联到记录。
- **记下亲友喜好** · 用关系分组、头像、喜好标签和带照片的随手记整理亲友资料。随手记也可转为礼物灵感。
- **回顾年度心意** · 按年查看送出的礼物、涉及的亲友、已记录的金额、新增灵感和随手记。可以查看每月趋势并保存年度回顾卡片，金额和姓名可自行选择是否显示。

联系人、礼物、设置和随手记存放在设备本地。断网时可以编辑记录、接收本地通知和查看小组件。需要邮件时可另行配置 SMTP，邮件发送需要联网。

换手机前可导出 JSON，安装后再导入。备份包含联系人、礼物、喜好、随手记和相关照片，也兼容原 Web 版的 `schemaVersion: 1` 备份。备份文件需私下保存，SMTP 授权码需在新设备重新配置。

## 应用截图

<img src="docs/images/android-v0.15.0-annual-review.png" alt="年度心意页，显示礼物汇总和每月趋势" width="270"> <img src="docs/images/android-v0.15.0-widget.png" alt="Android 桌面上的念念生日倒计时小组件" width="270">

截图来自 v0.15.0 的 Android 模拟器，使用示例数据。

## 下载与安装

- **下载 v0.15.0 正式版** · [直接下载已签名 APK](https://github.com/00Man00/BirthdayReminder/releases/download/v0.15.0/niannian-android-v0.15.0.apk) · [版本说明](https://github.com/00Man00/BirthdayReminder/releases/tag/v0.15.0) · [SHA-256 校验文件](https://github.com/00Man00/BirthdayReminder/releases/download/v0.15.0/SHA256SUMS.txt)。无需登录 GitHub。
- **开发测试** · 登录 GitHub，从 `main` 最近一次成功的 [Android APK 构建](https://github.com/00Man00/BirthdayReminder/actions/workflows/android-apk.yml?query=branch%3Amain) 下载 `app-debug.apk`。产物保留 14 天。调试包使用独立签名。
- **历史版本** · [v0.9.2 正式版](https://github.com/00Man00/BirthdayReminder/releases/tag/v0.9.2)。

在 Android 设备上打开 APK，按系统提示允许安装。已有同签名的正式版可直接覆盖升级。首次使用时允许通知，并在提醒设置中安排一条测试通知。遇到签名冲突时，先在旧版中导出 JSON 备份，卸载会移除应用在设备上的数据。

## 从源码构建

使用 JDK 17、Gradle 8.13、Android SDK 36 和 Build Tools 35.0.0。在仓库根目录运行以下命令。

```bash
cd android
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

调试包位于 `android/app/build/outputs/apk/debug/app-debug.apk`。Release 构建输出 `android/app/build/outputs/apk/release/app-release-unsigned.apk`，安装前需签名。详见 [Android 实施说明](docs/ANDROID_APP_IMPLEMENTATION.md)。

## 产品历程

| 阶段 | 实现与取舍 |
| --- | --- |
| [Web MVP](https://github.com/00Man00/BirthdayReminder/tree/archive/web-online) | 先验证记录生日、计算下一次生日和自动发邮件的流程。使用 OpenAI Sites、Cloudflare D1、Resend 和 GitHub Actions。已归档，停止维护。 |
| [Android WebView 联网版](https://github.com/00Man00/BirthdayReminder/tree/archive/android-webview) | 增加可安装的手机入口和私人访问口令，应用仍依赖 Web 站点。已归档，停止维护。 |
| Android 原生离线版 | 为了适应网络受限的使用场景，把联系人、日期计算和提醒放到手机上。后续陆续加入小组件、礼物记录、灵感库、亲友档案和年度心意。当前在 `main` 维护。 |

## 许可证

项目自有代码采用 [PolyForm Noncommercial License 1.0.0](LICENSE)。此前版本的授权见 [许可历史](LICENSE-HISTORY)，农历库的授权见 [第三方许可](THIRD_PARTY_NOTICES.md)。
