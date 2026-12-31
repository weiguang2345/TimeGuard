# 安全政策

## 支持范围

| 版本 | 是否接收安全修复 |
| --- | --- |
| v2.3.0（最新正式版） | 是 |
| v2.1.1 | 是 |
| v2.0.0 | 是 |
| v1.1.0 及更早版本 | 不承诺；如问题同时影响受支持版本会在新版本中修复 |

应用只在 [GitHub Releases](https://github.com/weiguang2345/TimeGuard/releases) 发布。仓库源码和构建脚本同样属于本政策范围。

## 私下报告漏洞

请**不要**在公开 Issue 中提交漏洞细节、个人备份、日志或密钥。请使用 GitHub 的私密漏洞报告：

<https://github.com/weiguang2345/TimeGuard/security/advisories/new>

报告中请尽量说明：

- 受影响的版本号（如 v2.0.0 / versionCode 200）、手机型号、Android 或厂商系统版本；
- 复现步骤、实际影响和必要的概念验证；
- 是否需要特定权限组合（无障碍、Shizuku、悬浮窗等）。

请使用虚构的应用名和理由，不要附带真实个人数据。这是个人维护项目，不设响应时限承诺，但会尽量确认收到并评估。

## 不在范围内

- Shizuku、Android 系统或厂商定制系统自身的漏洞：请报告给对应上游；若 TimeGuard 的用法放大了影响，也欢迎告知。
- 需要已解锁设备、Root、物理接触、用户自行重打包或安装非本仓库发布版本才能触发的问题。
- 依赖库尚未被利用的假设性风险；如影响 TimeGuard 的实际攻击面，请说明利用路径。

## 发布与签名安全

- 正式签名私钥保存在维护者的离线备份及 GitHub Actions Secrets 中，**不在 GitHub 仓库源码、Release 附件或 Issue 中**。普通 CI 只生成一次性测试证书，不接触正式私钥；只有 `release.yml` 在推送 `v*` 标签或手动触发时读取正式密钥，构建结束后立即删除临时密钥文件。
- 正式版本使用同一张证书签名。可在安装前用 `apksigner verify --print-certs TimeGuard-v2.3.0.apk` 核对证书 SHA-256 摘要：

  `8058d6acf55a6fcbb15085a6a6cd1f7c6896138109274d848c58937ebfe32168`

- Release 附件提供 `SHA256SUMS`。`TimeGuard-v2.3.0.apk`（131,842 字节）的 SHA-256 为：

  `6bd98a72d11253e27c4c67ece2177c870fb71d898a406bd878506a5aeaa76410`

- `TimeGuard-v2.1.1.apk`（115,458 字节）的 SHA-256 为：

  `083924cd533c26ee942892e898164e0b3e8873ab3223fc3bc78356ef90d8d52e`

- `TimeGuard-v2.0.0.apk`（107,266 字节）的 SHA-256 为：

  `a16a422d7f79e6a45fec7697936955454470847239aaac5cfc899d1c70339bc2`

- 应用不申请网络权限，不包含广告、遥测、崩溃上报或自动更新。维护者不会通过 Issue、私信或邮件索要密码、签名私钥、Token 或备份文件。
- 发布新版本前会核对源码与构建产物，并保留旧版本标签、Release 与原始 APK，不用新证书替换已有正式版本。

## 安全更新

修复通过新的 GitHub Release 和 [CHANGELOG.md](CHANGELOG.md) 公布；必要时在 [GitHub Security Advisories](https://github.com/weiguang2345/TimeGuard/security/advisories) 发布通告。
