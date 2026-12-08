# 渲染遗留问题修复 — 设计

**日期：** 2026-12-07
**状态：** 待批准

## 意图

收掉中点修复与更早两次评审留下的六条 Minor。其中只有超宽公式裁切是可见缺陷，
其余是测试可信度与输入边界问题。目标是让渲染页在真机上不出现「被截断但看不出能滑」
的公式，并让仪器测试的失败信息、断言选择器与边界用例可信。

## 范围

1. **超宽 display math**：`overflow-x: auto` 已存在，但 Android WebView 的滚动条是覆盖式、
   静止时不显示，公式看起来被卡片边缘切掉（像素测量：墨迹止于 x=1306，卡片内容区止于
   x≈1302）。保留横向滚动，给可滚动的块加右侧渐隐，滚到末尾时移除。
2. **跟随按钮淡出期可点**：`FollowButton` 在 160ms 退场动画期间仍接收点击；原型是
   `pointer-events: none`。
3. **`\\*` 反斜杠计数**：`escapeInlineMath` 只看 `*` 前一个字符是不是 `\`。源码
   `$a\\*b$` 里 `*` 前有两个反斜杠，markdown-it 会先吃掉 `\\` 再让 `*` 开强调，当前代码
   误判为已转义而放过。
4. **测试选择器**：`red` 统计硬编码 KaTeX 默认错误色 `#cc0000`。
5. **测试断言信息**：若干 `assertEquals(1, report.katex)` 没有失败信息。
6. **缺两条用例**：display math 内的 `*`；未闭合的 `$`。

非目标：内联公式超宽（一行内的 `$…$` 无法折行也无法整块缩放，另案）；公式拆分换行；
`design/ui-prototype.html`（原型只画短公式 `.math`，没有超宽行为，无需同步）。

## 方案

### 1. 超宽公式：横滑 + 右侧渐隐（用户选定）

不改 `overflow-x: auto`，也不改字号。渲染后与字体就绪时，对每个 `.katex-display`
判断 `scrollWidth > clientWidth + 1`：

- 可滚动 → 加 `is-scrollable`；
- 已滚到末尾（`scrollLeft + clientWidth >= scrollWidth - 1`）→ 加 `is-scrolled-end`。

CSS 用遮罩而非覆盖层，避免在滚动容器里定位绝对元素：

```css
.katex-display.is-scrollable {
    -webkit-mask-image: linear-gradient(to right, #000 calc(100% - 28px), transparent);
    mask-image: linear-gradient(to right, #000 calc(100% - 28px), transparent);
}
.katex-display.is-scrollable.is-scrolled-end {
    -webkit-mask-image: none;
    mask-image: none;
}
```

用 `scroll` 事件的捕获阶段挂在 `#content` 上统一处理（scroll 不冒泡），每次渲染的
双 rAF 回调里重算一次（流式重渲染会重建块）。渐隐不改变布局，不影响已上报的内容高度。

否决的方案：缩放字号（用户选择保留原字号；极宽公式会缩到不可读）；拆分公式（需解析
LaTeX，改变语义与排版）。

### 2. 跟随按钮

`.clickable(enabled = visible, …)`。退场动画期间节点仍在组合树里，但不再有可用点击；
`clickable(enabled = false)` 会带 `Disabled` 语义，测试据此断言。

### 3. 反斜杠计数

把「前一个字符是 `\`」换成「前导反斜杠个数为奇数」：`\*` 已转义保持不动，`\\*` 未转义，
补一个反斜杠得到 `\\\*`，markdown-it 解出 `\` + `*` 两个字面量。

### 4. 测试选择器

`red` 改为 `document.querySelectorAll('.katex-error, mstyle[mathcolor]').length`：
KaTeX 的解析错误走 `.katex-error`，文本模式下的未定义命令走 `mstyle[mathcolor]`，
两者都表示「有片段被染成错误色」，不再写死色值。

### 5–6. 断言信息与新用例

所有无信息的 `assertEquals` 补一句话；新增：

- `display_math_keeps_its_asterisk`：`$$a*b$$` → 1 个 KaTeX、0 个 `<em>`。
- `an_unclosed_inline_dollar_keeps_the_emphasis`：`成本 $5 和 *重点*` → 0 个 KaTeX、
  1 个 `<em>`、`$5` 原样可见。

## 验收

- 仪器测试：新用例先红后绿；`RenderMathDeviceTest`、`AnswerWebViewTest`、
  `FollowButtonTest` 全绿。
- 全量 `./gradlew.bat test` 绿。
- 真机：解答详情里 `U_{d0} = …` 那条公式右缘出现渐隐；手指横滑能看到末尾且渐隐消失；
  截图与像素测量记入台账。
- 跟随按钮：单测证明淡出期 `Disabled`；真机滚动离开底部再回到底部时按钮行为不变。
