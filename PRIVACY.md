# 隐私政策

生效日期：2026 年 12 月 30 日
适用版本：TimeGuard v2.0.0（versionCode 200）

TimeGuard 是一款完全离线运行的应用使用提醒工具。本政策依据仓库内的实际源码和 Android 清单编写，说明应用会接触哪些数据、为什么需要各项权限，以及如何删除数据。

## 一句话说明

TimeGuard 不收集、不上传、不分享任何个人信息。安装包没有声明 `INTERNET` 或网络状态权限，不包含广告、统计、崩溃上报、账号系统或自动联网更新。

## 数据保存在哪里

所有应用数据都保存在手机的应用私有目录中，其他应用无法读取：

- **偏好设置**（`SharedPreferences`，文件名为 `timeguard`）：受管应用名单、全局确认方式、返回宽限、禁用时段、外观、服务偏好、用途标签、备份格式版本等。
- **使用记录**（SQLite 数据库 `usage.db`）：每次打开受管应用时的应用名、包名、填写理由、计划时长、实际前台片段起止时间、加时记录、主动放弃记录与跨日切分结果。

应用在清单中设置了 `android:allowBackup="false"`，上述数据不会进入系统的云备份或设备迁移备份。

### 导出备份

「导出备份」由用户主动触发，通过系统文件选择器（`ACTION_CREATE_DOCUMENT`）把设置与完整历史写成明文 JSON，保存到用户自己选择的本机位置。备份文件包含应用名、包名、使用理由和历史记录，请妥善保管；应用不会上传该文件。「导入备份」只读取用户通过系统文件选择器（`ACTION_OPEN_DOCUMENT`）选中的本地文件。

## 权限与用途

| 权限或能力 | 用途 | 是否必需 |
| --- | --- | --- |
| 无障碍服务（`TimeGuard · 应用切换提醒`） | 仅订阅窗口状态变化事件（`typeWindowStateChanged`），用于判断前台应用是否在受管名单内、是否处于返回宽限。服务配置明确 `canRetrieveWindowContent="false"`、`canPerformGestures="false"`：不读取页面内容或节点文字，不截屏，不模拟点击或手势。 | 使用无障碍模式时必需 |
| Shizuku（`moe.shizuku.manager.permission.API_V23`） | 可选。经用户在 Shizuku 中授权后，绑定本地用户服务 `TaskSource`，读取任务切换事件作为第二路前台信号。不内置 Shizuku 管理器，不授予时仍可使用无障碍模式。 | 可选 |
| 悬浮窗（`SYSTEM_ALERT_WINDOW`） | 在受管应用到期或需要再次确认时显示理由、时长与「结束 / 加时」确认界面（`TYPE_APPLICATION_OVERLAY`）。仅用于本应用自己的提醒界面。 | 使用悬浮确认或仅 Shizuku 拦截时需要 |
| 通知（`POST_NOTIFICATIONS`） | 显示常驻守护通知、暂停入口，以及可选的系统倒计时通知。 | 可选 |
| 前台服务（`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`） | 仅在用户开启常驻通知，或仅使用 Shizuku 模式时运行低优先级前台服务，保持事件监听可用；通知始终可见。 | 随守护设置启用 |
| 开机与更新后恢复（`RECEIVE_BOOT_COMPLETED`） | 设备重启或应用更新后，恢复用户已经启用的守护服务，不会自动弹出界面。 | 用户启用守护后生效 |
| 电池优化例外（Shizuku 辅助保活） | 仅当用户单独确认后，尝试把本应用加入系统电池优化白名单；可在系统电池设置或应用内同一入口撤销。关闭守护或撤销 Shizuku 授权不会自动移除已加入的例外。 | 可选 |

## 网络与第三方

- 正式安装包未申请 `INTERNET`、`ACCESS_NETWORK_STATE`、`ACCESS_WIFI_STATE`、`CHANGE_NETWORK_STATE`、`CHANGE_WIFI_STATE` 等网络权限，应用代码中不包含网络请求、广告、遥测或崩溃收集逻辑。
- 安装包内附带 [Shizuku API](https://github.com/RikkaApps/Shizuku-API) 的客户端库，用于与用户自行安装的 Shizuku 应用通信；通信仅发生在设备本机，不经过网络。Shizuku 本身是独立第三方应用，其行为受其自身政策约束。
- 其余第三方组件与参考项目仅涉及编译工具或界面思路，不参与运行时数据收集，许可声明见 [licenses/](licenses/)。

## 数据删除

- 在应用「记录 → 清理」中可按日期预览并删除所选日期之前已经结束的记录。
- 在系统设置中清除 TimeGuard 的应用数据或卸载应用，会删除全部本地偏好设置和 `usage.db`。
- 用户导出的 JSON 备份文件由用户自行保存在所选位置，应用不会保留对其的访问，也不会删除；请自行清理。

## 政策变更

本政策随仓库更新，历史版本可在 Git 提交记录中查看。若未来版本改变数据处理方式，会在更新说明中明确说明。当前版本没有联网功能，任何需要联网的新功能都不会在未告知用户的情况下加入。

## 联系与反馈

一般问题请通过 [GitHub Issues](https://github.com/weiguang2345/TimeGuard/issues/new/choose) 反馈。安全漏洞请按 [SECURITY.md](SECURITY.md) 私下报告，不要在公开 Issue 中提交个人数据、备份、日志或密钥。
