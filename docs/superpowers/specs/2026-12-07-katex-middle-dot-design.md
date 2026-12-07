# KaTeX 中点渲染修复设计

## 意图

解答详情页的题目卡把 `$C_e=0.127\text{V·min/r}$` 渲染成 `0.127V\cdotpmin/r`，其中 `\cdotp` 为红色错误态。用户看到的是乱码而不是单位。

## 根因（已在浏览器里用项目自带资产复现）

KaTeX 0.16.11 的 `katex.min.js` 里有一条宏定义 `Br("\xb7","\\cdotp")`：字面中点 `·`（U+00B7）被注册为展开成 `\cdotp` 的宏。

- 数学模式下 `\cdotp` 有定义，正常渲染 `⋅`。
- 落在 `\text{…}` 内时，展开发生在 text 模式，`\cdotp` 在 text 模式未定义，KaTeX 以错误态把源码 `\cdotp` 原样染红输出，后接的 `min/r` 紧贴其后。

模型输出是合法 LaTeX；DB 里存的是字面 U+00B7。系统提示词要求单位写进 `\text{}`，所以只要模型写 `V·min/r` 就会复现。DB 现有 3 处（题目 1 处、答案正文 2 处）。复制全部走 Markdown 源文，不受影响。

## 目标 / 非目标

- 目标：数学区域内的 U+00B7 渲染成 `⋅`，无红字、无源码泄漏；对已存历史同样生效。
- 非目标：不改系统提示词；不改历史数据；不动 KaTeX 资产；不处理 U+00B7 之外的字符（已探测 ×、°、μ、α、Ω、≤、→ 等在 `\text{}` 内均正常）。

## 方案

在渲染页的 JS 管线里做源码级归一化：数学区域内的 U+00B7 替换为 U+22C5（`⋅`，KaTeX 无宏、text 与 math 模式均正常渲染）。

被否决的替代方案：

- 改 KaTeX 资产里的宏表：动 275KB 压缩包，升级即被覆盖。
- 改提示词：管不住模型，且修不到历史记录。
- 渲染后改 DOM 里的红字节点：比源码层替换脆弱。

## 设计

- `core/render/src/main/assets/render/math.js` 新增
  `AnswerMath.normalizeMathBody(body: string): string` —— 把 U+00B7 替换为 U+22C5，仅作用于传入的公式体。
- `render.js` 两处接线：
  - `renderDisplayMath`：`katex.renderToString` 之前对 `$$…$$` 的体做归一化。
  - `extractDisplayMath`：在 `escapeInlineMath` 之后对 `$…$` 对做归一化（此时代码段已 stash，代码里的 `·` 不会被误伤）。
- 正文（数学区域之外）的 `·` 保持不变。

## 验收

- `RenderMathDeviceTest` 新增两条用例：题目卡原句与答案正文原句渲染后无红色错误节点、无 `\cdotp` 字样、可见文本含 `⋅`。
- 先写测试并看它红，再实现。
- `./gradlew.bat test` 全量绿；`installDebug` 后打开解答详情页截图核对这两句公式。
