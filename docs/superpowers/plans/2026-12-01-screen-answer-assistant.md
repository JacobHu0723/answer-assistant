# 屏幕识题解答助手 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 构建一个 Android 悬浮识题助手：录屏截屏 → 多模态模型解题 → 可拖动/最小化/追问的悬浮答案窗，历史与 Key 全本地。

**Architecture:** 单 Activity + Compose 三屏主界面；`:core:capture` 持有 MediaProjection 前台服务与截屏引擎，`:core:overlay` 用 WindowManager + ComposeView 承载控制胶囊与答案窗，`:core:session` 以“单活跃会话”状态机串联 `:core:ai` 与 `:core:data`，`:core:render` 用 WebView + 本地 KaTeX 渲染流式 Markdown。

**Tech Stack:** Kotlin、Jetpack Compose、Hilt、Room、DataStore、OkHttp + kotlinx.serialization、MediaProjection/VirtualDisplay/ImageReader、WebView + KaTeX + markdown-it、Coil、JUnit4 + Truth + Robolectric + MockWebServer + Compose UI Test。

**Spec:** `docs/superpowers/specs/2026-12-01-screen-answer-assistant-design.md`

## Global Constraints

- 包名 `com.jacob.answerassistant`；应用工作名 `Answer Assistant`。
- `minSdk 29`，`compileSdk 36`，`targetSdk 36`，JDK 17。AGP/Kotlin/Compose BOM 用实施当日 Android Studio 稳定版生成的版本目录，不得降级 SDK 底线。
- 模块：`:app`、`:core:designsystem`、`:core:data`、`:core:ai`、`:core:session`、`:core:render`、`:core:capture`、`:core:overlay`。
- 任一时刻只有一个活跃模型流；再次识屏/关闭答案窗/退出都取消在途请求并保存已生成部分（状态 `stopped`）；最小化不取消；流式中禁止追问。
- 截图前必须隐藏全部悬浮层（2 帧 + 80ms），抓帧后恢复；截图中不得出现任何本应用悬浮元素。
- 模型预置：DeepSeek `deepseek-flash` @ `https://api.deepseek.com`；智谱 `glm-5.3-flash` @ `https://open.bigmodel.cn/api/paas/v4`；百炼 `qwen4-max` @ `https://dashscope.aliyuncs.com/compatible-mode/v1`（按量 Key `sk-`）。baseUrl 可编辑；自定义模型走 OpenAI 兼容。
- 单次请求 `max_tokens = 32768`（思考与答案共享）；上下文保留 system + 首图 + 最近 8 轮，输入估算上限 60k token；不重放 reasoning。
- 只动 `graphicsLayer`（translation/scale/alpha/rotation）；UI 动效 ≤300ms；进入/退出 ease-out，禁止 ease-in；spring 默认 damping 1.0，拖拽甩出 0.8；入场 `scale(0.95)+alpha`；尊重系统“移除动画”。
- 禁止 emoji 充当图标；禁止用灰色小字承载操作说明；所有失败态必须有可执行按钮。
- API Key 用 Android Keystore AES-GCM 加密后本地存储；Key 与截图不得写入日志。
- 不做：FLAG_SECURE 绕过（任何阶段）、隐藏录屏指示、云同步、自动答题、离线 OCR、拍题（v1）。
- 代码注释英文；UI 文案中文；提交信息英文。

## Review Focus

1. **截屏竞态**：悬浮层隐藏/恢复与抓帧的时序——任何一次截图中出现胶囊或答案窗即为缺陷。
2. **在途请求生命周期**：再次识屏、关闭、最小化、退出、进程被杀时，流是否正确取消、部分答案是否落库、是否出现后台静默计费。
3. **输入法**：悬浮窗内输入框聚焦时键盘是否遮挡/无法弹出；降级全屏输入 Activity 是否可用。
4. **黑帧与权限失败**：FLAG_SECURE 页面、录屏被拒、悬浮权限被撤销时是否明确提示且不挂起。
5. **服务商差异**：思考字段（`reasoning_content`/`reasoning`）、`detail` 参数、401/429/流中断是否被正确映射；首图是否只在首轮发送。

---

## File Structure

```
settings.gradle.kts / build.gradle.kts / gradle.properties / .gitignore
gradle/libs.versions.toml
app/
  build.gradle.kts
  src/main/AndroidManifest.xml
  src/main/java/com/jacob/answerassistant/
    AnswerApplication.kt
    MainActivity.kt
    nav/AppNavHost.kt
    ui/AnswerApp.kt
    ui/launch/LaunchImportScreen.kt
    ui/launch/LaunchImportViewModel.kt
    ui/history/HistoryScreen.kt
    ui/history/HistoryViewModel.kt
    ui/history/SessionDetailScreen.kt
    ui/history/SessionDetailViewModel.kt
    ui/settings/SettingsScreen.kt
    ui/settings/SettingsViewModel.kt
    permission/PermissionCoordinator.kt
    di/AppModule.kt
core/designsystem/
  src/main/java/com/jacob/answerassistant/designsystem/
    theme/Color.kt Type.kt Theme.kt Tokens.kt
    component/GlassSurface.kt FloatingTabBar.kt PrimaryButton.kt
  src/androidTest/java/.../FloatingTabBarTest.kt
core/data/
  src/main/java/com/jacob/answerassistant/data/
    db/AnswerDatabase.kt SessionEntity.kt MessageEntity.kt SessionDao.kt MessageDao.kt
    repository/SessionStore.kt SessionRepository.kt
    image/ImageStore.kt FileImageStore.kt
    secure/SecureKeyStore.kt
    settings/SettingsStore.kt AppSettings.kt
    di/DataModule.kt
  src/test/java/.../SessionDaoTest.kt FileImageStoreTest.kt SettingsStoreTest.kt
  src/androidTest/java/.../SecureKeyStoreTest.kt
core/ai/
  src/main/java/com/jacob/answerassistant/ai/
    ProviderConfig.kt ProviderPresets.kt ChatMessage.kt ChatStreamEvent.kt
    AiClient.kt OpenAiCompatibleClient.kt SseParser.kt ChatChunkParser.kt
    di/AiModule.kt
  src/test/java/.../SseParserTest.kt ChatChunkParserTest.kt OpenAiCompatibleClientTest.kt ProviderPresetsTest.kt
core/session/
  src/main/java/com/jacob/answerassistant/session/
    SessionManager.kt SessionState.kt PromptBuilder.kt TokenEstimator.kt
    di/SessionModule.kt
  src/test/java/.../SessionManagerTest.kt PromptBuilderTest.kt
core/render/
  src/main/java/com/jacob/answerassistant/render/
    RenderBridge.kt AnswerWebView.kt
  src/main/assets/render/index.html render.js katex/
  src/androidTest/java/.../AnswerWebViewTest.kt
core/capture/
  src/main/java/com/jacob/answerassistant/capture/
    CaptureService.kt CaptureController.kt ScreenCaptureEngine.kt
    MediaProjectionScreenCaptureEngine.kt BlackFrameDetector.kt ImageScaler.kt
    FrameWaiter.kt CaptureBlocker.kt CaptureResult.kt
    di/CaptureModule.kt
  src/main/AndroidManifest.xml
  src/test/java/.../BlackFrameDetectorTest.kt ImageScalerTest.kt CaptureControllerTest.kt
core/overlay/
  src/main/java/com/jacob/answerassistant/overlay/
    OverlayController.kt ControlPillWindow.kt AnswerPanelWindow.kt
    ui/ControlPillContent.kt ui/AnswerPanelContent.kt SnapMath.kt
    di/OverlayModule.kt
  src/test/java/.../SnapMathTest.kt
  src/androidTest/java/.../ControlPillTest.kt AnswerPanelTest.kt
docs/superpowers/plans/2026-12-01-screen-answer-assistant.md   (this file)
README.md / CLAUDE.md                                         (Task 16)
```

依赖方向：`:app` → 全部；`:core:overlay` → `:core:session`、`:core:render`、`:core:capture`、`:core:designsystem`；`:core:session` → `:core:ai`、`:core:data`；`:core:capture`/`:core:ai`/`:core:data` 互不依赖；`:core:render`/`:core:designsystem` 只依赖 Compose。禁止反向依赖。

---

### Task 1: Gradle 多模块骨架与三屏外壳

**Files:**
- Create: `settings.gradle.kts`、`build.gradle.kts`、`gradle.properties`、`gradle/libs.versions.toml`、`.gitignore`
- Create: `app/build.gradle.kts`、`app/src/main/AndroidManifest.xml`
- Create: `app/src/main/java/com/jacob/answerassistant/AnswerApplication.kt`、`MainActivity.kt`、`ui/AnswerApp.kt`
- Create: `app/src/main/java/com/jacob/answerassistant/ui/launch/LaunchImportScreen.kt`、`ui/history/HistoryScreen.kt`、`ui/settings/SettingsScreen.kt`（仅占位 Composable）
- Create: 8 个模块的 `build.gradle.kts` 与 `src/main/AndroidManifest.xml`

**Interfaces:**
- Produces: 可构建的模块图；`AnswerApplication : Application`（`@HiltAndroidApp`）；`MainActivity` 启动 `AnswerApp()`；三个占位路由 `launch`、`history`、`settings`。

- [ ] **Step 1: 创建根构建与模块骨架**

`settings.gradle.kts` 包含全部 8 个模块；`libs.versions.toml` 登记 agp、kotlin、ksp、compose-bom、hilt、room、datastore、okhttp、serialization、coil、navigation、lifecycle、junit、truth、robolectric、mockwebserver、compose-ui-test。每个模块使用 `com.android.library`（app 用 `com.android.application`）+ `org.jetbrains.kotlin.android` + KSP/Hilt 插件，命名空间 `com.jacob.answerassistant[.模块]`。

- [ ] **Step 2: 验证构建**

Run: `.\gradlew.bat :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: 实现最小三屏外壳**

`AnswerApp` 用 `Scaffold` + 临时 `NavigationBar`（Task 2 替换为悬浮 tabbar）切换三个占位页；`LaunchImportScreen` 显示主按钮「开始识屏」与次按钮「从相册导入」；字符串全部进 `stringResource`。

- [ ] **Step 4: 再次构建并手动启动**

Run: `.\gradlew.bat :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`；安装后三个 tab 可切换。

- [ ] **Step 5: Commit**

```bash
git add settings.gradle.kts build.gradle.kts gradle.properties gradle/libs.versions.toml .gitignore app core
git commit -m "chore: scaffold multi-module Android project"
```

---

### Task 2: 设计系统与悬浮 tabbar

**Files:**
- Create: `core/designsystem/src/main/java/com/jacob/answerassistant/designsystem/theme/Color.kt`、`Type.kt`、`Theme.kt`、`Tokens.kt`
- Create: `.../component/GlassSurface.kt`、`FloatingTabBar.kt`、`PrimaryButton.kt`
- Test: `core/designsystem/src/androidTest/java/com/jacob/answerassistant/designsystem/FloatingTabBarTest.kt`
- Modify: `app/src/main/java/.../ui/AnswerApp.kt`（使用 FloatingTabBar）

**Interfaces:**
- Produces:
  - `data class TabItem(val route: String, val label: String, val icon: ImageVector)`
  - `@Composable fun FloatingTabBar(items: List<TabItem>, selectedRoute: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier)`
  - `@Composable fun GlassSurface(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit)`
  - `AnswerTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit)`
  - 颜色 token 见 Spec §12.3；测试标签 `tab_launch`、`tab_history`、`tab_settings`。

- [ ] **Step 1: 写失败的 Compose UI 测试**

```kotlin
@get:Rule val compose = createComposeRule()

@Test fun selecting_history_invokes_callback() {
    var selected: String? = null
    compose.setContent {
        AnswerTheme {
            FloatingTabBar(items = DemoTabs, selectedRoute = "launch", onSelect = { selected = it })
        }
    }
    compose.onNodeWithTag("tab_history").performClick()
    assertEquals("history", selected)
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `.\gradlew.bat :core:designsystem:connectedDebugAndroidTest --tests "*FloatingTabBarTest*"`
Expected: FAIL（类/函数不存在）

- [ ] **Step 3: 实现 theme token 与组件**

`FloatingTabBar` 为底部悬浮胶囊：`Surface` 形状 `RoundedCornerShape(28.dp)`、距底 16.dp、水平居中；选中项 `animateFloatAsState` 缩放 1.0→1.05（180ms ease-out）；滚动收窄留给 Task 15。`GlassSurface` 用半透明底色 + 1px 边框 + 阴影（悬浮窗材质近似）。

- [ ] **Step 4: 测试通过并替换 app 导航栏**

Run: `.\gradlew.bat :core:designsystem:connectedDebugAndroidTest --tests "*FloatingTabBarTest*"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add core/designsystem app/src/main/java/com/jacob/answerassistant/ui/AnswerApp.kt
git commit -m "feat: add design system and floating tab bar"
```

---

### Task 3: Room 数据层与截图仓库

**Files:**
- Create: `core/data/src/main/java/com/jacob/answerassistant/data/db/SessionEntity.kt`、`MessageEntity.kt`、`SessionDao.kt`、`MessageDao.kt`、`AnswerDatabase.kt`
- Create: `.../repository/SessionStore.kt`、`SessionRepository.kt`
- Create: `.../image/ImageStore.kt`、`FileImageStore.kt`
- Create: `.../di/DataModule.kt`
- Test: `core/data/src/test/java/com/jacob/answerassistant/data/SessionDaoTest.kt`（Robolectric）

**Interfaces:**
- Produces:
  - `SessionEntity(id: String, createdAt: Long, updatedAt: Long, source: String, imagePath: String, title: String, modelId: String)`
  - `MessageEntity(id: String, sessionId: String, role: String, content: String, reasoning: String?, modelId: String?, status: String, createdAt: Long)`
  - `interface SessionStore`：`observeSessions(): Flow<List<SessionEntity>>`、`search(q: String): Flow<List<SessionEntity>>`、`observeMessages(sessionId: String): Flow<List<MessageEntity>>`、`suspend getSession(id): SessionEntity?`、`suspend getMessages(id): List<MessageEntity>`、`suspend createSession(imagePath: String, source: String, modelId: String, title: String): SessionEntity`、`suspend addMessage(sessionId: String, role: String, content: String, reasoning: String?, modelId: String?, status: String): MessageEntity`、`suspend updateMessage(id, content, reasoning, status)`、`suspend deleteSession(id)`、`suspend clearAll()`
  - `interface ImageStore`：`suspend saveScreenshot(bitmap: Bitmap, id: String): String`（返回绝对路径）、`suspend load(path: String): Bitmap?`、`suspend delete(path: String)`、`suspend deleteAll()`
- Consumes: 无。

- [ ] **Step 1: 写失败的 DAO 测试（Robolectric + 内存 Room）**

```kotlin
@Test fun search_matches_message_content() = runBlocking {
    val session = repo.createSession("/tmp/a.webp", "screen", "deepseek", "答案：B")
    repo.addMessage(session.id, "assistant", "第二步用勾股定理", null, "deepseek", "done")
    assertEquals(1, repo.search("勾股").first().size)
    assertEquals(1, repo.search("答案").first().size)
}

@Test fun delete_session_cascades_messages() = runBlocking {
    val s = repo.createSession("/tmp/a.webp", "screen", "deepseek", "t")
    repo.addMessage(s.id, "user", "hi", null, null, "done")
    repo.deleteSession(s.id)
    assertTrue(repo.getMessages(s.id).isEmpty())
}
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :core:data:testDebugUnitTest --tests "*SessionDaoTest*"`
Expected: FAIL（`SessionRepository` 未定义）

- [ ] **Step 3: 实现实体、DAO、仓库、ImageStore**

Room 外键 `MessageEntity.sessionId → SessionEntity.id`，`onDelete = CASCADE`，`Index("sessionId")`；`search` 用 `title LIKE '%'||:q||'%'` 或子查询 `messages.content`；`FileImageStore` 存 `filesDir/history/<uuid>.webp`，压缩长边 ≤1600、质量 85；`clearAll` 先删 DB 再清目录。

- [ ] **Step 4: 测试通过**

Run: `.\gradlew.bat :core:data:testDebugUnitTest --tests "*SessionDaoTest*"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add core/data
git commit -m "feat: add room session store and screenshot repository"
```

---

### Task 4: 加密 Key 存储与设置存储

**Files:**
- Create: `core/data/src/main/java/com/jacob/answerassistant/data/secure/SecureKeyStore.kt`
- Create: `.../settings/AppSettings.kt`、`SettingsStore.kt`
- Test: `core/data/src/androidTest/java/.../SecureKeyStoreTest.kt`
- Test: `core/data/src/test/java/.../SettingsStoreTest.kt`（Robolectric）

**Interfaces:**
- Produces:
  - `class SecureKeyStore(context: Context)`：`putKey(providerId: String, key: String)`、`getKey(providerId: String): String?`、`removeKey(providerId: String)`、`clear()`
  - `data class AppSettings(val defaultProviderId: String = "deepseek", val defaultModelId: String = "deepseek-flash", val quickMode: Boolean = false, val followSystemTheme: Boolean = true, val darkTheme: Boolean = false)`
  - `class SettingsStore(context: Context)`：`val settings: Flow<AppSettings>`、`suspend setDefaultModel(providerId, modelId)`、`suspend setQuickMode(Boolean)`、`suspend setTheme(followSystem: Boolean, dark: Boolean)`

- [ ] **Step 1: 写失败的加密往返测试（仪器测试）**

```kotlin
@Test fun key_round_trips_and_is_not_stored_in_plaintext() {
    store.putKey("deepseek", "sk-test-123")
    assertEquals("sk-test-123", store.getKey("deepseek"))
    assertFalse(prefsFile.readText().contains("sk-test-123"))
}
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :core:data:connectedDebugAndroidTest --tests "*SecureKeyStoreTest*"`
Expected: FAIL

- [ ] **Step 3: 实现 Keystore AES-GCM 与 DataStore 设置**

Keystore alias `answer_assistant_keys`，AES/GCM/NoPadding，随机 12-byte IV 与密文一起 Base64 存 SharedPreferences；`getKey` 解密失败返回 null。`SettingsStore` 用 Preferences DataStore。

- [ ] **Step 4: 测试通过**

Run: `.\gradlew.bat :core:data:connectedDebugAndroidTest --tests "*SecureKeyStoreTest*"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add core/data
git commit -m "feat: add encrypted key store and settings"
```

---

### Task 5: AI 客户端、SSE 解析与预置

**Files:**
- Create: `core/ai/src/main/java/com/jacob/answerassistant/ai/ProviderConfig.kt`、`ProviderPresets.kt`、`ChatMessage.kt`、`ChatStreamEvent.kt`、`AiClient.kt`、`OpenAiCompatibleClient.kt`、`SseParser.kt`、`ChatChunkParser.kt`、`di/AiModule.kt`
- Test: `core/ai/src/test/java/.../SseParserTest.kt`、`ChatChunkParserTest.kt`、`OpenAiCompatibleClientTest.kt`、`ProviderPresetsTest.kt`

**Interfaces:**
- Produces:
  - `data class ProviderConfig(val id: String, val name: String, val baseUrl: String, val model: String, val supportsDetailParam: Boolean, val thinkingCanDisable: Boolean, val defaultReasoningEffort: String?)`
  - `data class ChatMessage(val role: String, val content: String, val imageBase64: String? = null)`
  - `sealed interface ChatStreamEvent { data class Content(val text: String); data class Reasoning(val text: String); data object Done; data class Failure(val kind: AiErrorKind, val message: String) }`
  - `enum class AiErrorKind { AUTH, RATE_LIMIT, NETWORK, SERVER, CANCELLED, UNKNOWN }`
  - `interface AiClient { fun stream(config: ProviderConfig, apiKey: String, messages: List<ChatMessage>, quickMode: Boolean): Flow<ChatStreamEvent> }`
  - `object ProviderPresets { val deepSeek: ProviderConfig; val zhipu: ProviderConfig; val bailian: ProviderConfig; val all: List<ProviderConfig>; fun custom(name: String, baseUrl: String, model: String): ProviderConfig }`
  - `class SseParser { fun feed(line: String): List<SseEvent> }`，`sealed interface SseEvent { data class Data(val json: String); data object Done }`
  - `class ChatChunkParser { fun parse(dataJson: String): ChatStreamEvent? }`

- [ ] **Step 1: 写失败的解析测试**

```kotlin
@Test fun parses_content_delta() {
    assertEquals(listOf<SseEvent>(SseEvent.Data("""{"choices":[{"delta":{"content":"B"}}]}""")),
        parser.feed("""data: {"choices":[{"delta":{"content":"B"}}]}"""))
}
@Test fun parses_reasoning_and_done() {
    assertEquals(ChatStreamEvent.Reasoning("先配方"), chunk.parse("""{"choices":[{"delta":{"reasoning_content":"先配方"}}]}"""))
    assertEquals(listOf(SseEvent.Done), parser.feed("data: [DONE]"))
}
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :core:ai:testDebugUnitTest --tests "*SseParserTest*" --tests "*ChatChunkParserTest*"`
Expected: FAIL

- [ ] **Step 3: 实现解析器与客户端**

客户端用 OkHttp POST `$baseUrl/chat/completions`，`Accept: text/event-stream`，按行读取响应体；请求体：`model`、`messages`、`stream=true`、`max_tokens=32768`、`temperature=1.0`、`top_p=0.95`；`detail:"high"` 仅当 `supportsDetailParam`；`thinking:{"type":"disabled"}` 仅当 `quickMode && thinkingCanDisable`；`reasoning_effort` 默认 `high`，快速模式 `low`。错误映射：401/403→AUTH，429→RATE_LIMIT，5xx→SERVER，IO→NETWORK。

- [ ] **Step 4: 写 MockWebServer 客户端测试并运行**

```kotlin
server.enqueue(MockResponse().setResponseCode(200)
    .setHeader("Content-Type", "text/event-stream")
    .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"B\"}}]}\n\ndata: [DONE]\n\n"))
val events = client.stream(ProviderPresets.deepSeek, "sk-x", messages, quickMode = false).toList()
assertEquals(listOf(ChatStreamEvent.Content("B"), ChatStreamEvent.Done), events)
```

再补三个请求体断言：DeepSeek 含 `"detail":"high"`；百炼快速模式含 `"reasoning_effort":"low"`；智谱含 `"thinking":{"type":"enabled"}`。

Run: `.\gradlew.bat :core:ai:testDebugUnitTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add core/ai
git commit -m "feat: add openai-compatible client with sse parsing"
```

---

### Task 6: WebView 渲染层（Markdown + KaTeX）

**Files:**
- Create: `core/render/src/main/java/com/jacob/answerassistant/render/RenderBridge.kt`、`AnswerWebView.kt`
- Create: `core/render/src/main/assets/render/index.html`、`render.js`
- Create: `core/render/src/main/assets/render/katex/`（从 KaTeX 官方 dist 复制 CSS/JS/字体，离线）
- Test: `core/render/src/androidTest/java/.../AnswerWebViewTest.kt`

**Interfaces:**
- Produces:
  - `class RenderBridge(webView: WebView)`：`fun setDocument(markdown: String)`、`fun appendChunk(chunk: String)`（内部 100ms 节流）、`fun setDark(dark: Boolean)`、`fun scrollToBottom()`、`fun copyAll()`
  - `@Composable fun AnswerWebView(state: AnswerRenderState, modifier: Modifier = Modifier)`，`data class AnswerRenderState(val markdown: String, val dark: Boolean)`
  - JS：`window.AnswerRender.setMarkdown(md)`、`appendChunk(md)`、`setTheme(dark)`、`scrollToBottom()`
  - 测试标签 `answer_webview`

- [ ] **Step 1: 写失败的仪器测试**

```kotlin
@get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

@Test fun web_view_is_present_and_loads_renderer() {
    compose.setContent {
        AnswerWebView(AnswerRenderState("## 第 1 题\n答案：$x=1$", dark = false))
    }
    compose.onNodeWithTag("answer_webview").assertExists()
}
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :core:render:connectedDebugAndroidTest --tests "*AnswerWebViewTest*"`
Expected: FAIL

- [ ] **Step 3: 实现本地渲染页**

`index.html` 加载本地 `katex.min.css`、`katex.min.js`、`auto-render.min.js`、`markdown-it.min.js`；`render.js` 暴露上述 API，未闭合 `$$` 先按纯文本显示；CSS 变量随 `data-theme` 切换；禁用文件访问与外部导航；WebView 设置 `javaScriptEnabled=true`、`allowFileAccess=false`、`allowContentAccess=false`。

- [ ] **Step 4: 测试通过并手动检查复制/公式**

Run: `.\gradlew.bat :core:render:connectedDebugAndroidTest --tests "*AnswerWebViewTest*"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add core/render
git commit -m "feat: add offline markdown and katex renderer"
```

---

### Task 7: 会话状态机（单活跃流）

**Files:**
- Create: `core/session/src/main/java/com/jacob/answerassistant/session/SessionManager.kt`、`SessionState.kt`、`PromptBuilder.kt`、`TokenEstimator.kt`、`di/SessionModule.kt`
- Test: `core/session/src/test/java/.../SessionManagerTest.kt`、`PromptBuilderTest.kt`

**Interfaces:**
- Produces:
  - `class SessionManager(aiClient: AiClient, sessionStore: SessionStore, imageStore: ImageStore, keyStore: SecureKeyStore, settingsStore: SettingsStore)`
  - `val state: StateFlow<SessionState>`；`val currentSessionId: StateFlow<String?>`
  - `fun startCapture(bitmap: Bitmap, source: String)`；`fun sendFollowUp(text: String): Boolean`（流式中返回 false）；`fun stop()`；`fun closePanel()`；`fun exitAll()`
  - `sealed interface SessionState { data object Idle; data class Streaming(sessionId, answer, reasoning); data class Error(sessionId, message, kind) }`
  - `class PromptBuilder`：`fun systemPrompt(): String`、`fun followUpRule(): String`、`fun build(history: List<MessageEntity>, imageBase64: String, newUserText: String?): List<ChatMessage>`、`fun truncate(messages: List<ChatMessage>, maxEstimatedTokens: Int = 60_000): List<ChatMessage>`
- Consumes: `AiClient`、`SessionStore`、`ImageStore`、`SecureKeyStore`、`SettingsStore`（Task 3–5）。

- [ ] **Step 1: 写失败的并发测试（FakeAiClient 用 MutableSharedFlow）**

```kotlin
@Test fun new_capture_cancels_previous_and_marks_it_stopped() = runTest {
    manager.startCapture(bitmap1, "screen")
    manager.startCapture(bitmap2, "screen")
    val messages = store.getMessages(previousId)
    assertEquals("stopped", messages.last().status)
    assertEquals(1, fakeAi.activeStreams)
}

@Test fun follow_up_is_rejected_while_streaming() = runTest {
    manager.startCapture(bitmap, "screen")
    assertFalse(manager.sendFollowUp("为什么？"))
}
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :core:session:testDebugUnitTest --tests "*SessionManagerTest*"`
Expected: FAIL

- [ ] **Step 3: 实现 Job 生命周期与落库**

`startCapture`：`cancelActive(markStopped=true)` → `imageStore.saveScreenshot` → `sessionStore.createSession` → 插入 user 消息「请解答截图中的题目」→ 启动 `viewModelScope`/专用 `CoroutineScope` 的流；每 750ms 或终止时 `updateMessage`；`Content` 追加答案、`Reasoning` 追加思考、`Done` 标 `done`、`Failure` 标 `error`。`closePanel()` = `stop()`；`exitAll()` = `stop()` + 清空当前 id。取消用 `CancellationException`，不得记为错误。

- [ ] **Step 4: 写 Prompt 测试并运行**

```kotlin
@Test fun truncation_keeps_system_first_image_and_last_8_turns() {
    val result = builder.truncate(messages, maxEstimatedTokens = 60_000)
    assertEquals("system", result.first().role)
    assertNotNull(result[1].imageBase64)
    assertTrue(result.size <= 2 + 16)
}
```

Run: `.\gradlew.bat :core:session:testDebugUnitTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add core/session
git commit -m "feat: add single-active-stream session manager"
```

---

### Task 8: 截屏引擎与前台服务

**Files:**
- Create: `core/capture/src/main/java/com/jacob/answerassistant/capture/BlackFrameDetector.kt`、`ImageScaler.kt`、`ScreenCaptureEngine.kt`、`MediaProjectionScreenCaptureEngine.kt`、`FrameWaiter.kt`、`CaptureBlocker.kt`、`CaptureResult.kt`、`CaptureController.kt`、`CaptureService.kt`、`di/CaptureModule.kt`
- Create: `core/capture/src/main/AndroidManifest.xml`
- Test: `core/capture/src/test/java/.../BlackFrameDetectorTest.kt`、`ImageScalerTest.kt`、`CaptureControllerTest.kt`

**Interfaces:**
- Produces:
  - `interface ScreenCaptureEngine { fun capture(projection: MediaProjection, width: Int, height: Int): Bitmap? }`
  - `object BlackFrameDetector { fun isBlack(bitmap: Bitmap, threshold: Float = 0.02f): Boolean }`
  - `object ImageScaler { fun downscale(bitmap: Bitmap, maxLongSide: Int = 1600): Bitmap }`
  - `interface FrameWaiter { suspend fun awaitFrames(count: Int) }`
  - `interface CaptureBlocker { suspend fun hideForCapture(); fun restoreAfterCapture() }`
  - `sealed interface CaptureResult { data class Success(val bitmap: Bitmap); data object BlackFrame; data class Failure(val message: String) }`
  - `class CaptureController(engine: ScreenCaptureEngine, blocker: CaptureBlocker, frameWaiter: FrameWaiter)`：`suspend fun capture(projection: MediaProjection, width: Int, height: Int): CaptureResult`
  - `class CaptureService : Service`（FGS type `mediaProjection`，`StateFlow<Boolean> running`，通知含「停止」动作）

- [ ] **Step 1: 写失败的黑帧/缩放/时序测试**

```kotlin
@Test fun solid_black_is_black() = assertTrue(BlackFrameDetector.isBlack(solidBitmap(Color.BLACK)))
@Test fun text_on_white_is_not_black() = assertFalse(BlackFrameDetector.isBlack(textBitmap()))
@Test fun capture_hides_then_restores() = runTest {
    controller.capture(projection, 1080, 2400)
    assertEquals(listOf("hide", "capture", "restore"), blockerAndEngine.calls)
}
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :core:capture:testDebugUnitTest --tests "*BlackFrameDetectorTest*" --tests "*CaptureControllerTest*"`
Expected: FAIL

- [ ] **Step 3: 实现 VirtualDisplay + ImageReader 与控制器**

`MediaProjectionScreenCaptureEngine` 创建 `VirtualDisplay`（`ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)`），`acquireLatestImage` 转 Bitmap 并处理 rowPadding；等待 2 帧用 `Choreographer` 实现；`CaptureController` 先 `hideForCapture`，`awaitFrames(2)` + `delay(80)`，抓帧，`finally restoreAfterCapture`。`BlackFrameDetector` 采样步长 16px，平均亮度 < 8/255 且方差极低判定黑帧。`CaptureService` 在 `onStartCommand` 创建 MediaProjection，注册 `MediaProjection.Callback`，停止时释放。

- [ ] **Step 4: 测试通过并手动验证截图不含悬浮层**

Run: `.\gradlew.bat :core:capture:testDebugUnitTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add core/capture
git commit -m "feat: add media projection capture pipeline"
```

---

### Task 9: 悬浮控制胶囊与答案窗

**Files:**
- Create: `core/overlay/src/main/java/com/jacob/answerassistant/overlay/SnapMath.kt`、`OverlayController.kt`、`ControlPillWindow.kt`、`AnswerPanelWindow.kt`、`ui/ControlPillContent.kt`、`ui/AnswerPanelContent.kt`、`di/OverlayModule.kt`
- Test: `core/overlay/src/test/java/.../SnapMathTest.kt`
- Test: `core/overlay/src/androidTest/java/.../ControlPillTest.kt`、`AnswerPanelTest.kt`

**Interfaces:**
- Produces:
  - `object SnapMath { fun snapToEdge(x: Float, y: Float, screenW: Int, screenH: Int, viewW: Int, viewH: Int, margin: Int): PointF; fun shouldMinimizeAfterDrag(x: Float, screenW: Int, viewW: Int, threshold: Int): Boolean }`
  - `class OverlayController(context: Context, sessionManager: SessionManager, ...) : CaptureBlocker`
  - `fun showControlPill()`、`fun showAnswerPanel()`、`fun minimizePanel()`、`fun removeAll()`、`override suspend fun hideForCapture()`、`override fun restoreAfterCapture()`
  - `ControlPillContent(onCapture: () -> Unit, onExit: () -> Unit)`；`AnswerPanelContent(state: SessionState, modelName: String, onSend: (String) -> Unit, onStop: () -> Unit, onCopy: () -> Unit, onRetry: () -> Unit, onMinimize: () -> Unit, onClose: () -> Unit)`

- [ ] **Step 1: 写失败的吸附测试**

```kotlin
@Test fun snaps_to_nearer_edge_with_margin() {
    val p = SnapMath.snapToEdge(x = 900f, y = 1200f, screenW = 1080, screenH = 2400, viewW = 140, viewH = 56, margin = 12)
    assertEquals(1080f - 140f - 12f, p.x)
}
@Test fun drag_near_edge_minimizes() = assertTrue(SnapMath.shouldMinimizeAfterDrag(20f, 1080, 420, 24))
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :core:overlay:testDebugUnitTest --tests "*SnapMathTest*"`
Expected: FAIL

- [ ] **Step 3: 实现两个 WindowManager 窗口**

控制胶囊：`TYPE_APPLICATION_OVERLAY`、`FLAG_NOT_FOCUSABLE`、`WRAP_CONTENT`，拖动阈值 8dp，点击识屏；退出直接 `CaptureService.stop` + `removeAll`。答案窗：宽屏 − 24dp，高 ≤ 62% 屏高，底部 24dp；顶部拖拽条 + 模型名 + 复制全文 + 最小化；拖到左右/底边 24dp 内松手 → 最小化为 44dp 边缘把手；输入框聚焦时清除 `FLAG_NOT_FOCUSABLE` 并 `softInputMode=adjustResize`；错误态显示重试与换模型按钮；输入法失败时降级为全屏透明输入 Activity（Task 15 验证）。`hideForCapture` 将两个窗口视图设为 `INVISIBLE` 并清触摸标志，`restore` 恢复。

- [ ] **Step 4: 测试通过并手动验证拖动/最小化/恢复**

Run: `.\gradlew.bat :core:overlay:testDebugUnitTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add core/overlay
git commit -m "feat: add floating control pill and answer panel"
```

---

### Task 10: 权限链路与端到端接线

**Files:**
- Create: `app/src/main/java/com/jacob/answerassistant/permission/PermissionCoordinator.kt`
- Create: `app/src/main/java/com/jacob/answerassistant/ui/launch/LaunchImportViewModel.kt`
- Modify: `MainActivity.kt`、`ui/launch/LaunchImportScreen.kt`、`app/src/main/AndroidManifest.xml`、`app/src/main/java/.../di/AppModule.kt`
- Test: `app/src/test/java/.../LaunchImportViewModelTest.kt`

**Interfaces:**
- Produces:
  - `class PermissionCoordinator(context: Context)`：`fun canDrawOverlays(): Boolean`、`fun overlaySettingsIntent(): Intent`、`fun hasNotificationPermission(): Boolean`
  - `class LaunchImportViewModel(captureController, sessionManager, overlayController)`：`val isCapturing: StateFlow<Boolean>`、`fun onCapturePermissionGranted(resultCode: Int, data: Intent)`、`fun onCapturePressed()`、`fun onExitPressed()`
- Consumes: Task 3–9。

- [ ] **Step 1: 写失败的 ViewModel 测试**

```kotlin
@Test fun granted_permission_starts_capture_and_shows_pill() = runTest {
    vm.onCapturePermissionGranted(Activity.RESULT_OK, Intent())
    verify(overlay).showControlPill()
    assertTrue(vm.isCapturing.value)
}
@Test fun denied_permission_sets_error_and_does_not_start() { ... }
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "*LaunchImportViewModelTest*"`
Expected: FAIL

- [ ] **Step 3: 接权限与截屏按钮**

Manifest 加 `SYSTEM_ALERT_WINDOW`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_MEDIA_PROJECTION`、`POST_NOTIFICATIONS`、`INTERNET`；`MainActivity` 用 `rememberLauncherForActivityResult(StartActivityForResult())` 申请 `MediaProjectionManager.createScreenCaptureIntent()`；授权后启动 `CaptureService` 并 `overlay.showControlPill()`；识屏按钮调用 `CaptureController.capture` → `SessionManager.startCapture` → `overlay.showAnswerPanel()`；黑帧显示「此页面禁止截屏」卡片 + 相册导入按钮。

- [ ] **Step 4: 测试通过并手动走通一次真机识屏**

Run: `.\gradlew.bat :app:testDebugUnitTest`
Expected: PASS；真机：开始识屏 → 授权 → 胶囊出现 → 点击 → 答案窗流式出现。

- [ ] **Step 5: Commit**

```bash
git add app
git commit -m "feat: wire capture permissions and end-to-end flow"
```

---

### Task 11: 历史列表、详情与追问

**Files:**
- Create: `app/src/main/java/.../ui/history/HistoryViewModel.kt`、`SessionDetailViewModel.kt`
- Modify: `HistoryScreen.kt`、`SessionDetailScreen.kt`、`nav/AppNavHost.kt`、`ui/launch/LaunchImportScreen.kt`、`ui/launch/LaunchImportViewModel.kt`
- Test: `app/src/test/java/.../HistoryViewModelTest.kt`、`SessionDetailViewModelTest.kt`
- Test: `app/src/androidTest/java/.../HistoryScreenTest.kt`

**Interfaces:**
- Produces:
  - `HistoryViewModel(sessionStore)`：`val sessions: StateFlow<List<SessionEntity>>`、`fun search(q: String)`、`fun delete(id: String)`
  - `SessionDetailViewModel(sessionStore, sessionManager)`：`val session: StateFlow<SessionEntity?>`、`val messages: StateFlow<List<MessageEntity>>`、`fun sendFollowUp(text: String)`、`fun stop()`、`fun regenerate()`
  - `LaunchImportViewModel` 增加 `val recentSession: StateFlow<SessionEntity?>`
- Consumes: Task 3、Task 7。

- [ ] **Step 1: 写失败的 ViewModel 测试**

```kotlin
@Test fun search_filters_by_answer_text() = runTest { vm.search("勾股"); ... }
@Test fun follow_up_appends_user_message_and_streams() = runTest { ... }
@Test fun regenerate_replaces_last_assistant_message() = runTest { ... }
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "*HistoryViewModelTest*" --tests "*SessionDetailViewModelTest*"`
Expected: FAIL

- [ ] **Step 3: 实现列表/详情/追问 UI**

历史卡片：缩略图（Coil 加载 `imagePath`）、时间、答案首行，左滑删除；搜索框接 `search(q)`；空态「去识屏」。启动页显示最近一次会话卡片，点击进入详情。详情：可折叠原图、头部复制全文、消息列表（答案用 `AnswerWebView`，思考默认折叠）、底部输入 + 停止/重新生成；重新生成替换最后一条 assistant 消息（决策见 Spec §4.1）。

- [ ] **Step 4: 测试通过**

Run: `.\gradlew.bat :app:testDebugUnitTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app
git commit -m "feat: add history, detail, and follow-up conversation"
```

---

### Task 12: 设置页与模型/Key 管理

**Files:**
- Create: `app/src/main/java/.../ui/settings/SettingsViewModel.kt`
- Modify: `SettingsScreen.kt`、`di/AppModule.kt`
- Test: `app/src/test/java/.../SettingsViewModelTest.kt`

**Interfaces:**
- Produces:
  - `SettingsViewModel(keyStore, settingsStore, aiClient)`：`val providers: List<ProviderConfig>`、`val settings: StateFlow<AppSettings>`、`fun saveKey(providerId, key)`、`fun testConnection(providerId, key): StateFlow<TestResult>`、`fun selectProvider(providerId, modelId)`、`fun setQuickMode(Boolean)`、`fun setTheme(followSystem, dark)`
  - `sealed interface TestResult { object Idle; object Testing; object Ok; data class Failed(val message: String) }`

- [ ] **Step 1: 写失败的 ViewModel 测试**

```kotlin
@Test fun save_key_encrypts_and_updates_default_model() = runTest {
    vm.saveKey("deepseek", "sk-x"); vm.selectProvider("deepseek", "deepseek-flash")
    assertEquals("deepseek-flash", settingsStore.settings.first().defaultModelId)
    assertEquals("sk-x", keyStore.getKey("deepseek"))
}
@Test fun test_connection_maps_401_to_auth_error() = runTest { ... }
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "*SettingsViewModelTest*"`
Expected: FAIL

- [ ] **Step 3: 实现设置 UI**

三个预置卡片 + 自定义；Key 输入 `PasswordVisualTransformation`，保存后只显示尾号；「测试连接」发送极小文本请求；快速模式开关；主题跟随系统/浅色/深色；数据管理入口；隐私说明（截图会发给所选服务商）；自定义 baseUrl/model 可编辑。

- [ ] **Step 4: 测试通过**

Run: `.\gradlew.bat :app:testDebugUnitTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app
git commit -m "feat: add settings and encrypted model keys"
```

---

### Task 13: 相册导入流程

**Files:**
- Create: `app/src/main/java/.../ui/launch/AlbumImportScreen.kt`、`AlbumImportViewModel.kt`
- Modify: `LaunchImportScreen.kt`、`nav/AppNavHost.kt`
- Test: `app/src/test/java/.../AlbumImportViewModelTest.kt`

**Interfaces:**
- Produces:
  - `AlbumImportViewModel(sessionManager)`：`val previewUri: StateFlow<Uri?>`、`fun onImagePicked(uri: Uri)`、`fun submit()`；提交后复用 `SessionDetailScreen` 展示结果
- Consumes: Task 7、Task 10。

- [ ] **Step 1: 写失败的 ViewModel 测试**

```kotlin
@Test fun picking_single_image_loads_preview_and_submit_starts_session() = runTest {
    vm.onImagePicked(uri); assertNotNull(vm.previewUri.value)
    vm.submit(); verify(sessionManager).startCapture(any(), eq("album"))
}
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "*AlbumImportViewModelTest*"`
Expected: FAIL

- [ ] **Step 3: 实现单选导入与预览**

用 `ActivityResultContracts.PickVisualMedia()`（`ImageOnly`，单选）；预览页显示图片与「开始解答」；解码为 Bitmap 后交给 `SessionManager.startCapture(bitmap, "album")`；结果页复用历史详情；v1 不裁剪。

- [ ] **Step 4: 测试通过并手动导入一张截图**

Run: `.\gradlew.bat :app:testDebugUnitTest`
Expected: PASS；真机：相册选图 → 预览 → 流式答案。

- [ ] **Step 5: Commit**

```bash
git add app
git commit -m "feat: add album import flow"
```

---

### Task 14: 删除单条与清空全部历史

**Files:**
- Modify: `SessionRepository.kt`、`HistoryScreen.kt`、`SettingsScreen.kt`、`HistoryViewModel.kt`、`SettingsViewModel.kt`
- Test: `core/data/src/test/java/.../ClearAllTest.kt`

**Interfaces:**
- Produces: `SessionRepository.clearAll()` 删除全部 sessions/messages 行与 `filesDir/history/` 文件；`HistoryViewModel.delete(id)`；设置页「清空全部历史」入口。

- [ ] **Step 1: 写失败的清空测试**

```kotlin
@Test fun clear_all_removes_rows_and_images() = runBlocking {
    val s = repo.createSession(imageStore.saveScreenshot(bitmap, "1"), "screen", "deepseek", "t")
    repo.clearAll()
    assertTrue(repo.observeSessions().first().isEmpty())
    assertFalse(File(s.imagePath).exists())
}
```

- [ ] **Step 2: 运行确认失败**

Run: `.\gradlew.bat :core:data:testDebugUnitTest --tests "*ClearAllTest*"`
Expected: FAIL

- [ ] **Step 3: 实现清空与确认 UI**

设置页「数据管理 → 清空全部历史」显示条数与占用空间，二次确认（红色破坏性按钮）；执行后清 DB + 图片目录；历史页左滑删除单条同时删图。

- [ ] **Step 4: 测试通过**

Run: `.\gradlew.bat :core:data:testDebugUnitTest --tests "*ClearAllTest*"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add core/data app
git commit -m "feat: add delete and clear-all history"
```

---

### Task 15: 材质、动效与 ROM 降级打磨

**Files:**
- Modify: `core/designsystem/.../FloatingTabBar.kt`、`GlassSurface.kt`、`core/overlay/.../ui/ControlPillContent.kt`、`AnswerPanelContent.kt`、`core/overlay/.../OverlayController.kt`
- Create: `app/src/main/java/.../ui/input/OverlayInputActivity.kt`（IME 降级，若需要）
- Test: 手动验收清单（记录进 `docs/verification.md`）

**Interfaces:**
- Consumes: 全部 UI 组件。
- Produces: 符合 Spec §12 的材质与动效；`review-animations` 审查记录。

- [ ] **Step 1: 应用 Emil 动效约束**

按 Spec §12.5：按压 scale 0.97（120ms）、答案窗 240ms ease-out、拖拽 spring damping 1.0、边缘高光 180ms、tabbar 收窄 180ms；只在 `graphicsLayer` 上动画；检查 `Settings.Global.ANIMATOR_DURATION_SCALE == 0` 时移除位移。主界面 tabbar/卡片用 RenderEffect 快照（或 Haze）实现真实背景模糊；悬浮窗保持半透明 + 边缘高光 + 噪点的近似材质。

- [ ] **Step 2: 真机验证 IME 与最小化**

在小米/红米与 Pixel 上验证：输入框聚焦键盘可见、窗口不被键盘完全遮挡；拖到边缘最小化为 44dp 把手、点击恢复；若悬浮窗无法弹出 IME，启用 `OverlayInputActivity`（全屏透明，输入后回传）。

- [ ] **Step 3: 运行 `review-animations` 审查**

用已安装的 `review-animations` skill 对改动做审查；逐条修复 block 级问题；记录 before/after。

- [ ] **Step 4: Commit**

```bash
git add core/designsystem core/overlay app
git commit -m "feat: polish materials, motion, and overlay input fallback"
```

---

### Task 16: 端到端验收、文档与发布构建

**Files:**
- Create: `README.md`、`CLAUDE.md`、`docs/verification.md`
- Modify: 修复验收中发现的问题

**Interfaces:**
- Consumes: 全部。

- [ ] **Step 1: 跑验收矩阵**

按 Spec §15：Pixel + 小米/红米（+ 一台 ColorOS/One UI 可选）；学习通普通页、微信、浏览器、相册、FLAG_SECURE 页面；用例：启动 → 识屏 → 首字 → 停止 → 追问 → 最小化/恢复 → 退出 → 历史 → 清空；断网、401、429、超时、旋转、输入法。把结果写入 `docs/verification.md`。

- [ ] **Step 2: 验证关键门槛**

- 连续 10 次截屏无任何悬浮层（逐张检查像素）。
- 答案窗可见 < 300ms（基准机型 10 次中位数）。
- 清空历史后 DB 为空且 `files/history/` 为空。
- 未配置 Key、拒绝权限、黑帧均有可执行出路。
- `adb logcat` 中无 Key、无截图内容。

- [ ] **Step 3: 写 README 与 CLAUDE.md**

README：项目用途、构建命令、模型配置、权限说明、隐私边界（不绕过 FLAG_SECURE）。CLAUDE.md：模块图、构建/测试命令、关键约束（单活跃流、截屏隐藏、Key 加密、动效规则）。

- [ ] **Step 4: 构建**

Run: `.\gradlew.bat :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: Commit**

```bash
git add README.md CLAUDE.md docs/verification.md
git commit -m "docs: add verification report and project docs"
```

---

## Execution & Review Gates

- 执行方式：Orca worker 逐任务实现（等价 subagent-driven）。每个 Task 使用 `--worktree new-child` 开子 worktree；只读评审用 `--worktree current`。
- 每个 Task 完成后必须有一个独立 reviewer worker 按 Spec 与 Review Focus 审查；发现 block 级问题先修再进入下一 Task。
- 任务依赖：T1 → {T2, T3, T5, T8} 可并行；T4 依赖 T3；T6 独立；T7 依赖 T3+T5；T9 依赖 T2+T8；T10 依赖 T6+T7+T9；T11 依赖 T3+T10；T12 依赖 T4+T5；T13 依赖 T7+T10；T14 依赖 T11+T12；T15 依赖 T10–T14；T16 最后。
- 每个里程碑结束跑一次 `superpowers:requesting-code-review` 式审查；最终跑 `superpowers:verification-before-completion`。
- 合并前由协调者检查：无 emoji、无灰色小字操作说明、无 Key/截图日志、截屏隐藏顺序正确。
