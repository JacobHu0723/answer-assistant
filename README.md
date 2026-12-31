# 识题助手

Android 识题应用，支持截屏、拍照和相册导入。使用多模态模型解答，支持 Markdown、LaTeX、追问、停止、重新生成与历史记录。

从 [GitHub Releases](https://github.com/JacobHu0723/answer-assistant/releases) 或 [Gitee 发行版](https://gitee.com/jacobhu0723/answer-assistant/releases) 下载 APK。两个站点发布同一份安装包。

## 功能

- **识屏**：悬浮胶囊按钮触发整屏截图，隐藏答案浮窗后截取，完成后自动恢复。
- **答案浮窗**：可拖动、贴边收起为 44dp 手柄、最小化；流式输出，Markdown + KaTeX 渲染。
- **多轮对话**：浮窗与历史详情均可追问；同一时间只有一路作答，其余请求会得到提示。
- **历史**：截图与消息本地保存，支持搜索、左滑删除、单条删除、一键清空（含截图）。
- **相册导入**：从相册选择题目图片，解码后走同一套模型流程，不显示浮窗。
- **拍照识题**：首次进入时申请相机权限。将题目置于粉色引导框中央，支持点击对焦、双指缩放和补光。按下快门后直接发送完整画面，模型优先解答中央题目，可追问指定其他题号。需要支持图片输入的模型。
- **问题反馈**：在「设置 → 关于 → 问题反馈」选择问题、建议或其他，可附一张图片。无需 GitHub 账号。点右上角的时钟可查看本机反馈记录和对应 Issue。
- **模型**：DeepSeek、GLM、Qwen（百炼）预设，以及任意 OpenAI 兼容的自定义端点。
- **本地密钥** 通过 Android Keystore 和 AES-GCM 加密保存。编辑自定义地址时保留刚输入的 Key，已保存的 Key 仅用于与其绑定的地址。
- **外观**：Liquid Glass 材质近似、Apple/Emil 动效原则、深浅色主题、跟随系统；无表情符号。

## 构建

要求：JDK 17、Android SDK 35、Gradle Wrapper。

```bash
./gradlew.bat :app:assembleDebug
```

Debug APK：`app/build/outputs/apk/debug/app-debug.apk`。
Release 构建：`./gradlew.bat :app:assembleRelease`（未开启代码压缩）。

Release 使用本机 debug keystore 签名（个人侧载渠道），因此后续版本可以覆盖安装。
请备份该 keystore；更换签名后系统会拒绝覆盖安装，需要卸载旧版，本机数据会随之丢失。
仓库不包含任何 keystore 或密码。

## 使用

1. 安装并打开应用，在「设置」中选择模型并保存 API Key（或填写自定义端点与模型名）。
2. 回到「识屏」，点击「开始识屏」，授予悬浮窗权限与录屏权限。
   - Android 15 会询问共享范围，请选择「整个屏幕」；只共享单个应用时，切换应用后将停止识屏。
3. 在其他应用中点击悬浮胶囊，即可截图并等待解答；答案浮窗支持拖动、最小化、追问。
4. 历史页可查看、搜索和删除记录；设置页可一键清空全部历史与截图。

## 更新

- 从 v0.2.0 起，启动时每天最多自动检查一次，也可点「设置 → 关于」的版本行手动检查。以前的版本仍通过 GitHub 更新，连接不畅时可从 Gitee 下载并覆盖安装。
- 并行查询 GitHub 和 Gitee 的正式发行版。GitHub API 不可用时会尝试 Atom 订阅源。在等待时间内选择较新的版本，同版本优先使用较快的来源。如果两个来源给出的摘要不同，以 GitHub 为准。
- 点「下载并安装」后，网络中断或文件校验失败会尝试另一站点的同版 APK。应用会检查已知的文件大小与 SHA-256，并核对包名、版本号和签名，最后由 Android 提示确认安装。
- 两个仓库使用同一提交、标签 `v<version>` 和文件名 `answer-assistant-<version>.apk`。Gitee 发行说明最后单独一行写 `SHA-256: <64 位十六进制摘要>`，只同步 Git 提交和标签无法同步 APK。

## 隐私与权限

- 题图和对话历史保存在本机，答题时会发送给所选模型服务商。拍照不会额外写入系统相册，引导框外的内容也会发送，请避开个人信息。
- 更新检查会访问 GitHub 和 Gitee，只发送应用版本号与常规请求头，不上传截图、历史或密钥。
- 勾选同意公开且填写有效内容后，Cloudflare Turnstile 会进行安全验证，必要时才显示勾选框。验证页只能收到随机草稿编号、主题和显示尺寸。提交前不会向反馈服务发送正文、所选图片或设备信息选项。
- 仅在确认公开并点击「提交」后，Cloudflare Worker 才会通过 GitHub App 代发公开 Issue。文字长期公开，附带设备信息的开关默认关闭，开启后会发送界面中展示的应用版本、Android 版本和机型。反馈请求不会自动附加题目、对话、日志或模型配置。
- 只发送你主动选择的那一张图片。应用在本机缩放至长边最多 1600 像素，去除 EXIF 并压缩为不超过 1 MB 的 JPEG。图片通过公开链接展示，Cloudflare KV 保留 90 天，第三方缓存和转存可能保留更久。请先遮挡个人信息和密钥。
- GitHub 上的发布者为机器人。Cloudflare 会处理请求 IP 用于限流，提交内容本身也可能暴露身份。本机只记录最近 100 条反馈的编号、类型和时间。关闭 Issue 不会删除已公开的内容。
- 不上传遥测，不接入广告 SDK。
- 应用不隐藏系统录屏指示，不绕过 `FLAG_SECURE`，不尝试 root/Xposed 注入。
- 所需权限：悬浮窗（`SYSTEM_ALERT_WINDOW`）、录屏（MediaProjection）、前台服务、
  通知（Android 13+）。相机权限仅拍题时请求，拒绝后仍能使用识屏和相册导入。

## 模块

| 模块 | 职责 |
|---|---|
| `:app` | Compose 界面、导航、设置、历史、悬浮窗接线、Haze 材质 |
| `:core:designsystem` | 主题、Tokens、玻璃表面、悬浮 TabBar、通用组件 |
| `:core:data` | Room、DataStore、加密密钥、图片存储 |
| `:core:ai` | OpenAI 兼容客户端与 SSE 解析、模型预设 |
| `:core:session` | 单路作答状态机、标题与持久化、提示词 |
| `:core:capture` | MediaProjection 前台服务与截图 |
| `:core:render` | 离线 Markdown/KaTeX WebView 渲染 |
| `:core:overlay` | 悬浮胶囊与答案浮窗的窗口管理 |
| `:core:update` | GitHub 和 Gitee 版本查询、选源、版本比较与每日节流 |
| [feedback-worker](feedback-worker/README.md) | 匿名反馈、GitHub App 授权和限流、图片到期管理 |

## 测试

```bash
./gradlew.bat testDebugUnitTest          # JVM 单元测试
node --test feedback-worker/test/feedback.test.mjs  # 本地反馈服务测试，不访问 GitHub
./gradlew.bat connectedDebugAndroidTest  # 需要已连接设备
```

设计文档与实施计划位于 `docs/superpowers/`。
