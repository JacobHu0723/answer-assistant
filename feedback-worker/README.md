# 识题助手匿名反馈

应用内的「设置 → 关于 → 问题反馈」会把用户确认的反馈发送到 Cloudflare Worker。仓库固定为 [JacobHu0723/answer-assistant](https://github.com/JacobHu0723/answer-assistant/issues)，客户端无法指定其他仓库或切换 GitHub 身份。

## 手机入口

- 主入口为 `https://answer-assistant-feedback.pages.dev`。Pages 在正式域名提供 `GET /challenge`，通过 [Service binding](https://developers.cloudflare.com/pages/functions/bindings/#service-bindings) 转发 `GET /health`、`GET /image/<UUID>.jpg` 和 `POST /feedback`。预览地址不接收请求。Pages 只使用公开 sitekey。
- 旧入口 `https://answer-assistant-feedback.jacobhu0723.workers.dev` 保留已有图片，作为提交的备用入口。仅在主入口尚未发送正文且未收到 HTTP 结果时切换，避免重复发帖。两个入口共享同一套验证、限流、去重和图片存储。未接入 Turnstile 的测试版需先更新。
- 设备信息仅包含界面列出的应用版本、Android 版本和机型。应用没有持久化诊断日志，反馈不读取系统 Logcat、答题记录或模型配置。

## Turnstile

- 使用 [Managed 模式和 interaction-only 显示策略](https://developers.cloudflare.com/turnstile/get-started/client-side-rendering/widget-configurations/)。只允许 `answer-assistant-feedback.pages.dev`，公开 sitekey 放在 Pages，密钥只放在 Worker Secret `TURNSTILE_SECRET`。
- 用户同意公开且草稿有效后，Android WebView 可以提前验证。仅通过限定源的消息端口传递草稿随机 UUID、界面主题和尺寸。只有点击提交后才会发送反馈。撤销同意、编辑草稿或使用凭证后立即作废，本机最长复用等待时间为 240 秒。
- 每次提交带上 `CF-Turnstile-Response` 请求头。Worker 通过 [Siteverify](https://developers.cloudflare.com/turnstile/get-started/server-side-validation/) 检查成功状态、主机名、`action=feedback` 和与本次 UUID 一致的 `cdata`，通过后才占用全局提交配额、写入图片或访问 GitHub。失败时返回 `403`，验证服务不可用时返回 `503`。重试需要新凭证。
- Turnstile 降低自动滥用风险，无法保证请求来自原版 APK。保留 IP 限流、全局配额和内容检查。不要记录凭证或反馈正文。

## 数据流

1. Android 在本机处理选中的一张图片，缩小至长边最多 1600 像素，转为 sRGB 并去除元数据。独立的 OkHttp 客户端不携带模型 Key、会话或 Cookie，也不跟随重定向。
2. `POST /feedback` 使用 multipart，字段为随机 UUID v4 `id`、`kind`（`bug`、`idea`、`other`）、`text`（1 至 2000 字符）和 `public=yes`。可选字段为 `device` 和一个最多 1,000,000 字节的基线 JPEG `image`。整个请求上限为 1,024,000 字节。
3. Worker 检查类型、大小、公开确认和常见凭据格式。GitHub App 仅安装到目标仓库，权限为 Issues 读写和默认 Metadata 只读。它使用 Cloudflare Secret `GITHUB_PRIVATE_KEY` 获取短时安装令牌。App ID、KV namespace ID 和 Worker 域名可以公开，私钥与令牌绝不能写入仓库或 APK。
4. [GitHub 创建 Issue 的 REST 接口](https://docs.github.com/en/rest/issues/issues#create-an-issue)接收正文，未提供文件字段。图片写入独立的 Cloudflare KV，经 `GET /image/<随机 UUID>.jpg` 展示在正文中。链接公开，原图 90 天后自动过期，Issue 文字、第三方副本和缓存可能保留更久。如图片已写入而发帖失败，该图片也会按时到期。
5. 成功返回 `201` 和 `{"number":123}`。本机历史仅保存最近 100 条的编号、类型和时间。查看进度时直接打开对应的公开 Issue。提交者不需要 GitHub 账号。Cloudflare 处理来源 IP 用于限流，公开文字或图片仍可能暴露身份。

## 配额与重试

- IP 限流为每分钟提交 3 次、读图 90 次。全局通过 SQLite Durable Object 管理滚动配额，每分钟 4 次、24 小时 40 次、24 小时最多写入 8 MB 图片。连续 90 天按上限写入约占 720 MB，不含存储开销。Pages Functions 和 Worker [共用免费请求额度](https://developers.cloudflare.com/pages/functions/pricing/#free-plan)，达到限制后拒绝请求。
- Durable Object 只保存随机请求 ID、时间、字节数和返回编号。每次提交时排除已超过 24 小时的记录。相同 ID 成功后重试返回 `200` 和同一编号。请求仍在处理中或 GitHub 发帖结果不明时返回 `409`，避免短时间重复发帖。确认未发帖的失败允许重试，失败尝试也计入限流。
- `400` 表示内容未通过验证，`413` 表示长度不符合要求，`415` 表示类型不支持，`429` 表示配额不足。`502` 和 `503` 表示服务异常或未配置。不要在服务日志中记录用户请求、私钥或 GitHub 令牌。
- `GET /health` 仅检查 Worker 是否配置了 Secret。GitHub 安装状态及图片链路需单独验证。公开测试 Issue 会产生真实通知，请勿在自动测试中调用线上发帖接口。

## 本地验证

在仓库根目录运行，使用 Node.js 24 和项目现有的 Android 构建环境。

```powershell
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
node --test feedback-worker/test/feedback.test.mjs
$env:FEEDBACK_TEST_PREVIEWS = "1"
./gradlew.bat :app:testDebugUnitTest --tests "*ui.feedback.*" --rerun-tasks
```

开启预览时，Robolectric 会把合成图片的 multipart 样本与界面预览输出到 `app/build/feedback-test/`。如果已安装 Miniflare 5，可执行下列跨运行时测试。也可让 `FEEDBACK_MINIFLARE` 指向本机 Wrangler 所带的 `node_modules/miniflare` 目录。此测试通过 workerd 验证真实的 Android 请求、图片读取和重复提交，Siteverify 和 GitHub 调用均由本地模拟处理。

```powershell
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
node feedback-worker/test/android-integration.mjs
```

## 运维

现有 Worker 使用 `feedback-worker/wrangler.jsonc` 中的绑定。修改部署前先核对 Wrangler 账号、Worker 名称和 KV namespace。迁移到其他仓库时要一并更新 Worker 的 GitHub App ID、仓库名、域名和 Android 客户端的提交与查看链接。

- 在仓库根目录运行 `npx wrangler@4.177.0 deploy --config feedback-worker/wrangler.jsonc --keep-vars` 更新 Worker。
- 在 `feedback-worker/pages` 目录运行 `npx wrangler@4.177.0 pages deploy public --project-name answer-assistant-feedback --branch main` 更新入口。只发布 `public` 内的 Pages Function，不要上传项目根目录。部署后在手机网络检查正式域名的 `/health` 及旧图片链接。
- 轮换私钥使用 Wrangler 的 `secret put GITHUB_PRIVATE_KEY` 和同一份配置。通过标准输入传入，避免暴露到命令参数或日志。
- [KV 写入和过期选项](https://developers.cloudflare.com/kv/api/write-key-value-pairs/)中 `expirationTtl` 以秒计。此项目设置为 7,776,000 秒。
- Worker 对 GitHub 使用 [手动重定向模式](https://developers.cloudflare.com/workers/runtime-apis/request/#redirect-handling)，拒绝 3xx，不会把鉴权头发给跳转目标。
