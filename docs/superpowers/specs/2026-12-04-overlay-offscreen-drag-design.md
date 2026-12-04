# 悬浮窗拖出屏幕 — 设计

- 日期：2026-12-04
- 状态：已批准（用户：「一起修，试一下效果」）
- 关联：`docs/superpowers/specs/2026-12-01-screen-answer-assistant-design.md` §8.1 / §8.2

## 意图

原型与交付文档（`design/ui-handoff.md` 第 75、77、85、86 条）要求：答案浮窗与控制胶囊可被拖出屏幕边缘
（左右最多露出 64dp，向下同理），松手越过边缘或快速甩动即滑出并缩成边缘箭头，否则回弹到距四边 14dp。

现状：几何与吸附逻辑都已实现（`OverlayGeometry.clampDragX/clampDragY`、`dockSideAfterDrag`、
`dockTo`、`EdgeArrowWindow`），但真机上窗口拖不出屏幕。

## 根因

`TYPE_APPLICATION_OVERLAY` 窗口没有 `FLAG_LAYOUT_NO_LIMITS` 时，WindowManager 会把窗口 frame
夹回显示区域（AOSP `WindowLayout.computeFrames`：`fitToDisplay = !inMultiWindowMode ||
((attrs.type != TYPE_BASE_APPLICATION) && !noLimits)`，随后 `Gravity.applyDisplay` 平移窗口）。
因此 `layoutParams.x` 已经在往负数跑，画面却停在屏幕边缘。既有真机测试只断言
`layoutParams.x/y`，从未读过真实 frame，所以没发现。

## 目标

1. 拖动过程中，答案浮窗与胶囊的真实 frame 可以移出屏幕（左右/向下，按原型 64dp 露出）。
2. 松手后仍按现有规则：越界/甩动 → 收起为边缘箭头；否则回弹到 14dp 内边距。
3. 停稳后窗口不留 `FLAG_LAYOUT_NO_LIMITS`，避免它影响输入框聚焦时的 `SOFT_INPUT_ADJUST_RESIZE`。

## 非目标

- 不改动收起动画：仍用 `translationX` 滑出（超出 surface 会被裁切，观感是淡出）。属独立差异，另议。
- 不改边缘箭头窗口的几何。
- 不改吸附阈值、速度阈值、露出宽度。

## 方案

选定的做法（其余方案见下）：

- 拖动开始（`onDragStart`）时给窗口 flags 置 `FLAG_LAYOUT_NO_LIMITS`；
- 松手落定后清除：收起路径在 `dockTo` 把窗口移到屏幕内矩形之后再清，回弹路径在动画结束后清；
- 窗口移除 / 隐藏恢复时保证标志位回到初始状态。

纯函数 `OverlayWindowFlags.withNoLimits(flags, enabled)` 承载位运算，JVM 单测。

**考虑过的其他方案**

1. 常驻 `NO_LIMITS`：最简单，但窗口忽略系统 inset，输入法 `ADJUST_RESIZE` 可能失效，而输入框是核心路径。弃。
2. 用 `translationX/Y` 代替 `layoutParams.x/y` 移动窗口：surface 尺寸不变，位移超出 surface 即被裁切，只会看到部分内容消失而不是窗口移动。弃。
3. 拖动期间把窗口改成全屏容器、内容用 translation 摆放：改动面大，且会改变触摸命中区域。弃。

## 验收

- JVM：`OverlayWindowFlags` 单测 + 既有 `./gradlew.bat test` 全绿。
- 真机（`100.124.39.59:5555`）：仪器测试断言拖动后 `getLocationOnScreen().x < 0`（修复前为 0），
  松手后回到屏幕内且标志位已清除；`installDebug` 后截图核对视觉。
