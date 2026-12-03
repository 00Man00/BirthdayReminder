# 念念 · Android 离线版

念念把亲友生日、提醒规则和备份保存在手机本地。支持公历与农历，无需注册或登录，在断网时也可以查看和编辑生日、接收本地通知。

**当前源码 v0.9.2** · `versionCode 12` · Android 8.0+（API 26）

[v0.9.2 源码](https://github.com/00Man00/BirthdayReminder/tree/f3b6bee29c2568e0cf3423a7f5e14a433fe4e37d) · [对应的 CI 构建](https://github.com/00Man00/BirthdayReminder/actions/runs/47027640469) · [v0.9.2 发布说明](https://github.com/00Man00/BirthdayReminder/releases/tag/v0.9.2) · [项目首页](https://github.com/00Man00/BirthdayReminder/tree/main)

[下载 Android v0.9.2 签名安装包](https://github.com/00Man00/BirthdayReminder/releases/download/v0.9.2/niannian-android-v0.9.2.zip)。下载后解压 ZIP，打开其中的 APK。

## v0.9.2 更新

生日倒计时小组件新增奶油白、雾蓝、石墨灰三种底色，可实时预览照片的透明度和模糊程度。倒计时和日期说明分开显示，在照片背景上也能看清。

<img src="docs/images/android-v0.9.2-widget-settings.png" alt="念念 Android v0.9.2 小组件设置界面，展示底色选项和照片调节" width="270">

*Android v0.9.2 小组件设置截图，使用示例资料。*

## 使用

1. 添加联系人，选择公历或农历生日，按需要设置每个人的提醒节点，例如提前 7 天和生日当天。
2. 允许系统通知。如设备提示，可在系统设置中允许「闹钟和提醒」。通知时机取决于设备权限和后台限制。
3. 在 Android 桌面添加「念念」小组件，可查看最近生日的倒计时和调整背景。
4. 需要邮件提醒时，在应用内设置 QQ、163 或自定义 SSL SMTP。邮件发送需要网络，SMTP 授权码通过 Android Keystore 加密保存在本机。
5. 使用 JSON 导入导出迁移生日资料，兼容原 Web 版的 `schemaVersion: 1`。备份含联系人资料，需私下保存。SMTP 授权码需在新设备上重新配置。

## 从源码构建

使用 JDK 17、Gradle 8.13 和 Android SDK 36。从仓库根目录进入 Android 工程后运行：

```bash
cd android
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

调试 APK 位于 `android/app/build/outputs/apk/debug/app-debug.apk`。正式 APK 更新需使用既有发布证书签名，签名和真机验收步骤见 [Android 实施说明](docs/ANDROID_APP_IMPLEMENTATION.md)。

应用由 Java 和原生 Android SDK 实现，联系人与设置存入 SQLite。系统通知由 AlarmManager 调度，邮件发送由 JobScheduler 在有网络时处理。

## 许可证

00Man00 有权授权的项目自有代码采用 [PolyForm Noncommercial License 1.0.0](LICENSE)。第三方组件沿用各自的许可证。此前有效授予的许可继续按原条款适用，原 MIT 文本见 [历史许可](LICENSE-MIT-HISTORY)。

农历库 `cn.6tail:lunar:1.7.7` 的 MIT 声明见 [第三方许可](THIRD_PARTY_NOTICES.md)。
