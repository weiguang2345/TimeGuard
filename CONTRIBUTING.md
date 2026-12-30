# 参与 TimeGuard 开发

建议使用独立分支提交 PR，保持 Android 8.0 兼容、默认离线、服务可关闭。请勿提交签名私钥、密码、令牌、个人备份或完整手机日志。

## 本地校验

- `bash test.sh` 验证倒计时、宽限、跨日规则和题库。
- `./gradlew :app:testDebugUnitTest` 跑 Android 框架测试，Windows 使用 `.\gradlew.bat`。首次运行可能需要下载开发依赖。
- Linux SDK 35 环境下执行 `bash build-local.sh` 和 `bash verify-apk.sh` 可检查包结构。开发证书只用于测试。
- 新版本需同步调整 app/build.gradle、build-local.sh、verify-apk.sh、README 及更新说明中的版本。更改 Shizuku 服务逻辑时检查 Bridge 中的 UserService 版本。涉及数据库变动时补升级测试。

GitHub Actions 仅创建一次性测试证书，工作流不接触正式私钥，也不上传安装包。仅使用维护者签名并校验过的 APK 做正式升级。Dependabot 配置检查 Gradle 声明及 Actions 引用，app/libs 下本地 JAR 的来源、版本和许可证需人工核对。

## 反馈

通过问题模板反馈计时、兼容性及耗电问题。复现样例请用虚构应用名和理由，注明系统版本和检测模式。可参考[耗电对照说明](docs/POWER.md)。请勿在公共 Issue 提交个人资料、未脱敏的日志或安全漏洞的敏感细节。
