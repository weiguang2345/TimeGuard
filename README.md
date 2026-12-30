# TimeGuard v2.0.0

Android 8.0 以上的离线应用使用提醒工具。包名 `app.timeguard.android`，版本号 200，目标 API 35。运行不需要网络、Root、账号或服务器。

打开应用前写下理由、选好时长。到点后回看最初的打算，自行决定结束或加时。

[![TimeGuard Android CI](https://github.com/weiguang2345/TimeGuard/actions/workflows/android-ci.yml/badge.svg?branch=main)](https://github.com/weiguang2345/TimeGuard/actions/workflows/android-ci.yml?query=branch%3Amain)
[![最新版本](https://img.shields.io/github/v/release/weiguang2345/TimeGuard?label=release&sort=semver)](https://github.com/weiguang2345/TimeGuard/releases/latest)
[![下载量](https://img.shields.io/github/downloads/weiguang2345/TimeGuard/total?label=downloads)](https://github.com/weiguang2345/TimeGuard/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](#)
[![License](https://img.shields.io/github/license/weiguang2345/TimeGuard?label=license)](LICENSE)

[下载](#下载) · [使用与升级](#从-v110-升级) · [隐私政策](PRIVACY.md) · [安全政策](SECURITY.md) · [版本记录](CHANGELOG.md) · [耗电与实测](docs/POWER.md) · [测试报告](docs/验证说明.md) · [参与开发](CONTRIBUTING.md) · [问题反馈](https://github.com/weiguang2345/TimeGuard/issues/new/choose) · [讨论](https://github.com/weiguang2345/TimeGuard/discussions)

## 下载

- **最新正式版 v2.0.0**：[TimeGuard-v2.0.0.apk](https://github.com/weiguang2345/TimeGuard/releases/download/v2.0.0/TimeGuard-v2.0.0.apk)（约 105 KB，无网络权限）
- 校验：[SHA256SUMS](https://github.com/weiguang2345/TimeGuard/releases/download/v2.0.0/SHA256SUMS)，APK SHA-256：`a16a422d7f79e6a45fec7697936955454470847239aaac5cfc899d1c70339bc2`
- 历史版本：[v1.1.0](https://github.com/weiguang2345/TimeGuard/releases/tag/v1.1.0) · [全部 Releases](https://github.com/weiguang2345/TimeGuard/releases)
- 从 v1.1.0 升级请直接覆盖安装，旧版必须是同签名的 v1.1.0，不要先卸载或清除数据。

## 界面预览

<p align="center">
  <img src="docs/screenshots/v20-today.png" width="23%" alt="主页：今日前台时间轴与用途">
  <img src="docs/screenshots/v20-gate.png" width="23%" alt="拦截界面：回看理由并选择结束或加时">
  <img src="docs/screenshots/v20-week.png" width="23%" alt="统计页面：近七天使用记录">
  <img src="docs/screenshots/v20-settings.png" width="23%" alt="设置页面：确认方式、返回宽限与服务状态">
</p>

<p align="center">主页 · 拦截确认 · 统计 · 设置（虚构数据预览）</p>

## 从 v1.1.0 升级

直接点开 `TimeGuard-v2.0.0.apk`，选择系统安装界面的更新。旧版必须是同签名的 v1.1.0。不要先卸载或清除数据。自行编译的调试包和更早的独立包名版本不在此次覆盖范围内。

- 保留受管名单、外观、服务偏好和全局标签等。首次升级按包名顺序把各应用额外的意图标签与加时理由合入相应的全局列表，各组最多 24 项。旧版各应用独立的确认方式、禁用时段、上限和提醒不再生效。新的默认规则采用口算、30 秒返回宽限、无禁用时段，可在「设置」统一更改。
- 首次启动将 v1.1.0 尚存的最多 500 条明细迁移到本机数据库。保留原来的放行时间、理由、计划时长和已累计的实际时长。旧版没有保存每次离开的时间戳，其时间轴用开始时间加累计时长估算，详情标注「旧版记录」。无法恢复已被旧版清理的明细，也无法追溯修正之前的计时误差。
- 系统可能在更新或重启后暂停服务。打开一次 TimeGuard，检查「设置」中的服务状态。显示「已配置完成」即可使用，仍可手动点进服务页调整。

## 首次配置

1. 点「设置 → 服务与权限」，推荐自动双通道。先手动开启「TimeGuard · 应用切换提醒」无障碍服务。仅无障碍模式不需要额外悬浮窗授权。
2. 如使用 Shizuku，请先启动它，点「Shizuku 增强」并授权。连接成功后显示「任务监听已连接」。需要在无障碍断开时使用独立 Shizuku 拦截的用户，还需允许悬浮窗。仅 Shizuku 模式自动启用常驻通知。
3. 在「应用」搜索并打开管理开关。建议先选择普通娱乐软件，避免限制紧急通信、支付、输入法或导航工具。应用仅列出系统可见且有启动入口的候选项。
4. 在「设置」选定全局确认方式。直接确认、口算和冷静期都需要填写用途和时长。自己输入标签后点 ＋ 可收藏。选择口算时，输对答案后按回车直接放行，多题逐次回车。冷静期仅在对应模式显示，倒计时结束仍需确认。
5. 若需要停用，可关闭「启用守护」，也可在常驻通知里暂停。从暂停恢复后，若仅使用无障碍且当前应用没有窗口切换事件，切出再返回可触发识别。

## vivo 和 iQOO

- 优先试用双通道与系统默认省电设置。若清理后台或锁屏后常常漏拦，在 OriginOS 的应用管理中检查自启动、后台活动和电池使用权限。入口名称因版本而异。
- 「设置 → 隐藏最近任务卡片」默认关闭。开启后保留桌面图标、系统管理入口和必要的系统提示。需在多任务界面给应用加锁时请保留卡片。
- 「服务与权限 → 常驻状态通知」是可选项。开启后使用低优先级前台服务。单独依赖 Shizuku 时该服务自动开启，建议允许通知。
- 「Shizuku 辅助保活」需单独确认，只尝试把本应用加入系统电池优化例外，可通过同一入口或系统电池设置恢复。系统可能拒绝这项操作。关闭守护、退出 Shizuku 或撤销授权都不会自动撤销已经写入的电池例外。系统例外无法保证厂商永不冻结后台进程。
- HyperOS、MIUI、ColorOS、MagicOS、EMUI 等系统在应用内有对应引导，未在全部品牌真机上验证。应用不依赖 Root，也不会自动重启被用户强制停止的应用。

## 计时如何计算

**计划倒计时** 从放行时开始，以 Android 的单调时钟为准。离开和熄屏不会延长截止时间。同一段使用期间系统校时不改变剩余时长。若计划使用 5 分钟，先用 2 分钟，切出 20 秒后返回，剩余 2 分 40 秒。用到计划结束的实际前台时长是 4 分 40 秒。

**实际使用时长** 只累计收到的前台使用片段，按毫秒入库，界面显示到秒。系统输入法和部分系统临时弹窗不视为离开。跨午夜按当地日期切分前台片段，只在开始日记一次打开。点开记录查看完整起止时间与计划、实际时长。

**返回宽限** 对所有受管应用生效，范围 0–3600 秒。离开时间严格小于宽限且计划仍有效时免再次确认。宽限期间切换多个普通应用不会刷新宽限。直接切到另一受管应用结束上一段。后台到期不覆盖无关应用，返回时开始新确认。使用途中有全局禁用时段开始时，弹出禁用提示。

**到期和跳过** 到期可结束使用，或选择新时长并填写加时理由。每次加时单独记账，可多次加时。全局禁用支持多个时段和按星期重复，跨午夜按起始日匹配。点「本次跳过」只对本次放行有效，仍需正常确认。点击「我不用了」记录一次主动放弃。

**运行方式** 无障碍仅订阅窗口状态，不读取节点和页面文字，不截屏或模拟手势。Shizuku 通过任务切换事件提供第二路信号。两路按事件时间排序去重，命中即请求覆盖。疑似离开确认窗时复核 105 毫秒。前台使用时按截止点、禁用边界和最长 30 秒的保存间隔调度。常驻通知可用系统倒计时控件显示剩余时间，不需要应用每秒发送新通知。没有后台高频轮询。

**适用范围** 厂商冻结、强制停止、窗口事件迟发或缺失、小窗、分屏、应用分身和禁止覆盖的页面可能影响准确度。不能保证零延迟或百分之百拦截。进程被杀时最近一次保存后未写入的片段可能丢失。重新启动后会要求再次确认，不使用历史数据推算未观测的后台时长。

## 记录和备份

- 「记录」展示今日 24 小时时间轴、近 7 天的条纹图和近 30 天的灰度热力图。周、月视图是以所选日期为终点的滚动区间。点日期格或某天条纹可下钻。总时长按小时、分钟、秒显示。打开、加时和主动放弃分开计数。重复理由提醒仅统计当日同一应用相同用途的打开次数。
- 「筛选」按日期、应用名称或包名、理由关键字过滤。点排行和理由墙条目可快速筛选。选择「重置」回到今天。
- 本机 SQLite 默认保留明细。清理时先选择日期、预览数量并确认。只删除所选日零点之前已经结束的记录。建议清理前先备份。
- 「导出备份」将名单、全局规则、外观及完整历史保存为明文 JSON。文件含应用名、包名和使用理由，请保存到受信任的本地目录。v2 备份恢复会替换现有设置与全部明细，v1 仅恢复支持的全局偏好和名单，保留现有历史。导入前先检查字段与范围，展示记录数、可用和跳过的应用数。单个文件上限 16 MiB。若名单非空但没有可用应用，取消导入。系统授权、服务开关和正在进行的计时不会随备份转移。
- Android 权限清单中无 INTERNET 或网络状态权限。系统文件选择器请求仅限本地，应用不含广告或远程统计。Shizuku 是独立的第三方应用。

## 隐私与安全

- 完全离线：数据仅保存在应用私有目录，不收集、不上传；安装包无网络权限，不含广告、遥测、崩溃上报或自动联网更新。权限用途、数据删除方式见 [隐私政策](PRIVACY.md)。
- 漏洞请在 [GitHub Security Advisories](https://github.com/weiguang2345/TimeGuard/security/advisories/new) 私下报告，签名指纹和 APK 校验值见 [安全政策](SECURITY.md)。

## 工程与构建

完整应用源码和测试在 app/src 下。采用 Java 与 Android 原生 View 实现 Material 风格界面，避免将 Compose 运行库加载到拦截路径中。原应用的心算题库规则经改写保留，窗口检测和界面独立实现。没有申请 INTERNET、QUERY_ALL_PACKAGES、使用情况访问、截图或存储权限。

交付的 APK 使用 Linux 本地构建脚本。手机运行时无需联网。以下首次同步涉及的下载仅用于开发电脑。

### Windows / Android Studio

1. 解压到本机目录，打开包含 settings.gradle 的 TimeGuard 文件夹。使用 JDK 17 或 21，在 SDK Manager 中安装 Android SDK Platform 35 和 Build Tools 35.0.0。
2. 确认 Android Studio 能定位 SDK。首次 Gradle 同步需下载 Gradle、Android Gradle Plugin 和测试依赖。工程内包含 Gradle 8.11.1 Wrapper 与本地 Shizuku API 依赖。
3. 使用 Android Studio 的 Run 或在已配置 JDK 和 ANDROID_HOME 的 PowerShell 中运行下列命令。

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

调试安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。也可用 Build 菜单创建自己签名的 APK。交付包使用与 v1.1.0 相同的本地证书，源码不含签名私钥。用新证书构建的同包名应用无法直接覆盖交付包。卸载会删除数据，计划长期自行维护时，建议第一次就使用自己的签名。

### Linux 离线构建

已安装 SDK 35、Build Tools 35.0.0、JDK 21、zip 后设置 ANDROID_SDK_ROOT，执行 `bash build-local.sh`。脚本运行 AAPT2、javac、D8、zipalign 与 apksigner，产物为 `build/local/TimeGuard.apk`。首次自动生成本地测试证书。可用 TG_KEYSTORE 和 TG_PASS 环境变量指定自己的密钥库及密码。默认密码仅用于本机开发。执行 `bash test.sh` 可独立运行 Java 规则测试，不需要 Android SDK。

### 持续集成

- `android-ci.yml`：主分支、版本标签、面向主分支的 PR 和手动触发；运行规则测试、构建并用一次性证书校验 APK（含无网络权限检查）、版本与包名一致性检查，以及 API 26/30/35 的 Robolectric 框架测试。测试依赖与 Robolectric SDK jar 带缓存，失败时保留测试报告附件。
- `codeql.yml`：对 Java 源码执行 CodeQL 安全扫描。
- `dependency-review.yml`：在 PR 中检查新增依赖的高危漏洞。
- Dependabot 按月检查 Actions 与 Gradle 依赖，次要和补丁更新分组提交；Gradle 大版本以及 AGP、Gradle Wrapper 工具链更新暂缓自动升级，需人工评估。

### 模块

| 类 | 功能 |
| --- | --- |
| Main、Ui、Gate、OptionDialogs | 应用管理、设置、数据图表与独立窗口 |
| Engine、Usage、WindowRule、Policy、Data | 事件排序、计时、返回宽限、禁用边界、口算与偏好 |
| Records、Journal | 前台片段、SQLite、本地统计与图表 |
| Options、Backup | 选项、题目生成、本地配置导入导出 |
| Watcher | 仅订阅窗口状态事件，无节点树读取及模拟手势权限 |
| Bridge、TaskSource | Shizuku 生命周期、前台任务事件、可撤销的电池例外 |
| App、Keep、Boot | 运行状态、可选前台通知和启动恢复 |

### 第三方来源

- [给一个理由](https://github.com/randi0818/reason-app) 是 v2 记录页面和交互的主要参考。图表、事件处理和数据库使用 Java 与 Android 原生 API 重新编写。参考项目许可附于 licenses。
- [TimeLock 2.1](https://github.com/kokoroyi/TimeLock/tree/a2718f033511b5a2223ea01a99b1f94111f2c95b) 提供交互和题库参考，MIT 声明见 licenses。
- [Shizuku API](https://github.com/RikkaApps/Shizuku-API) 13.1.5 的 api、provider、aidl、shared 四个 classes.jar 取自 Maven Central 的 dev.rikka.shizuku AAR，MIT 声明随附。应用不内置 Shizuku 管理器。
- AndroidX Annotation 1.3.0 仅编译时使用，Gradle Wrapper 采用上游 8.11.1 版本。相关许可在 licenses 中。
- 参考 [GKD](https://github.com/gkd-kit/gkd) 的后台运行思路，未打包 GKD 代码或规则。
- [Shizuku 使用说明](https://shizuku.rikka.app/zh-hans/guide/setup/) 和 [Android Doze 文档](https://developer.android.com/training/monitoring-device-state/doze-standby) 可用于排查重启和待机限制。

## 测试与截图

[验证说明与真机验收清单](docs/验证说明.md) 包含安装包摘要、测试范围和未验证的部分。界面样图见 docs/screenshots 文件夹，来自 Android 测试框架的原生视图渲染。

## 许可证

本项目以 [GNU General Public License v3.0](LICENSE) 发布。第三方组件、参考项目和 Gradle Wrapper 的许可声明保留在 [licenses/](licenses/)。
