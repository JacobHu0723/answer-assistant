# 首页相册直连解答 设计

日期：2026-12-25
状态：已批准

## 意图与原因

首页「从相册导入」现在先进入独立的 `album` 路由页（`AlbumImportScreen`）：再点「选择图片」、预览、
点「开始解答」才解码并开始作答。多出来的预览页对用户没有决策价值，选完图就该直接解答。
本次删除该页，让首页按钮直达系统照片选择器，选图后立即走原有 `album` 作答流程。

## 目标

- 首页点「从相册导入」→ 直接打开系统照片选择器（`PickVisualMedia`，单选 `ImageOnly`）。
- 选图后立即解码并调用 `SessionManager.startCapture(bitmap, "album")`，会话创建后跳到详情页；
  返回键回到首页 tab。
- 取消选图留在首页，无状态变化。
- 删除 `album` 路由与 `AlbumImportScreen`（含页面专用字符串、test tag、测试）。
- 导入处理中：相册按钮禁用并显示「正在导入…」，同时禁用「开始识屏」，避免并发起流。
- 失败态在首页按钮下方行内显示（复用现有 `ErrorRow` 样式），带可执行操作：
  - 解码失败 / 图片过大 → 「重新选择」（重新打开选择器）
  - 提交失败 / 超时 → 「重试」（用上次选的图重新提交）
  - 未配置 API Key → 「去设置」（切到设置 tab）
- 再次导入、开始识屏、去设置或回到首页会清掉之前残留的行内错误；录屏错误异步出现时优先显示，
  并清掉相册错误。

## 非目标

- 不改 `AlbumImageDecoder`、`SessionManager` 的作答/保存流程。
- 不做多选、裁剪、预览。
- 不改相册会话的来源字段（仍为 `album`）、详情页与历史展示。
- 不改原型（原型本来没有相册页；按钮与静态布局不变）。

## 反目标

- 取消选图后出现错误或 loading 残留。
- 选图后停在首页没有反馈，或可以连点触发两路作答。
- 删掉页面后错误无处显示，或失败态没有可点按钮。
- 从详情页返回落到已删除的 album 路由。

## 方案取舍

- **A. 首页直接起 picker，`AlbumImportViewModel` 保留为无预览的导入状态机（选定）**
  picker launcher 与 `AlbumImportViewModel` 提到 `AppNavHost` 顶层（Activity 作用域），
  选图回调直接 `onImagePicked(uri)` 开始解码/提交；创建会话后由状态驱动导航。
  改动小，复用现有解码、单飞、超时、错误映射逻辑与测试。
- **B. 并入 `LaunchImportViewModel`**
  两个 VM 合并看似更少类，但 `LaunchImportViewModel` 是 Activity 级、事件在 `MainActivity`
  收集（没有 `navController`），且承担权限/录屏流程；混在一起会让导航与权限事件交叉，
  测试面变大。不采用。
- **C. 保留 album 路由但自动起 picker、去掉预览**
  仍然是一次无意义的页面跳转，返回栈里多一层，直接违背「删除该页」的目标。不采用。

错误展示方式：行内错误条（与首页权限/录屏错误一致，可带按钮）优于 Snackbar（无操作按钮、
会错过）与弹窗（打断流程）。

## 设计

### 1. `AlbumImportViewModel`（`app/.../ui/launch/AlbumImportViewModel.kt`）

去掉 `previewUri` 与 `AlbumEvent`（`OpenPicker` 不再需要，导航改为状态）：

```kotlin
enum class AlbumImportAction { Repick, RetrySubmit, OpenSettings }

enum class AlbumImportError(
    @StringRes val messageRes: Int,
    @StringRes val actionLabelRes: Int,
    val action: AlbumImportAction,
) {
    Decode(R.string.album_error_decode, R.string.album_action_repick, AlbumImportAction.Repick),
    TooLarge(R.string.album_error_oom, R.string.album_action_repick, AlbumImportAction.Repick),
    MissingConfig(R.string.album_error_config, R.string.album_action_open_settings, AlbumImportAction.OpenSettings),
    SubmitFailed(R.string.album_error_submit, R.string.launch_retry, AlbumImportAction.RetrySubmit),
}
```

- `isImporting: StateFlow<Boolean>`、`error: StateFlow<AlbumImportError?>`、
  `createdSessionId: StateFlow<String?>`。
- `onImagePicked(uri)`：若正在导入则忽略（单飞）；记录 `lastUri`，清旧错误，置 `isImporting`，
  解码（`ioDispatcher`）→ `startCapture(bitmap, "album")` → 等会话结果：
  - 成功 → `createdSessionId = id`
  - 配置缺失 → `MissingConfig`；失败/超时 → `SubmitFailed`
  - 解码 null → `Decode`；`OutOfMemoryError` → `TooLarge`
  结束（`finally`）置 `isImporting = false`。
- `retry()`：仅当当前错误是 `SubmitFailed` 且不在导入中时，用 `lastUri` 重新走提交。
- `clearError()`：清空错误（打开选择器、开始识屏、去设置前调用）。
- `onSessionNavigationHandled()`：导航后把 `createdSessionId` 置回 null。

### 2. 首页（`LaunchImportScreen.kt`）

新增参数：

```kotlin
albumError: AlbumImportError? = null,
isImporting: Boolean = false,
onAlbumErrorAction: (AlbumImportAction) -> Unit = {},
```

- 相册按钮：`text = if (isImporting) 正在导入… else 从相册导入`，`enabled = !isImporting`，
  加 `testTag(LAUNCH_IMPORT_TAG)`。
- 「开始识屏」在 `isImporting` 时禁用；识屏运行中的「退出识屏」保持可用。
- 导入进行中，错误行的操作按钮禁用（避免并发起另一路流程）。
- `ErrorRow` 改成通用三参（messageRes、actionLabelRes、onAction）；录屏错误用「重试」，
  相册错误用 `albumError.actionLabelRes`。两者同一位置显示（按钮下方），一次只显示一个
  （打开选择器/开始识屏会清掉另一方的错误）。
- 新字符串：`launch_importing`「正在导入…」、`album_action_repick`「重新选择」、
  `album_action_open_settings`「去设置」。删除页面专用字符串：`album_title`、`album_pick`、
  `album_change`、`album_submit`、`album_empty_hint`、`album_preview_description`。

### 3. 接线（`AppNavHost.kt`）

- 删除 `AppRoutes.ALBUM` 与 `composable(AppRoutes.ALBUM)` 分支。
- 在 `AppNavHost` 顶层取 `AlbumImportViewModel`（`hiltViewModel()`，Activity 作用域），
  `rememberLauncherForActivityResult(PickVisualMedia())`，回调 `uri?.let(vm::onImagePicked)`。
- `LaunchedEffect(createdSessionId)`：非空时先 `onSessionNavigationHandled()` 再
  `navController.navigate(AppRoutes.session(id))`。从详情返回直接回首页 tab，无 album 路由。
- 首页按钮 → 清错误后 `picker.launch(PickVisualMediaRequest(ImageOnly))`；选择器打开中或
  导入进行中不重复 launch（防连点）。
- 错误操作：`Repick` → 重新打开选择器；`RetrySubmit` → `vm.retry()`；`OpenSettings` →
  清错误并 `navigateToTab(SETTINGS)`。

### 4. 删除

- `app/src/main/java/.../ui/launch/AlbumImportScreen.kt` 移至回收站。

## 测试

1. `AlbumImportViewModelTest`（重写）：选图即解码并 `startCapture(bitmap, "album")`；成功发布
   `createdSessionId` 并可由 `onSessionNavigationHandled` 清掉；解码失败、OOM、缺 Key、提交失败
   分别映射到 `Decode`/`TooLarge`/`MissingConfig`/`SubmitFailed` 且不导航；导入中再次选图被忽略；
   `retry()` 仅在 `SubmitFailed` 时用原 URI 重试，成功后清错误；`clearError()`。
2. 首页 Compose 测试（`app/src/testDebug` Robolectric）：点相册按钮回调 `onImportAlbum`；
   `isImporting` 时按钮显示「正在导入…」且不可点、开始识屏不可点；相册错误显示文案与操作按钮，
   点击回调对应 `AlbumImportAction`。
3. 真机（`installDebug`，远程 adb `100.124.39.59:5555`）：
   - 首页点「从相册导入」→ 直接出现系统照片选择器（无中间页）；
   - 选一张题图 → 直接进入详情页并流式作答；返回键回到首页；
   - 取消选择器 → 留在首页无变化；
   - 清空/改坏 Key 后导入 → 首页行内出现「未配置 API Key…」+「去设置」→ 点进设置 tab；
   - 导入中（选大图）按钮显示「正在导入…」且开始识屏禁用；
   - 截图核对按钮与错误条布局。

## 验收

- 上述 1、2 全绿，`./gradlew.bat test` 全绿。
- 真机流程与截图核对通过。
- 代码里不再有 `AppRoutes.ALBUM`、`AlbumImportScreen` 与页面专用字符串引用。

## 留给实现者的判断

- 导航用状态（`createdSessionId`）而不是一次性事件：切到别的 tab 时事件会丢；状态在回到
  首页或顶层 `LaunchedEffect` 中仍能触发导航。
- 错误行的具体间距沿用现有 `ErrorRow`；不新增组件。
- `retry()` 复用上次的 picker URI：`PickVisualMedia` 的读权限在进程存活期间有效；解码失败
  不提供原地重试（错误动作是「重新选择」）。
