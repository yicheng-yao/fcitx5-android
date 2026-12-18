# 第三方组件与许可声明

简键输入法是基于 Fcitx5 for Android 的个人分支，包含并依赖以下开源项目。各组件版权归其原作者所有，并遵循其各自的许可协议。

| 组件 | 版本 | 许可 | 上游 |
|---|---|---|---|
| Fcitx5 for Android | 分支基线 0.1.3 | LGPL-2.1-or-later | https://github.com/fcitx5-android/fcitx5-android |
| Fcitx5 | 5.1.21 | LGPL-2.1-or-later | https://github.com/fcitx/fcitx5 |
| libime | 1.1.16 | LGPL-2.1-or-later | https://github.com/fcitx/libime |
| fcitx5-chinese-addons | 5.1.14 | GPL-2.0-or-later / LGPL-2.1-or-later | https://github.com/fcitx/fcitx5-chinese-addons |
| fcitx5-lua | 5.0.18 | LGPL-2.1-or-later | https://github.com/fcitx/fcitx5-lua |
| sherpa-onnx | 2.0.4 | Apache-2.0 | https://github.com/k2-fsa/sherpa-onnx |

其他 Android 依赖库、Java/Kotlin 库与 native 库的许可信息，请查看 `app/licenses/libraries/` 下的元数据以及应用内“关于 → 开源许可”页面。

## 语音模型

语音识别模型**不随安装包分发**。用户自行从上游发布页下载并导入的模型（例如 sherpa-onnx 提供的 SenseVoice、Zipformer、Paraformer 等）遵循其各自的上游许可与模型卡片条款，本项目不对这些模型授予额外许可。

## 商标与归属

- “Fcitx”“Fcitx5”“小企鹅输入法”等名称与标识归其各自权利人所有，仅用于说明本项目来源与兼容关系。
- 本项目的应用名称“简键输入法”、图标及本分支新增代码不表示 Fcitx5 for Android 上游或 Fcitx 项目对本分支的认可或背书。
- 本分支修改的源码在本仓库公开；如分发二进制版本，请同时保留 [LICENSE](LICENSE) 与本声明，并按 LGPL-2.1-or-later 等许可要求提供对应源码获取方式。