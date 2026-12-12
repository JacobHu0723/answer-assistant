# 详情页超宽公式横滑仲裁 设计

日期：2026-12-10
状态：待批准
前置：`2026-12-08-formula-pan-lock-design.md`（面板侧已交付，本轮只处理详情页）

## 意图与原因

详情页的纵向滚动由外层 Compose `Column.verticalScroll` 承担（`SessionDetailScreen.kt:173`），
WebView 高度随内容撑开、自身不滚。CSS `touch-action: pan-x` 只约束浏览器，管不到 Compose：
手指一压，事件先经过外层滚动容器，纵向位移超过 touch slop 就被接管，横滑随之中断。用户实测
「横滑的时候还是能上下滑动」，即此。

面板不需要同样处理：它没有外层 Compose 滚动，WebView 自己滚，`pan-x` 直接生效。

目标：在详情页里，从**可横滑的展示公式**上起手的明显横向拖动归公式，页面不动；其余手势维持
现状。横滑保持浏览器原生跟手与惯性。

## 目标

- 详情页：起点落在可横滑公式内、方向以横向为主的拖动 → 公式横滑，页面不滚。
- 详情页：起点在公式外，或方向以纵向为主 → 页面照常滚（用户已选定：竖直拖公式也滚页面）。
- 长按选中、复制代码、流式追加、重新生成等现有行为不变。
- 面板、题目卡行为不变。

## 非目标

- 不改 `touch-action`、`overflow`、渐隐遮罩等页面样式。
- 不引入 `requestDisallowInterceptTouchEvent`（方案 B，见下）。
- 不重写详情页滚动结构（方案 C）。
- 不实现 JS 自绘横向滚动。

## 反目标（做了就算失败）

- 正文区域出现「横向拖动什么都没发生」的死区。
- 竖直滚动变迟钝，或斜划在正文上不再滚页面。
- 长按选中被吞，或选择手柄拖不动。
- 流式过程中每个 chunk 都触发一次 Kotlin 状态更新造成掉帧。

## 现状与关键事实

- `AnswerWebView`（`core/render/.../AnswerWebView.kt`）：`Box(modifier) { AndroidView(fillMaxSize) }`；
  `interactive = false` 时用 `PreviewWebView` 丢弃触摸（题目卡）。
- 桥：`RenderBridge` 通过 `AnswerAndroid` JS 接口回传内容高度、跟随状态、选中状态
  （`RenderBridge.kt:204`）。
- 页面：`updateMathScrollState()`（`render.js:229`）每次渲染与两次 rAF 后测量每个
  `.katex-display`，`scrollWidth > clientWidth + 1` 时加 `is-scrollable`。`render()` 内同步调用一次
  （流式期间也如此），保证锁不在渲染窗口里失效。
- 坐标：该页面 CSS px 与 dp 等值（`SessionDetailScreen.kt:586` 的注释，内容高度直接当 dp 用）。
  Compose 指针位置是物理 px，比较前要乘 density。
- 详情页答案卡的 `AnswerWebView` 外层没有 padding（padding 在父 Column 上），WebView 原点与
  Compose 指针坐标系原点一致。

## 方案

**A. 矩形命中 + 在 WebView 里请求 interop 放行（选定）**
页面把每个 `is-scrollable` 公式的矩形推给 Kotlin；自定义 WebView 子类在 MOVE 里判定
「横向意图 + 起点命中矩形」，一旦成立就 `parent.requestDisallowInterceptTouchEvent(true)`。
`AndroidViewHolder` 覆写了该方法并把它转到 `PointerInteropFilter.disallowIntercept`：此后 MOVE
在 Initial pass 派发给 WebView 并由 interop consume，外层 `verticalScroll` 在 Main pass 看到
已消费的 change，不会起手。WebView 的原生触摸流照常。

**否决：Compose 侧 `pointerInput` consume**
设计初稿选过它，builder check 指出并用源码确认：`PointerInteropFilter.dispatchToView` 发现
change 已被祖先 consume 时会向嵌入式 View 发 `ACTION_CANCEL`，WebView 的横滑与选择手柄会被
截断，正好命中反目标。Compromise 的「只在 Main/Final pass consume」也不行：interop 的 Final
在 Compose 的 Main 之后读同一个 change。所以消费必须由 interop 自己做，方向只有一个——
从 View 侧请求 disallow。

**否决：子类 WebView 调 `requestDisallowInterceptTouchEvent` 依赖 ViewGroup 拦截**
设计初稿以为 Compose 的 `verticalScroll` 不是 ViewGroup、该调用无效。实际路径是
`AndroidViewHolder.requestDisallowInterceptTouchEvent` → `PointerInteropFilter.disallowIntercept`，
与 ViewGroup 拦截无关，因此可用；方案 A 采用的正是它。

**C. 详情页整页改成单一 WebView 滚动**
面板的 CSS 锁直接生效、行为一致，但要重写详情页布局，丢掉 Compose 卡片、复制/重新生成、
错误卡、吸底输入框，真机回归面与收益不成比例。仅在 A 的真机验证失败时重新评估。

**D. JS 轴向锁定 / 自绘横向滚动**
上一轮已否决：丢原生惯性，代码与测试都更重。

## 设计

### 1. 页面矩形上报（`render.js`）

在 `updateMathScrollState()` 末尾调用 `reportScrollableRects()`：

- 遍历 `content.querySelectorAll('.katex-display.is-scrollable')`，取 `getBoundingClientRect()`，
  按 `[left, top, right, bottom]` 组成数组，单位为 CSS px。
- 序列化为 JSON 后与上次上报的字符串比较，相同则不报（流式期间矩形不变时避免每 100ms 一次
  跨线程回调）。
- 通过 `window.AnswerAndroid.onScrollableRects(json)` 上报；接口不存在时静默跳过（与
  `onContentHeight` 同样的 best-effort 写法）。
- 另加 `window.AnswerRender.scrollableRects()` 返回当前数组，供设备测试直接读取。

矩形是视口坐标。详情页 WebView 不滚动，视口原点即 WebView 原点，无需叠加滚动偏移；这条前提
写进注释，将来若有自滚 WebView 复用本开关需先改这里。

### 2. 桥（`RenderBridge.kt`）

新增可选回调：

```kotlin
class RenderBridge(
    private val webView: WebView,
    onContentHeight: ((Int) -> Unit)? = null,
    onFollowState: ((Boolean) -> Unit)? = null,
    onCopyCode: ((String) -> Unit)? = null,
    onSelectionChanged: ((Boolean) -> Unit)? = null,
    onScrollableRects: ((List<Rect>) -> Unit)? = null,
)
```

`PageBridge` 增加 `@JavascriptInterface fun onScrollableRects(json: String)`：解析 JSON，构造
`android.graphics.Rect` 列表（CSS px 值先原样保留），post 到主线程后回调，`released` 后丢弃。
解析失败当作空列表，不抛。`addJavascriptInterface` 的注册条件加上这个回调非空。

### 3. 仲裁组件（`AnswerWebView.kt`）

新增参数：

```kotlin
/**
 * True only on the history detail page: a horizontal drag that starts inside a horizontally
 * scrollable formula belongs to the formula, so the host's vertical scroll must not take it.
 * The page reports those formula rects through [RenderBridge].
 */
panArbitration: Boolean = false,
```

- 内部 `var scrollableRects by remember { mutableStateOf(emptyList<Rect>()) }`，回调里把 CSS px
  乘 `LocalDensity.current.density` 转成 px 后保存（矩形是 WebView 视口坐标，与 `MotionEvent`
  的 view-local 坐标同源）。
- `factory` 里 `interactive && panArbitration` 时创建 `FormulaPanWebView(context)`，其余情况
  维持现状（`WebView` / `PreviewWebView`）。矩形提供者与 WebView 实例通过 `holder` 关联，
  `update` 里把最新的 rects 回调交给它。

```kotlin
private class FormulaPanWebView(context: Context) : WebView(context) {
    var scrollableRects: () -> List<Rect> = { emptyList() }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var claimed = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                claimed = false
            }
            MotionEvent.ACTION_MOVE -> if (!claimed &&
                claimsHorizontalPan(downX, downY, ev.x, ev.y, scrollableRects(), touchSlop)
            ) {
                claimed = true
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (claimed) {
                claimed = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}
```

纯函数（同文件，`internal`，供 JVM 测试）：

```kotlin
internal fun claimsHorizontalPan(
    downX: Float,
    downY: Float,
    x: Float,
    y: Float,
    rects: List<Rect>,
    touchSlop: Int,
): Boolean {
    val dx = abs(x - downX)
    val dy = abs(y - downY)
    return dx > touchSlop && dx > dy && rects.any { it.contains(downX.toInt(), downY.toInt()) }
}
```

**为什么在 MOVE 而不是 DOWN 请求放行**：用户选定「公式上竖直拖 → 滚页面」。DOWN 就 disallow
会把整个手势锁死，与面板一样挡阅读。横向为主的手势里 `dx` 先过 slop（<45° 时 `dy` 必小于
slop），外层滚动尚未起手，此时 disallow 来得及。

**残余风险（写进验收）**：极快的斜划可能在单个事件里 `dx`、`dy` 同时越过 slop，外层会在那一
个事件里滚一下，随后被下一事件的 disallow 停住。角度越接近 45° 越明显。真机验收时专门试一次
快速 30° 甩动。

### 4. 接线

`SessionDetailScreen.kt` 的 `AnswerSection` 里 `AnswerWebView(...)` 加 `panArbitration = true`。
题目卡、面板、悬浮窗一律不传（默认 false）。

### 5. 时序与边界

- 流式：每次 `render()` 同步测量并上报矩形；认领判定发生在手势的第二个到第三个事件，矩形
  此时已是当前 DOM 的。
- 手势中途重渲染导致矩形变化：认领后不再重判，本次手势按认领时的结论走完。
- 长按选中：没有位移就不会认领；选中后拖动时若被认领，只影响外层 Compose 滚动，WebView 的
  选择逻辑照常。
- 单指：第二根手指不参与认领；`ACTION_CANCEL` 与 `ACTION_UP` 都会释放 disallow。
- 页面自己的横滑仍由 Chrome 按手势方向判定；若 Chrome 判为纵向，本次手势什么都不滚——与面板
  的表现一致，不属本设计能改变的范围。

## 测试

1. **JVM 纯函数**（`:core:render` `src/test`）：`claimsHorizontalPan` 的六个用例——矩形内明显
   横向 → true；矩形内 30° 斜向（dx>dy）→ true；矩形内竖直 → false；矩形外横向 → false；
   未过 slop → false；边界点（矩形右下角外侧）→ false。
2. **Robolectric Compose**（`:core:render` `src/testDebug`）：`Column(verticalScroll(scrollState))`
   里放一个真实 `AndroidView`，其内嵌 View 在横向过 slop 时调
   `parent.requestDisallowInterceptTouchEvent(true)`：
   - 矩形内 30° 斜拖 → `scrollState.value` 保持 0（证明 interop 路径挡住了外层）；
   - 矩形外 30° 斜拖 → 页面滚动（证明没有死区）；
   - 矩形内竖直拖 → 页面滚动（用户选定行为）。
   若 Robolectric 无法把 MotionEvent 经 interop 派发给内嵌 View，这条整体移到 `androidTest`
   并在台账记录裁决。
3. **设备**（`RenderMathDeviceTest` 扩展或新类）：`window.AnswerRender.scrollableRects()` 对超宽
   公式返回恰好一个矩形且覆盖该元素；放得下的公式返回空；题目卡（`data-question`）返回空。
4. **真机人工**：详情页 30° 斜划起手在超宽公式上 → 公式横滑、页面不动；同划法起手在正文 →
   页面滚；公式上竖直拖 → 页面滚；快速 30° 甩动最多只有起始一帧的位移；长按选中仍可用；
   面板行为与上一轮一致。`input swipe` 无法驱动元素级横滑（上一轮台账已记录），横滑本身的
   跟手与惯性以手指验收。

## 验收

- 上述 1–3 全绿；`./gradlew.bat test` 全绿。
- 真机人工四项通过，`installDebug` 后截图留证。
- 面板与题目卡无行为变化（同一提交里跑一遍 `:core:render:connectedDebugAndroidTest` 全类）。
- 若 Task 1 的 Robolectric 机制用例或真机验收证明 interop disallow 无效，本设计作废，回到
  方案 C 重新评估，不硬修。

## 留给实现者的判断

- 上报去重放在 JS 侧（字符串比较）即可，Kotlin 侧不必再比。
- 矩形是否包含公式自身 2px 的纵向 padding：包含，与 `getBoundingClientRect` 一致。
- `FormulaPanWebView` 可以继续用 `interactive = false` 的 `PreviewWebView` 之外的默认配置，
  不要另开 WebView 设置分支。
