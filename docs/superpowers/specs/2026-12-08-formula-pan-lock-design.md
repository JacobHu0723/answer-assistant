# 可横滑公式的轴向锁定 — 设计

**日期：** 2026-12-08
**状态：** 待批准

## 意图

超宽 display math 可以横滑，但从公式上起手斜着划时，纵向分量会被滚动抢走，横滑被中断，
手感「卡手、不灵敏」。目标：**起手在可横滑公式上的手势，纵向一律不滚**，横滑跟手到底。

## 现状

- 公式块是 WebView 页面里 `overflow-x: auto` 的 `.katex-display`，可滚动时已带
  `is-scrollable`（`render.js:222` 的 `updateMathScrollState`）。
- 纵向滚动有两个来源：
  - 解答详情页：WebView 自身不滚（高度由内容决定），竖划交给外层 Compose
    `verticalScroll`（`SessionDetailScreen.kt:173`）。
  - 悬浮面板：竖划由 WebView 自己的页面滚动承担。
- 浏览器在手势起手时按方向分派，斜划有概率判给 Y 轴，横滑因此中断。

## 方案（用户选定：CSS pan-x）

```css
.katex-display.is-scrollable {
    touch-action: pan-x;
}
```

只在可横滑的块上生效；放得下的公式完全不受影响。

- 面板里：WebView 自己滚，`touch-action: pan-x` 直接禁掉该区域的纵向平移，横滑保留原生
  惯性、跟手与回弹。
- 详情页里：页面纵向由 Compose `verticalScroll` 承担，不在浏览器内。CSS 能否挡住 Compose
  的纵向滚动需要真机确认；**若挡不住**，本轮就只交付面板侧的修复，详情页另案设计——
  `requestDisallowInterceptTouchEvent` 看似是补丁，实际不可行：按下时没有同步的 DOM 命中测试，
  无法知道手指落在哪一块上，盲目禁止会把整张卡片的纵向滚动一起废掉。真机证明需要时，先
  在 brainstorming 里解决「按下时如何同步命中公式」这一前提，再写代码。

否决的方案：JS 轴向锁定（touchmove 判方向后 `preventDefault` + 手写 `scrollLeft`）——
行为定义更严格，但丢掉原生惯性，代码与真机测试都更重。

## 非目标

- 内联公式（`$…$`）超宽：本来就不横滑。
- 题目卡：`PreviewWebView` 丢弃触摸，永远不打 `is-scrollable`，无需处理。
- 不改 `overflow-x`、不改字号、不改渐隐逻辑。

## 验收

- 真机：详情页与面板里，从超宽公式上起手斜划（约 30°）→ 只有公式横滑，页面不动。
- 真机：从公式以外的地方竖划 → 页面正常滚动。
- 真机：放得下的公式上竖划 → 页面正常滚动。
- `./gradlew.bat test` 全绿。
