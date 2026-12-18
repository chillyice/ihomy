# ihomy iOS 签名管理器

Windows 管理器的源码、测试和使用说明位于独立仓库 `ihomy-ios-signer`。本机将两个仓库放在同一级目录，配套版本的管理器提交为 `13da118e121ef58e908e6c16706dcb95a475b2d9`。

~~~text
Projects/
├── ihomy/             iOS App、Web 资源、IPA 构建
└── ihomy-ios-signer/  Windows 签名管理器
~~~

从 ihomy 根目录运行 `./ios-signer/build.ps1 -Test`，旧入口会将参数传给同级仓库的 `build.ps1`。产物写入 `../ihomy-ios-signer/bin/`。主项目的常规构建和发布无需签名管理器。

- 开发管理器时，在 `../ihomy-ios-signer` 里修改、测试和提交。使用说明见该仓库的 `README.md`。
- 本机在这里运行 `git signer-status` 可查看管理器工作区，在管理器仓库运行 `git ihomy-status` 可查看主工作区。其他机器可从主仓库运行 `git -C ../ihomy-ios-signer status -sb`。
- 主项目的 `.github/workflows/ios-ipa.yml` 负责生成 IPA。调整构建产物、包名或 HealthKit 权限时，同步核对管理器的 `Releases.cs`、`PackageInfo.cs` 和相关测试。
- 旧源码保存在本仓库 `aa535c3` 的 `ios-signer/`，与独立仓库的首个提交 `229c093` 文件内容一致。

请独立管理两个仓库的版本和远端。IPA、签名材料及账户数据留在本机。
