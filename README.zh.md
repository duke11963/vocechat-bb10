# VoceChat for BlackBerry 10（非官方）

[English](README.md)

![icon](docs/icon.png)

<p align="center"><img src="docs/demo.gif" width="300" alt="VoceChat BB10 演示"></p>

一个给 **BlackBerry 10（Android 4.3 / API 18）** 用的 [VoceChat](https://voce.chat/) 客户端。纯 Java、无 AndroidX、无原生库，直接 sideload APK。

> 非官方客户端，与 VoceChat / Privoce 无隶属关系。

## 下载

到 Releases 下载最新 APK：

- [下载最新版本](https://github.com/duke11963/vocechat-bb10/releases/latest)
- 当前版本：`v1.7`（`VoceChat-BB10-1.7.apk`，约 52 KB）

校验值见 [`SHA256SUMS.txt`](SHA256SUMS.txt)。

## 截图

<p align="center">
  <img src="docs/screenshots/login.png" width="240" alt="登录">
  <img src="docs/screenshots/conversations.png" width="240" alt="会话列表">
  <img src="docs/screenshots/chat.png" width="240" alt="聊天">
</p>
<p align="center">
  <img src="docs/screenshots/image.png" width="240" alt="全屏图片">
  <img src="docs/screenshots/image-source.png" width="240" alt="选择图片来源">
  <img src="docs/screenshots/voice.png" width="240" alt="语音消息">
  <img src="docs/screenshots/voice-send.png" width="240" alt="录音发送">
</p>

## 功能

- 文本私聊、群聊
- 历史消息（双方消息，带发送者和时间）
- 未读数、已读回执
- SSE 实时消息 + 每 20 秒轮询兜底（BB10 的 SSE 可能被缓冲）
- 断线重连、token 自动续期
- 图片：查看缩略图、点开全屏；从系统相册或内置文件浏览器选图发送
- 语音消息：点击播放/暂停，显示时长；一次只播放一条
- 发送语音：点 Voice 开始录音，再点 Stop 上传发送（AAC/M4A）
- 内置文件浏览器，不依赖 BB10 的 Android 相册选择器
- 界面语言跟随系统：英文系统显示英文，中文系统显示中文
- 自签名证书开关（仅建议可信局域网）

## 兼容性

| 设备 | 是否可用 |
|---|---|
| BB10 10.3.1+（Q10 / Q5 / Z10 / Z30 / Z3 / Leap / Classic / Passport / P'9982 / P'9983） | ✅ |
| BB10 10.2.x 及更早 | ❌（运行时是 API 17 或更低） |
| BlackBerry OS 7 及更早（Bold / Curve / Torch 等） | ❌（没有 Android 运行时） |
| PlayBook | ❌（Android 播放器太老，且只支持 `.bar`） |
| Android 系统的黑莓（KEYone / KEY2 / Motion / Priv / Aurora） | 理论可用，但建议装 VoceChat 官方客户端 |

## 安装

1. 把 APK 复制到手机存储
2. 在 **File Manager** 里点开 APK → 安装
3. 打开 VoceChat，填服务器地址、邮箱、密码

服务器地址规则：

- 私有地址和 IPv4 字面量不写协议时默认 `http://`
- 域名默认 `https://`
- 想强制协议就显式写 `http://` 或 `https://`

示例：`192.168.1.10:3009`、`https://chat.example.com`

## 构建

要求：

- JDK 8+
- Android SDK：`platforms/android-18/android.jar`
- `build-tools`（`aapt`、`d8`、`zipalign`、`apksigner`）

```sh
cd app
KS_PASS='你的签名密钥密码' sh build.sh
```

如果你没有密钥，`build.sh` 会用 `KS_PASS` 生成一个新的 `vocc.keystore`。**不要提交这个文件或密码**；发布正式升级包必须一直使用同一把密钥。

API 兼容性检查（需要先构建）：

```sh
sh lint.sh
```

## 验证

当前 Release 的 APK：

```
SHA-256: c87a2a4bdacb87edb8b7b7e05df8d782f98e17735c2e7a2bea20cf17cd87b75d
签名证书 SHA-256: 48f2af1867cca910c7f071cea914b104786d05d88b35855b8a32ffb6b748e0c7
```

已在 BlackBerry Q10 真机验证 v1.7：安装、登录、文字聊天、语音录音/发送/播放。

用 `apksigner verify --print-certs VoceChat-BB10-1.7.apk` 可以核对签名。

## 已知限制

- 没有系统推送：应用进程必须活着才能收消息，退出应用即离线
- 可以查看/发送图片、录音并发送语音、播放收到的语音；语音播放取决于 Android 4.3 编解码器（AAC/MP3/AMR/OGG 通常可以，WebM/Opus 可能不行）；录音是点击开始/再点停止，不是按住说话，需要麦克风权限。
- 图片单张上限 20MB
- 不支持表情回应、置顶、转发、消息编辑/撤回的实时更新
- 没有前台服务；长时间后台可能被系统回收，重新打开后重连
- token 存在应用私有 `SharedPreferences`

## 安全

- 支持 HTTP 服务器，但 HTTP 下密码和消息是明文传输；公网使用建议配 HTTPS
- “允许自签名证书”会关闭证书校验，只在可信局域网使用
- 应用不含统计/追踪 SDK
- 详见 [PRIVACY.md](PRIVACY.md)

## FAQ / 常见问题

### 安装和使用需要 keystore 吗？

不需要。keystore 是发布者用来签名升级包的私钥，普通用户完全用不到。发布出来的 APK 是自包含的：包含应用代码、内置 CA 根证书和公开的签名证书；私钥不在 APK 里。

### 需要准备什么才能用？

- BB10 10.3.1+ 手机（Q10、Q5、Z10、Z30、Z3、Leap、Classic、Passport、P'9982/P'9983）
- 从 Releases 下载的 APK
- 一个 VoceChat 服务器和账号
- 能访问该服务器的网络

不需要 keystore、源码、Mac、构建工具或 Google 服务。

### App 自带聊天服务器吗？

不带。它只是客户端，登录时要填自己的 VoceChat 服务器地址。没有服务器/账号的话，App 会停在登录页。

### 为什么 Android 提示“为旧版 Android 构建”或“未知开发者”？

它面向 Android 4.3（API 18），并且是自签名 APK。真实 BB10 上不会出现现代 Android 的“旧版本”提示，安装就是普通 sideload；“未知开发者”对任何自签名 APK 都是正常的。

### keystore 丢了会怎样？

已经安装的 APK 继续能用。以后的升级包必须用同一把密钥签名，否则用户要先卸载旧版才能装新版。请备份 `vocc.keystore` 和密码。

### 别人可以从源码重新编译吗？

可以。用他们自己的 keystore 编译出来的是另一个签名，不能覆盖官方 App；需要单独安装或先卸载官方版。官方发布的 APK 不受影响，照常可用。

### 这是官方 VoceChat 客户端吗？

不是，是非官方客户端，与 VoceChat / Privoce 无隶属关系。

### 我的数据存在哪里？

服务器地址和 token 存在应用私有 SharedPreferences 里；密码不保存。HTTP 下数据是明文传输，公网建议用 HTTPS。

## 许可证与免责声明

- 代码：[MIT](LICENSE)
- 内置 ISRG Root X1/X2 证书来自 Let's Encrypt（公开证书）
- “VoceChat” 是 VoceChat / Privoce 的名称；本项目是非官方客户端，与官方无隶属关系
