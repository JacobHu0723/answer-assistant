# 答案浮窗原生文字选中 — 设计

日期：2026-12-05
状态：已批准，已实现（2026-12-05）
替代：`2026-12-05-answer-panel-long-press-copy-design.md`（已回退，见「回退」一节）

## 目标

答案浮窗（`.panel`）里的文字支持**系统原生文字选中**：长按选中一个词，弹出系统浮动菜单
（复制 / 分享 / 全选 / 网页搜索 / 朗读），并出现可拖动的选区手柄调整范围。

这是用户在真实使用中提出的原话：「长按后正常选中文字，弹出系统菜单，可以选择选中范围、
复制、全选等」。

非目标：
- 不改历史详情页（`SessionDetailScreen`）的选中行为——它本来就在 Activity 里，原生选中可用。
- 不做自定义复制菜单、不做按块复制、不做自定义 Toast。
- 不改截图流程对悬浮层的隐藏/恢复语义。
- 不改 `FLAG_SECURE`、不做 root/Xposed、不隐藏系统录屏指示。

## 真机验证过的前提（N=1，机型 23013RK75C / Android 15）

全部在真机上跑过，不是推测：

| 假设 | 结论 | 证据 |
|---|---|---|
| 裸 `WindowManager.addView` 的浮窗能否原生选中 | **不能** | 去掉 `FLAG_NOT_FOCUSABLE` 且 `requestFocus()` 后 `window.hasWindowFocus()=true`，但 `getSelection()=""` |
| 原因是不是「缺窗口焦点」 | **不是** | 同上：有焦点仍选不中 |
| 换成 `Dialog` 承载（同为 `TYPE_APPLICATION_OVERLAY`） | **能** | 选中「第二」，系统菜单弹出 |
| 系统菜单是否依赖窗口焦点 | **不依赖** | 非聚焦 Dialog 里长按也弹出完整菜单 |
| 选区手柄是否依赖窗口焦点 | **依赖** | 非聚焦无手柄；聚焦出现两个蓝色手柄 |
| 能否在 ACTION_DOWN 时按需聚焦 | **能** | 在 `dispatchTouchEvent` 里、子 View 收到 DOWN 之前清 `FLAG_NOT_FOCUSABLE` → 选区 + 手柄 + 菜单全部正常 |
| 真实架构（Dialog + ComposeView + `AnswerWebView`）是否同样成立 | **是** | 选中、菜单、拖动面板后选区保持 |
| 在 `setOnTouchListener` 里翻转 flag 是否够 | **不够** | 能选中，但手柄不出现（时机晚于选区建立） |

结论：**必须把面板从 `addView` 改成 `Dialog` 承载**，且**在子 View 收到 ACTION_DOWN 之前
聚焦**。

## 为什么上一版方案被推翻

上一版（`2026-12-05-answer-panel-long-press-copy-design.md`）判定「原生选中不可行」，
理由是浮窗根 View 没有 DecorView，`startActionMode` 返回 null。这个判断对 `addView`
成立，但漏掉了 Dialog 这条路径——Dialog 会创建自己的 DecorView，于是 Chromium 的
floating ActionMode 有宿主可用。真机实测推翻了原结论。

## 方案

### 1. 面板窗口从 `addView` 改为 `Dialog`

`AnswerPanelWindow` 内部改用一个 `Dialog` 承载 Compose 内容（`PanelDialog`）：

- `PanelDialog(context)` 使用 `Theme.AnswerAssistant.PanelDialog`：`windowIsFloating=false`、
  全透明、`windowDimAmount=0`、无标题。
- `window.setType(TYPE_APPLICATION_OVERLAY)`，`setDimAmount(0f)`，`setBackgroundDrawableResource(transparent)`。
- `setCancelable(false)` + `setCanceledOnTouchOutside(false)`：返回键与外部点击都只走
  `PanelDialog.onBackPressed()` / `ACTION_OUTSIDE` 回调，不关闭面板。
- `FLAG_LAYOUT_IN_SCREEN` + `setDecorFitsSystemWindows(false)`：`window.attributes.x/y`
  仍是屏幕坐标，decor inset 不会把面板往下顶。
- 默认 `addFlags(FLAG_NOT_FOCUSABLE)`，与今天的行为一致：面板打开时不吃下层 App 的焦点。
- 尺寸/位置/拖拽通过 `dialog.window.attributes` 读写（`x` / `y` / `width` / `height`），
  替代 `WindowManager.updateViewLayout`。
- 停靠动画继续用 `view.translationX` / `alpha`（View 属性，与窗口承载方式无关）。
- 截图前隐藏继续用 `view.visibility = INVISIBLE` + `FLAG_NOT_TOUCHABLE`。
- `FLAG_WATCH_OUTSIDE_TOUCH` 只在窗口聚焦期间添加（见第 2 节），失焦时移除，避免面板
  常驻监听所有外部触摸。

`OverlayController`、`ControlPillWindow`、拖拽提示气泡**不动**——只有答案面板换承载。

### 2. 按需聚焦（用户已选）

面板默认不可聚焦。用户手指按到**答案正文区**时，在 `dispatchTouchEvent` 里、子 View 收到
`ACTION_DOWN` 之前清掉 `FLAG_NOT_FOCUSABLE` 并加 `FLAG_NOT_TOUCH_MODAL`；这样选区手柄与
菜单都正常。

聚焦的释放条件（最终清单，任一触发 `releaseFocus()`）：
- 面板外点击（`FLAG_NOT_TOUCH_MODAL` 让这次点击照常落到下层 App，我们同时收到
  `ACTION_OUTSIDE`）。
- 选区被清空（`selectionchange` 报告空选区，且本次手势见过选区）。
- 头部按下（`onHeaderDown()`，拖动面板前先放掉选区焦点）。
- `setHidden(true)`（截图前隐藏）。
- 停靠（`dockTo()`）。
- `reanchor()`（边缘箭头恢复）。
- 关闭（`dismiss()`）。
- 返回键第一次按下：只释放焦点，不关面板、不影响下层 App。

释放窗口焦点时必须同时让页面丢掉选区（宿主递增 `clearSelectionToken` → `clearSelection()`），
否则渲染层会一直以为「用户还在选中」，把流式输出无限期扣住。

不能只靠 `selectionchange` 的空选区事件来判断释放：触摸按下时会先产生一次空选区事件，
状态机用 `selectionSeen` 记录「本次手势是否见过非空选区」，没见过的空选区事件不释放焦点。
`reanchor()` 这类没有触摸落到页面的路径，系统不会自己丢选区，必须靠宿主的
`clearSelection()`——这条路径由 `reanchor_clears_the_page_selection` 测试钉住。

**只在答案正文区聚焦**，头部按钮、输入行、错误态按钮不触发。输入行本来就有自己的
`activateInputFocus()` 路径（IME），两套逻辑需合并成一个「窗口是否可聚焦」的状态。

### 3. 渲染层回归原生

- 删除 `longPressCopy` 参数、`LongPressCopyWebView`、`LongPressTracker`、
  `RenderBridge.copyBlockAt` / `recordPressAt` / `onCopyBlock`、`render.js` 的
  `pressAt` / `copyBlockAt` / toast、`index.html` 的 `#copy-toast` 及其样式。
- `AnswerWebView` 回到直接使用 `WebView(context)`。
- 保留 `onCopyCode`（代码块「复制」按钮）——那是页面内按钮，与选区无关。
- 页面需允许文字选中：已核实 `index.html` 的 `#content` 可选中，唯一的
  `user-select: none` 在 `.code-copy` 按钮上（代码块「复制」控件本身不该被选中），
  不改 CSS。

### 4. 与拖拽的关系

面板头部是拖拽区（`HEADER_DRAG_HEIGHT_DP`），正文是选中区。今天 `onDown` 会按 y 坐标
在「输入区」和「其他」之间切换焦点；改造后：
- 头部（y ≤ 头部高度）→ 拖拽，不聚焦。
- 正文（头部以下、输入行以上）→ 聚焦，交给 WebView 原生选中。
- 输入行 → 聚焦 + IME（走既有路径）。
- 错误态按钮行（重试 / 切换模型，位于正文与输入行之间）→ 不聚焦，按下只释放焦点。
  它的真实上沿由 `onErrorActionsTopChanged` 上报；输入行的真实上沿由
  `onComposerTopChanged` 上报，两者都比旧的 96dp 固定猜测准。
- 长按拖拽手柄（选区手柄）由系统处理，不经过 `OverlayDragInterceptor`。

拖拽过程中若已聚焦，需在拖拽开始时 `deactivateInputFocus()`，避免拖拽被系统当成选区手势。

流式输出与选区的共存：`appendChunk` 在选区存在时不再整页重绘（整页 `innerHTML` 重建会
销毁选区），改为把新文本追加进 `pendingWhileSelected`；`selectionchange` 报告空选区或宿主
调用 `clearSelection()` 时冲刷。`setMarkdown`（新问题、换会话）直接清空缓冲并照常渲染。

## 已知取舍

- **聚焦期间会短暂抢走下层 App 的窗口焦点**。用户选中完、点面板外或关面板后恢复。这是
  拿到选区手柄的代价，用户已确认接受。
- 长按选中后若答案仍在流式输出：已由「暂缓重绘 + 释放时冲刷」解决，选区期间新文本
  延后出现（见第 4 节）。
- 返回键第一次只释放焦点（面板还在、下层 App 不动），第二次才交给下层 App 正常返回。
- 空态/错误态正文不抢焦点：由 `panelHasSelectableAnswer` 守住。错误态的「重试 / 切换模型」
  按钮行是另一回事——它在正文下方、输入行上方，比旧的固定输入带更高，所以窗口按
  `onErrorActionsTopChanged` 上报的真实位置把它划成不聚焦区（`PanelTouchZone.HEADER`，
  按下只释放焦点），与第 2 节「错误态按钮不触发聚焦」一致。
- Dialog 承载后，`dumpsys window` 里面板的窗口名会变（不再是裸 `addView` 的 root view）。

## 验证要求

- 真机：长按选中 → 系统菜单出现 → 拖动范围 → 点「复制」→ 剪贴板内容正确。
- 真机：非聚焦时点面板外，点击落到下层 App。
- 真机：头部拖拽、停靠、边缘箭头恢复、截图前隐藏均不回归。
- 像素判据：1440×3200 @560dpi 截图上，面板顶边 420px（120dp）、左右边缘 42px（12dp），
  允许 ±2px；若被 decor inset 顶下去，检查 `setDecorFitsSystemWindows(false)` 与
  `FLAG_LAYOUT_IN_SCREEN` 是否生效。
- 全量 `./gradlew.bat test` 绿。

## 回退

`master` 已重置到 `e5af90e`（拖出屏幕修复），上一版的 8 个提交（`3efabec..fd96464`）
保存在分支 `backup/long-press-copy`。
