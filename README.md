# TimeGuard v2.1.1

Android 8.0 以上的离线应用使用提醒工具。包名 `app.timeguard.android`，版本号 211，目标 API 35。运行不需要网络、Root、账号或服务器。

[![Android CI](https://github.com/weiguang2345/TimeGuard/actions/workflows/android-ci.yml/badge.svg?branch=main)](https://github.com/weiguang2345/TimeGuard/actions/workflows/android-ci.yml?query=branch%3Amain)
[![最新版本](https://img.shields.io/github/v/release/weiguang2345/TimeGuard?label=release&sort=semver)](https://github.com/weiguang2345/TimeGuard/releases/latest)
[![下载量](https://img.shields.io/github/downloads/weiguang2345/TimeGuard/total?label=downloads)](https://github.com/weiguang2345/TimeGuard/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](#)
[![License](https://img.shields.io/github/license/weiguang2345/TimeGuard?label=license)](LICENSE)

[下载](#下载) · [功能](#功能) · [首次配置](#首次配置) · [隐私政策](PRIVACY.md) · [安全政策](SECURITY.md) · [版本记录](CHANGELOG.md) · [测试说明](docs/2.1.1-checks.md) · [问题反馈](https://github.com/weiguang2345/TimeGuard/issues/new/choose)

## 下载

- **最新版 v2.1.1**：[TimeGuard-v2.1.1.apk](https://github.com/weiguang2345/TimeGuard/releases/download/v2.1.1/TimeGuard-v2.1.1.apk)
- **校验文件**：[SHA256SUMS](https://github.com/weiguang2345/TimeGuard/releases/download/v2.1.1/SHA256SUMS)
- **历史版本**：[v2.0.0](https://github.com/weiguang2345/TimeGuard/releases/tag/v2.0.0) · [v1.1.0](https://github.com/weiguang2345/TimeGuard/releases/tag/v1.1.0) · [全部 Releases](https://github.com/weiguang2345/TimeGuard/releases)

v1.1.0、v2.0.0 与 v2.1.1 使用同一把正式签名证书，可直接覆盖升级。升级前建议先在应用内导出备份；卸载会删除本地记录。

## 功能

- **完全离线**：无 INTERNET 权限，无广告、遥测、崩溃上报或自动更新。
- **使用前先承诺**：写下用途和时长，到点后回看理由，再决定结束或加时。
- **多种确认方式**：直接确认、口算、冷静期；支持全局禁用时段与单次跳过。
- **独立放行计时**：每个受管应用分别计时；切出、熄屏或切换应用不会重置或拉长截止时间。
- **主动结束**：连接 Shizuku 后，可在确认页强制停止目标应用；首次启用需明确同意，可随时关闭。
- **记录与备份**：今日时间轴、近 7 天与近 30 天统计、理由墙，以及含历史的本地 JSON 备份。

## 界面预览

<p align="center">
  <img src="docs/screenshots/v20-today.png" width="23%" alt="主页">
  <img src="docs/screenshots/v20-gate.png" width="23%" alt="拦截确认">
  <img src="docs/screenshots/v20-week.png" width="23%" alt="统计">
  <img src="docs/screenshots/v20-settings.png" width="23%" alt="设置">
</p>

<p align="center">主页 · 拦截确认 · 统计 · 设置（v2.0.0 截图，虚构数据）</p>

## 首次配置

1. 打开「设置 → 服务与权限」，按提示开启无障碍服务；如需主动结束应用，再启动 Shizuku 并授权。
2. 在「应用」中打开需要管理的应用开关。
3. 在「设置」选择确认方式，按需配置禁用时段或常驻通知。

vivo / iQOO 等系统的后台保活说明见 [docs/POWER.md](docs/POWER.md)。未在全部品牌真机上验证，不能保证所有机型都持续驻留后台。

## 开发与构建

源码使用 Java 和 Android 原生 View，Gradle 8.11.1 + Android Gradle Plugin 8.9.3，JDK 21。

- `android-ci.yml`：PR、主分支和版本标签触发，运行规则测试、Android 框架测试、APK 权限与一致性检查。
- `release.yml`：推送 `v*` 标签或手动触发，在 GitHub Actions 云端完成测试、构建、正式签名和 Release 发布。
- `codeql.yml`、`dependency-review.yml`：代码安全扫描与依赖审查。

推送标签即可发布新版本，签名密钥仅保存在 GitHub Actions Secrets 中，仓库不包含私钥或密码。首次本地构建可执行 `bash build-local.sh`，默认生成测试证书，不能替代正式签名。

## 许可证

本项目以 [GNU General Public License v3.0](LICENSE) 发布。第三方组件、参考项目和 Gradle Wrapper 的许可声明见 [licenses/](licenses/)。
