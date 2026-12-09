# 念念 Android 离线版交接

当前开发基线为 GitHub 仓库的 `main`。迁移由 v0.15.0 的 `4b46df4b27727a45d80049fdf40645a1bd69e7a3` 起步，版本保持 `versionName 0.15.0`、`versionCode 18`、`applicationId com.manleo.niannian`，最低 Android 8.0（API 26）。

## 构建与验证

- [Android 实施说明](docs/ANDROID_APP_IMPLEMENTATION.md) 记录功能、构建命令、SQLite 迁移和覆盖安装要点。
- [Android APK 工作流](https://github.com/00Man00/BirthdayReminder/actions/workflows/android-apk.yml) 在 `main` 的 push 上运行，也可手动运行。工作流执行单元测试，生成 Debug 和未签名 Release APK。
- v0.15.0 迁移前的 [基线构建](https://github.com/00Man00/BirthdayReminder/actions/runs/48245009007) 已通过。重点回归公历、农历和闰月换算、通知调度、Widget、礼物日期、年度统计、旧版 JSON 导入和 SQLite 升级。
- 发送邮件时使用用户在设备中配置的 SMTP。发布签名使用已有证书，签名材料和私有业务备份均在本机 Git 忽略目录保存。更新已有正式安装时，先核对证书与原签名一致。

## 后续开发

从最新 `origin/main` 开始。保持原生 Android 项目结构，并为仓库整理类变更保留当前业务版本。SQLite 数据库、备份格式和包名直接影响覆盖安装与数据恢复。

开发或测试时使用示例联系人和测试数据。保留本机正式 APK、签名材料和个人备份，提交前检查暂存文件。

## 历史方案

- [原 Web 在线版](https://github.com/00Man00/BirthdayReminder/tree/archive/web-online) 保留旧站点源码、部署和运维资料。
- [Android WebView 联网版](https://github.com/00Man00/BirthdayReminder/tree/archive/android-webview) 保留访问口令方案。历史讨论见 [PR #1](https://github.com/00Man00/BirthdayReminder/pull/1) 和 [PR #2](https://github.com/00Man00/BirthdayReminder/pull/2)。
- 历史 `.github/workflows/reminders.yml` 随归档分支保留，旧 GitHub 调度已停用，日常提醒由 Android 应用处理。
