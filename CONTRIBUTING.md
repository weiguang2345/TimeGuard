# 参与 TimeGuard 开发

建议使用独立分支提交 PR，保持 Android 8.0 兼容、默认离线、服务可关闭。请勿提交签名私钥、密码、令牌、个人备份或完整手机日志。

本项目以 [GNU GPL v3.0](LICENSE) 发布，提交贡献即表示同意以同一许可证分发。第三方组件与参考项目的许可声明保留在 [licenses/](licenses/)。

## 本地校验

- `bash test.sh` 验证倒计时、宽限、跨日规则和题库。
- `bash scripts/check-consistency.sh` 检查版本号、包名和 SDK 版本在构建脚本、校验脚本与 README 中是否一致。
- `bash scripts/ci-prefetch-robolectric.sh` 预取 Robolectric 的 android-all-instrumented jar 到 `~/.m2/repository`，避免测试运行时临时下载。
- `./gradlew :app:testDebugUnitTest` 跑 Android 框架测试，Windows 使用 `.\gradlew.bat`。首次运行可能需要下载开发依赖。
- Linux SDK 35 环境下执行 `bash build-local.sh` 和 `bash verify-apk.sh` 可检查包结构、版本、权限与类清单。开发证书只用于测试。
- 新版本需同步调整 app/build.gradle、build-local.sh、verify-apk.sh、README、PRIVACY.md 及更新说明中的版本。更改 Shizuku 服务逻辑时检查 Bridge 中的 UserService 版本。涉及数据库变动时补升级测试。

- `android-ci.yml` 仅创建一次性测试证书，不接触正式私钥，也不上传安装包；失败时只保留脱敏的测试报告。
- `release.yml` 只在推送 `v*` 标签或手动触发时运行，从 GitHub Actions Secrets 读取正式签名密钥，测试与 APK 校验通过后发布 Release；密钥不得写入源码、日志或 PR。
- Dependabot 配置检查 Gradle 声明及 Actions 引用，app/libs 下本地 JAR 的来源、版本和许可证需人工核对。

## 反馈

通过问题模板反馈计时、兼容性及耗电问题，功能想法请使用功能建议模板或 [Discussions](https://github.com/weiguang2345/TimeGuard/discussions)。复现样例请用虚构应用名和理由，注明系统版本和检测模式。可参考[耗电对照说明](docs/POWER.md)。请勿在公共 Issue 提交个人资料、未脱敏的日志或安全漏洞的敏感细节；漏洞请按 [SECURITY.md](SECURITY.md) 私下报告。
