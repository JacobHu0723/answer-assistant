# 识题助手

Android 屏幕识题应用：悬浮按钮唤起整屏截图，多模态模型解答，答案浮窗中渲染 Markdown 与
LaTeX，并支持追问、停止、重新生成与历史记录。

## 功能

- **识屏**：悬浮胶囊按钮触发整屏截图，隐藏答案浮窗后截取，完成后自动恢复。
- **答案浮窗**：可拖动、贴边收起为 44dp 手柄、最小化；流式输出，Markdown + KaTeX 渲染。
- **多轮对话**：浮窗与历史详情均可追问；同一时间只有一路作答，其余请求会得到提示。
- **历史**：截图与消息本地保存，支持搜索、左滑删除、单条删除、一键清空（含截图）。
- **相册导入**：从相册选择题目图片，解码后走同一套模型流程，不显示浮窗。
- **模型**：DeepSeek、GLM、Qwen（百炼）预设，以及任意 OpenAI 兼容的自定义端点。
- **本地密钥**：API Key 仅保存在本机，使用 Android Keystore AES-GCM 加密；界面只显示掩码提示。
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

- 应用启动时最多每天检查一次 GitHub Releases；「设置 → 关于」的版本行可随时手动检查。
- 优先访问 GitHub REST API；若接口被限流或不可用，则回退到公开的 Releases Atom 订阅源。
- 发现新版本后显示版本号与更新说明，点「下载并安装」下载 APK，随后由系统弹出安装确认。
- 不会静默安装；系统会校验签名，签名不一致时无法覆盖安装。
- 发布约定：tag 为 `v<version>`，APK 资产名为 `answer-assistant-<version>.apk`。
  Atom 回退没有资产列表，按该约定推导下载地址；命名不符时请以 API 结果为准。

## 隐私与权限

- 截图、历史与密钥只保存在本机；除所选模型接口外，不上传任何内容。
- 更新检查会访问 GitHub Releases，只发送版本号与常规请求头，不上传截图、历史或密钥。
- 不上传遥测，不接入广告 SDK。
- 应用不隐藏系统录屏指示，不绕过 `FLAG_SECURE`，不尝试 root/Xposed 注入。
- 所需权限：悬浮窗（`SYSTEM_ALERT_WINDOW`）、录屏（MediaProjection）、前台服务、
  通知（Android 13+）；相机、通讯录、定位等权限均未申请。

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
| `:core:update` | GitHub Releases 查询、版本比较与每日节流 |

## 测试

```bash
./gradlew.bat testDebugUnitTest          # JVM 单元测试
./gradlew.bat connectedDebugAndroidTest  # 需要已连接设备
```

设计文档与实施计划位于 `docs/superpowers/`。
