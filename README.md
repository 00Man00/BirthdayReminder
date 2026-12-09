# 念念 · Android 离线版

念念把亲友的生日、喜好、随手记和礼物保存在手机本地。支持公历、农历和闰月，无需注册或登录。断网时也可以查看和编辑记录、接收本地通知。

**当前源码 · v0.15.0** · `versionCode 18` · Android 8.0+（API 26）

[Android 离线版源码](https://github.com/00Man00/BirthdayReminder/tree/codex/android-offline-mainland) · [项目首页](https://github.com/00Man00/BirthdayReminder/tree/main)

## 下载与安装

- **体验 v0.15.0** · 打开 [Android APK 构建记录](https://github.com/00Man00/BirthdayReminder/actions/workflows/android-apk.yml?query=branch%3Acodex%2Fandroid-offline-mainland)，在成功构建的 Artifacts 中下载 `app-debug.apk`。下载需登录 GitHub，产物保留 14 天。覆盖安装时需使用与已安装版本相同的签名证书。
- **下载 v0.9.2 正式版** · [签名安装包（ZIP）](https://github.com/00Man00/BirthdayReminder/releases/download/v0.9.2/niannian-android-v0.9.2-noncommercial.zip)。解压后打开 APK。

## v0.15.0 更新

- 从侧边菜单打开「年度心意」，按年回顾正式礼物、涉及的亲友、已记录金额、新增灵感和随手记。支持切换金额与数量趋势、查看每月礼物，以及按联系人当前关系分组汇总。
- 正式礼物可填写实际送礼日期。缺少日期的旧记录按所属生日年份计入年度，在回顾中单独列出；缺少金额的记录单独计数。历史祝福次数因缺少完整记录而省略。详见 [统计口径与数据迁移](docs/ANDROID_APP_IMPLEMENTATION.md#0150-年度心意)。
- 年度回顾卡片可预览并保存为 PNG。默认仅显示汇总，保存前可分别选择显示金额和姓名。

## 此前更新

- **v0.14.0 · 亲友档案** · 自定义头像、关系分组、喜好标签和带照片的随手记。可在联系人列表按分组筛选，并将随手记转为礼物灵感。界面跟随系统深色模式。
- **v0.13.0 · 礼物灵感** · 从侧边菜单收藏与筛选礼物。可在想好送给谁之后再关联亲友，送出时将灵感转入正式记录。
- **v0.12.0 · 礼物记录** · 在生日详情记录本次礼物，填写可选的金额、店铺和商品链接，按生日年份回看。

## 使用

1. 添加联系人，选择公历或农历生日，并按需要设置每个人的提醒节点，例如提前 7 天和生日当天。
2. 在提醒设置中查看下一次提醒时间和通知权限。可点「1 分钟后测试通知」验证通知。如设备提示，可在系统设置中允许「闹钟和提醒」。通知时机取决于设备权限和后台限制。
3. 点开生日提醒可查看本次生日详情，选择「晚点提醒」或「标记已祝福」。标记后会停止这次生日的后续提醒，可撤销。
4. 在 Android 桌面添加「念念」小组件，可查看最近生日的倒计时，调整底色、照片透明度和模糊程度。
5. 需要邮件提醒时，可在应用内设置 QQ、163 或自定义 SSL SMTP。邮件发送需要网络，SMTP 授权码通过 Android Keystore 加密保存在本机。
6. 用 JSON 备份联系人、喜好、随手记、礼物记录、灵感和相关照片。支持恢复早期 Android 备份及原 Web 版的 `schemaVersion: 1` 备份。备份含联系人资料，需私下保存。SMTP 授权码需在新设备上重新配置。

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
