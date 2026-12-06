# 念念 · Android 离线版

念念把亲友生日、提醒规则和礼物记录保存在手机本地。支持公历、农历和闰月，无需注册或登录。断网时也可以查看和编辑生日、接收本地通知。

**当前源码 · v0.12.0** · `versionCode 15` · Android 8.0+（API 26）

[v0.12.0 源码](https://github.com/00Man00/BirthdayReminder/tree/e386e31eb661d6639c27d5d62d681817d4b382a4) · [项目首页](https://github.com/00Man00/BirthdayReminder/tree/main)

## 下载与安装

- **体验 v0.12.0** · 在 [GitHub Actions 构建](https://github.com/00Man00/BirthdayReminder/actions/runs/47639524889) 的 Artifacts 中下载 `app-debug.apk`，解压后打开 APK。下载需登录 GitHub，构建产物有保留期限。调试包和正式包使用不同签名，已装正式版时无法用调试包覆盖安装。
- **下载 v0.9.2 正式版** · [签名安装包（ZIP）](https://github.com/00Man00/BirthdayReminder/releases/download/v0.9.2/niannian-android-v0.9.2-noncommercial.zip)。解压后打开 APK。

## v0.12.0 更新

在联系人列表里点开联系人即可进入生日详情。详情页会显示最近一次礼物记录，点「记一笔」就能添加，点「查看记录」可按年份回顾。

新增礼物时，默认归到当前所看的那次生日，也可手动改年份。填礼物名称即可保存，金额可选。店铺或平台、商品链接和备注放在「更多」里，商品链接会随礼物一起备份。

## 使用

1. 添加联系人，选择公历或农历生日，并按需要设置每个人的提醒节点，例如提前 7 天和生日当天。
2. 在提醒设置中查看下一次提醒时间和通知权限。可点「1 分钟后测试通知」验证通知。如设备提示，可在系统设置中允许「闹钟和提醒」。通知时机取决于设备权限和后台限制。
3. 点开生日提醒可查看本次生日详情，选择「晚点提醒」或「标记已祝福」。标记后会停止这次生日的后续提醒，可撤销。
4. 在 Android 桌面添加「念念」小组件，可查看最近生日的倒计时，调整底色、照片透明度和模糊程度。
5. 需要邮件提醒时，可在应用内设置 QQ、163 或自定义 SSL SMTP。邮件发送需要网络，SMTP 授权码通过 Android Keystore 加密保存在本机。
6. 用 JSON 导入导出联系人和礼物记录，支持导入原 Web 版的 `schemaVersion: 1` 备份。备份含联系人资料，需私下保存。SMTP 授权码需在新设备上重新配置。

<img src="docs/images/android-v0.9.2-widget-settings.png" alt="念念小组件设置，展示底色与照片调节" width="270">

*小组件示意图，截于 Android v0.9.2，使用示例资料。*

## 从源码构建

使用 JDK 17、Gradle 8.13 和 Android SDK 36。从仓库根目录进入 Android 工程后运行以下命令。

```bash
cd android
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

调试 APK 位于 `android/app/build/outputs/apk/debug/app-debug.apk`。正式 APK 更新需使用既有发布证书签名，签名和真机验收步骤见 [Android 实施说明](docs/ANDROID_APP_IMPLEMENTATION.md)。

应用由 Java 和原生 Android SDK 实现，联系人与设置存入 SQLite。系统通知由 AlarmManager 调度，邮件发送由 JobScheduler 在有网络时处理。

## 许可证

项目自有代码采用 [PolyForm Noncommercial License 1.0.0（非商业许可）](LICENSE)。

第三方依赖的授权信息见 [第三方许可](THIRD_PARTY_NOTICES.md)。
