# VoceChat BB10 本地 Android 客户端

这是一个 **纯 Java、无 AndroidX、无原生库** 的最小 Android 客户端，专为 BB10 的 Android 4.3 运行时（API 18）构建。装成 APK 后直接在 Q10 上运行，不再依赖 Term49。

- 包名：`chat.bb10.vocc`
- `minSdkVersion 18` / `targetSdkVersion 18`
- **文本聊天 + 图片收发 + 语音收发**：私聊、群聊、历史、未读、SSE 实时消息、token 自动续期
- 收到的图片显示缩略图，点开可全屏查看
- 聊天页底部 **图片** 按钮可从系统相册或内置文件浏览器选图上传并发送
- 内置文件浏览器：系统相册不可用时，直接在手机存储里浏览图片
- 界面语言：英文系统显示英文，中文系统显示中文（v1.5+）
- 产物：`app/build/vocc-bb10.apk`（约 52 KB）

> 如果你更习惯终端，仍然可以用 [`vocechat.md`](vocechat.md) 里的 `vocc` TUI。两者连接同一个服务器，二选一即可。

---

## 1. 构建

### 依赖

- JDK 8+（本机用的是 JDK 27）
- Android SDK：
  - `platforms/android-18/android.jar`
  - `build-tools`（需要 `aapt`、`d8`、`zipalign`、`apksigner`）

本机已经装好：

```sh
# 如果还没有 API 18 平台：
curl -O https://dl.google.com/android/repository/android-18_r03.zip
unzip android-18_r03.zip
mkdir -p ~/Library/Android/sdk/platforms/android-18
cp -R android-4.3.1/* ~/Library/Android/sdk/platforms/android-18/
```

### 构建

```sh
cd app
sh build.sh
```

输出：

```
app/build/vocc-bb10.apk
```

### API 兼容性检查

```sh
sh app/lint.sh
```

需要先跑过 `build.sh`（lint 要读 `build/classes`）。当前结果是：

```
No issues found.
```

> lint 里如果只看全量检查，会报 `ExpiredTargetSdkVersion`（Google Play 要求 targetSdk ≥ 33）。这个 APK 是给 BB10 侧载的，不上架 Play，可以忽略。

### 签名说明（重要）

BB10 / Android 4.3 对 JAR v1 签名里的 **signed attributes** 有 bug，用 `jarsigner` 生成的签名在 API 18 上可能验证失败。构建脚本因此使用：

```sh
apksigner sign --min-sdk-version 18 \
  --v1-signing-enabled true \
  --v2-signing-enabled false \
  --v3-signing-enabled false ...
```

只保留 v1 签名，并让 apksigner 按 API 18 的规则省略 signed attributes。构建完成后会验证：

```sh
apksigner verify --min-sdk-version 18 app/build/vocc-bb10.apk
```

签名密钥由发布者在本地保管，**不要提交到仓库**。构建时通过环境变量提供密码：

```sh
KS_PASS='你的密钥密码' sh app/build.sh
```

以后升级 APK 必须用同一把钥匙，否则不能覆盖安装；密钥丢失时用户需要先卸载旧版。

---

## 2. 安装到 Q10

- 系统要求：**BB10 10.3.1+**（10.3.3.3216 最佳）
- APK 是纯 Java 的，不挑 CPU 架构

### 方式 A：文件管理器（推荐）

1. Q10 用 USB 连 Mac，选择 **USB Mass Storage / 大容量存储**
2. 把 `app/build/vocc-bb10.apk` 复制到手机存储，例如
   `/accounts/1000/shared/documents/`
3. 在手机上打开 **File Manager**，找到 `vocc-bb10.apk`，点开
4. 按提示确认安装（会显示网络权限）

BB10 10.2.1+ 支持直接安装 APK。**不需要开发者模式**；如果你在文件管理器里点 APK 没有反应，再试开发者模式 + Sachesi/DBBT 之类的侧载工具。

### 方式 B：开发者模式推送

如果已经开了开发者模式，可以直接把 APK 推到手机：

```sh
Q10_PASS='开发者模式密码' scp -O app/build/vocc-bb10.apk \
  devuser@手机IP:/accounts/1000/shared/documents/
```

然后在手机上用 File Manager 打开安装。

---

## 3. 首次登录

打开 **VoceChat**：

| 字段 | 说明 |
|---|---|
| 服务器地址 | `https://你的服务器`，或局域网 `http://192.168.1.10:3009` |
| 邮箱 / 密码 | VoceChat 账号 |
| 允许自签名证书 | 服务器用自签名 HTTPS 时勾选；只建议在可信局域网使用 |

地址规则：

- 不写协议时，**私有地址和 IPv4 字面量**默认按 `http://` 处理
  （例如 `203.0.113.10:3000` → `http://203.0.113.10:3000`）
- 域名默认按 `https://` 处理
- 想强制某个协议，直接写 `http://` 或 `https://`

登录成功后 token 存在应用的 `SharedPreferences` 里，下次启动直接进会话列表。

---

## 4. 使用

### 会话列表

- **群组**、**联系人** 分区显示
- 右侧数字是未读数
- 底部：**刷新**、**退出**
- 顶部显示当前用户、服务器地址、在线状态

### 聊天

- 打开会话时拉取最近 60 条历史，双方消息都会显示，带发送者和时间
- 顶部有 **刷新** 按钮；应用还会每 20 秒自动轮询一次，防止 BB10 的 SSE 被缓冲
- 直接输入文字，点 **发送** 或按实体键盘 **Enter** 发送
- 点底部 **图片** 按钮，选择 **系统相册** 或 **文件浏览**，选图后上传并发出
- 文件浏览从 `/sdcard` 或 BB10 共享目录开始，点左上角 **↑** 返回上级
- 消息气泡区分“我”和对方；群里显示发送者名字
- 打开会话会上报已读，并清除未读
- 后台 SSE 会实时接收新消息；断线自动重连
- 顶部状态：**在线** / **离线**

### 支持的消息

- 普通文本
- 回复消息（显示 `（回复）` 前缀）
- **图片**：收到的图片显示缩略图，点开全屏查看；也可以从相册选图发送
- **语音消息**：显示语音气泡，点击播放/暂停，并显示时长；一次只播放一条
- **发送语音**：点底部 **Voice** 开始录音，按钮显示 `Stop 时长`；再点一次停止、上传并发送（AAC/M4A）。注意是点击开始/再点停止，不是按住说话
  - 能否播放取决于 Android 4.3 的编解码器：AAC/M4A、MP3、AMR、OGG 通常可以；网页版录的 WebM/Opus 可能无法播放
- 文件/压缩包：显示文件名和大小，不能打开

不支持：发送其他文件、文件下载、语音视频通话、表情回应、置顶/转发、消息编辑/撤回的实时更新。

---

## 5. 老系统适配做了什么

| 问题 | 处理 |
|---|---|
| BB10 运行时是 API 18 | `minSdk 18`，只用 API ≤ 18 的类/方法；`lint --check NewApi` 通过 |
| 不能用 AndroidX | 全部用 framework 原生控件，纯 Java |
| 没有原生库依赖 | 不包含 `.so`，任何 ARM 架构都能装 |
| Android 4.3 默认不启用 TLS 1.2 | 自定义 `SSLSocketFactory`，强制启用 TLS 1.2/1.1/1.0 |
| Android 4.3 系统 CA 太老，缺 Let's Encrypt 根证书 | APK 内置 **ISRG Root X1 / X2**，与系统根证书组合校验 |
| 其他 CA 的根证书也不在 Android 4.3 里 | 把该 CA 的 PEM 放进 `app/assets/` 并重新构建；或临时勾选“允许自签名证书” |
| API 18 对 JAR signed attributes 有 bug | 用 `apksigner --min-sdk-version 18` 生成 v1 签名 |
| 自签名服务器 | 登录页可勾选“允许自签名证书”（关闭证书与主机名校验） |
| 没有 Google Play Services | 完全不需要，HTTP/SSE 都是直连 |

---

## 6. 已知限制

- **没有系统推送**：应用进程必须活着（前台或在后台）才能收到消息。BB10 的 Android 运行时没有可靠的常驻/推送机制，退出应用即离线。
- 可以查看/发送图片、录音并发送语音、播放收到的语音；其他文件不能发送/下载，压缩包只显示文件名。
- 没有前台服务；长时间后台可能被系统回收，重新打开后会重连并补齐消息。
- token 明文保存在应用私有 `SharedPreferences` 中（未 root 的 BB10 上其他应用读不到，但手机丢失仍有风险）。
- “允许自签名证书”会关闭证书校验，等于信任任意中间人；只在可信局域网使用。
- 如果服务器只支持 TLS 1.3，Android 4.3 无法连接；请让服务器保留 TLS 1.2，或局域网用 HTTP。
- 顶部状态是 SSE 连接状态，不代表服务器一定可达。

---

## 7. 排错

| 现象 | 处理 |
|---|---|
| 安装时提示“需要更高版本 Android” | 确认系统是 10.3.1+；APK 的 minSdk 是 18 |
| `unable to verify the first certificate` | 勾选“允许自签名证书”，或换正规证书/局域网 HTTP |
| `HTTP 401: unauthorized` | 邮箱/密码错误；或账号被冻结 |
| 一直“连接中…” / “离线” | 检查服务器地址、端口、防火墙、Wi-Fi；先用浏览器或 Term49 里的 `curl` 试 |
| 登录成功但列表为空 | 账号还没有联系人/群；在 VoceChat 网页端加人或建群，然后点“刷新” |
| App 被系统杀掉后收不到消息 | 正常现象，重新打开应用会重连 |
| 在 Android 12+ 模拟器上出现“为旧版 Android 构建”的提示 | 只在现代 Android 上出现，BB10 不会；点 OK 即可 |
| 想升级 APK | 必须用同一个签名密钥（本地保管，不提交），否则先卸载旧版 |

---

## 8. 验证情况

已完成：

- `app/build.sh` 构建成功，产物 `52 KB`
- `apksigner verify --min-sdk-version 18`：**v1 签名通过**
- `lint --check NewApi`（minSdk 18）：**No issues found**
- Android 模拟器（API 37）实测：
  - 登录、token 持久化、重启自动重连
  - 群组/联系人列表、未读数
  - 私聊与群聊历史（修复了 `/history` 消息没有 `type` 字段导致历史为空的问题）
  - 发送消息（无 SSE 回显重复）
  - SSE 在线状态
  - 图片消息缩略图、点开全屏查看
  - 从相册选图、prepare → multipart 上传 → 发送图片消息
  - 内置文件浏览器选图并发送
  - 语音消息播放（AAC/M4A，3 秒测试音频，点击播放/暂停，时长 0:03）
  - 语音发送（录音 → prepare → multipart 上传 → `vocechat/audio` 消息，聊天里显示语音气泡）

未完成：

- **没有在真实 BB10 / API 18 设备上跑过**。当前 Android 模拟器已不支持 32 位 ARM 系统镜像（API 18 只有 armeabi-v7a），无法在本机启动 API 18 模拟器；静态检查已覆盖 API 兼容性，最终以 Q10 实机为准。
- 没有对真实 VoceChat 服务端做实测，接口按官方 Web/服务端源码实现，并用 mock 服务端验证。

---

## 9. 源码结构

```
app/
├── AndroidManifest.xml
├── build.sh                 # javac → d8 → aapt → zipalign → apksigner
├── lint.sh                  # NewApi 检查（minSdk 18）
├── assets/
│   ├── isrgrootx1.pem       # Let's Encrypt ISRG Root X1
│   └── isrgrootx2.pem       # Let's Encrypt ISRG Root X2
├── res/
│   ├── drawable/icon.png
│   └── values/strings.xml
├── src/chat/bb10/vocc/
│   ├── MainActivity.java    # 登录 + 会话列表
│   ├── ChatActivity.java    # 聊天界面、轮询刷新、图片消息
│   ├── ImageActivity.java   # 全屏图片查看
│   ├── ImageLoader.java     # 图片下载/缩放/缓存
│   ├── FileBrowserActivity.java # 内置文件浏览（选图）
│   ├── Session.java         # 登录/目录/历史/发送/SSE 状态
│   ├── SseClient.java       # SSE 长连接与重连
│   └── Net.java             # HTTP、TLS 1.2、ISRG 根证书、自签名开关
└── tools/make_icon.py       # 生成 96x96 图标（无第三方依赖）
```
