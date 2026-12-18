# 简键输入法

基于 [Fcitx5 for Android](https://github.com/fcitx5-android/fcitx5-android) 的个人分支，专注简洁、离线与可自定义的输入体验。

> 本项目是个人维护的分支，**不是 Fcitx5 for Android 官方应用**。包名为 `com.yaoyicheng.fcitx5`，与上游正式版互不覆盖安装。

## 功能

- 内置拼音与英文键盘，保留核心输入体验
- 长按空格离线语音输入：支持本地导入语音模型
- 语音模型三档加载方式：关闭、智能自适应、后台常驻
- 字母键副符号与长按符号自定义，支持符号库排序
- 候选词样式、键盘振动、主题等个性化设置
- 剪贴板历史与标点面板
- 纯黑背景 + 白色极简键盘图标，支持自适应图标与 Android 13+ 单色主题图标

## 下载

- 测试构建：GitHub Releases 中的 `fork-latest`（预发布，仅用于测试）
- 正式版本：以 `v*` 标签发布的版本，包含 APK 以及 Google Play 使用的 AAB

## 隐私

- 应用**不申请联网权限**，不包含广告、统计 SDK 或账号登录
- 语音识别在设备本地完成，模型由用户自行下载并通过系统文件选择器导入
- 剪贴板、设置等数据仅保存在本机；云备份与设备迁移已排除应用数据库和偏好设置
- 详见 [隐私政策](docs/privacy.md)

## 构建与发布

- 手动测试构建：在 GitHub Actions 中运行 `Build & Release`，选择 `variant` 和 `abi`
- 正式发布：推送 `v*` 标签（例如 `v1.0.0`），自动构建签名 APK 与 AAB 并创建正式 Release
- `versionCode` 由 `BUILD_VERSION_CODE_BASE * 10 + ABI 后缀` 计算；工作流使用 `100000 + run_number` 作为基数，保证每次发布单调递增
- 发布签名使用仓库 Secrets：`SIGN_KEY_BASE64`、`SIGN_KEY_PWD`、`SIGN_KEY_ALIAS`
- 完整开发环境与源码构建步骤可参考上游 [README](https://github.com/fcitx5-android/fcitx5-android#development)

## 许可与声明

- 本项目遵循 LGPL-2.1-or-later，详见 [LICENSE](LICENSE)
- 第三方组件与商标说明见 [NOTICE.md](NOTICE.md)
- 上游项目：[fcitx5-android](https://github.com/fcitx5-android/fcitx5-android) / [fcitx5](https://github.com/fcitx/fcitx5)
- 本分支源码：<https://github.com/yicheng-yao/fcitx5-android>

## 常见问题

见 [docs/faq.md](docs/faq.md)。