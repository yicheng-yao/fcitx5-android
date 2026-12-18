# 简键输入法隐私政策

生效日期：2026-12-18

简键输入法是基于 Fcitx5 for Android 的个人开源分支（包名 `com.yaoyicheng.fcitx5`）。本政策说明应用如何处理与本机相关的数据。

## 我们收集哪些信息

**不收集、不上传任何个人信息。**

- 应用不申请 `INTERNET` 联网权限，无法向开发者或第三方服务器发送数据。
- 不包含广告、统计分析、崩溃上报、账号登录或云同步功能。
- 不读取通讯录、位置、照片、短信等无关信息。

## 权限与本地数据

- **麦克风（RECORD_AUDIO）**：仅在你启用语音输入并主动长按空格时使用；音频仅在设备本地交给已导入的离线语音模型识别，不会上传。可随时在系统设置或应用内关闭语音输入、撤销权限。
- **通知（POST_NOTIFICATIONS）**：用于显示输入法必要的状态通知（如语音输入状态），不用于推送营销信息。
- **振动（VIBRATE）**：仅用于按键触感反馈。
- **剪贴板历史**：保存在应用本地数据库，仅用于本机快捷粘贴，可在应用内清除或关闭。
- **键盘设置、词库与语音模型**：保存在应用私有目录中，不会上传。云备份与设备迁移规则已排除应用数据库和偏好设置，避免输入内容随系统备份外传。

## 第三方组件与语音模型

- 应用内置 Fcitx5、libime、sherpa-onnx 等开源组件，它们在本地运行，不主动联网。
- 语音模型不随应用内置，需要你自行下载并通过系统文件选择器导入；模型文件来源及许可由对应上游项目负责。

## 政策变更与联系方式

如未来版本增加联网等涉及数据处理的功能，会在发布前更新本政策并在应用内显著提示。问题反馈请通过 GitHub Issues 联系：

https://github.com/yicheng-yao/fcitx5-android/issues

---

# Privacy Policy (English)

Effective date: 2026-12-18

Jianjian Input Method is a personal open-source fork of Fcitx5 for Android (package `com.yaoyicheng.fcitx5`).

- **No data collection or upload.** The app does not request the `INTERNET` permission and contains no ads, analytics, crash reporting, accounts, or cloud sync.
- **Microphone.** Used only when you enable voice input and hold the space key; audio is processed on-device by a locally imported offline speech model and is never uploaded.
- **Other permissions.** Notifications are used for input-method status; vibration is used for key feedback.
- **Local data.** Clipboard history, settings, and voice models stay in app-private storage. Cloud backup and device transfer exclude app databases and preferences.
- **Third-party components.** Open-source libraries run locally. Voice models are not bundled and must be downloaded and imported by the user under their respective upstream licenses.

Contact: https://github.com/yicheng-yao/fcitx5-android/issues