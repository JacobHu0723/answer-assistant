# 悬浮窗拖出屏幕 — 实施计划

**Spec:** `docs/superpowers/specs/2026-12-04-overlay-offscreen-drag-design.md`

## Task 1 — 窗口标志位工具（TDD）

- [x] 新建 `core/overlay/.../OverlayWindowFlags.kt`：`withNoLimits(flags, enabled)` 纯函数。
- [x] 先写 `OverlayWindowFlagsTest`（置位、清除、保留其他 flag、幂等），跑测试看红。
- [x] 实现到绿。

## Task 2 — 答案浮窗

- [x] `moveBy` 更新位置时带上 `FLAG_LAYOUT_NO_LIMITS`。
- [x] `dockTo` 移到停靠矩形前清除；`animateTo` 动画结束后清除；`reanchor` 清除。
- [x] 新增 `@VisibleForTesting hasNoLimitsFlag`。

## Task 3 — 控制胶囊

- [x] 同上三处：`moveBy`、`dockTo`、`animateTo`，加 `reanchor` 清除。

## Task 4 — 真机测试

- [x] `OverlayWindowDeviceTest` 新增：拖动后 `contentX < 0`（修复前为 0），松手后回到屏幕内且标志位已清除；胶囊同理。
- [x] 临时禁用 `withNoLimits` 复跑，两条用例均以 `contentX=0` 变红，证明用例有效。

## Task 5 — 验证

- [x] `./gradlew.bat test` 全绿（BUILD SUCCESSFUL，567 tasks）。
- [x] `:app:installDebug` 装机；overlay 仪器测试 14 条全绿（`am instrument` 直跑，绕过 UTP 安装失败）。
- [x] 真机手动拖动 + 截图核对：胶囊与浮窗都能拖出左边缘，松手停靠只剩边缘箭头。

## Task 6 — 自查发现的两处缺陷

- [x] 多指：`ACTION_POINTER_DOWN` 原先只清状态不通知宿主，第二根手指会把窗口冻在屏幕外。
      改为先 `onDragEnd(最后位置, velocityX)` 再清状态。JVM 单测
      `a_second_finger_during_a_drag_ends_it_instead_of_freezing_the_window`，先红后绿。
- [x] 回弹动画中途再次抓住：动画继续写位置，结束时又把 `NO_LIMITS` 清掉，拖动被夹回屏幕。
      `moveBy` 开头取消在途动画。真机用例
      `panel_grabbed_during_its_rebound_keeps_following_the_finger` /
      `pill_grabbed_during_its_rebound_keeps_following_the_finger`；
      临时去掉 `cancel()` 复跑，两条以 `contentX=49` 变红，恢复后全绿（16 条）。
