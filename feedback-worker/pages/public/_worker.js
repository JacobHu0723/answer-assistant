// Only the public sitekey belongs here. The secret stays in the receiving Worker.
function challenge() {
  const nonce = crypto.randomUUID()
  return new Response(`<!doctype html>
<html lang="zh-CN"><head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>安全验证</title>
<style nonce="${nonce}">html,body{margin:0;background:transparent}#verification{display:flex;justify-content:center}</style>
<script nonce="${nonce}" src="https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit" defer></script>
</head><body><div id="verification"></div>
<script nonce="${nonce}">
// The app hands the top page a private port. No native object is exposed to frames.
window.addEventListener("message", function init(event) {
  if (event.source || event.ports.length !== 1 || typeof event.data !== "string") return;
  const [id,theme,size] = event.data.split(":");
  if (!/^[a-f0-9-]{36}$/.test(id)) return;
  window.removeEventListener("message", init);
  const port = event.ports[0];
  function failed() { port.postMessage("failed"); return true; }
  try {
    turnstile.render("#verification", {
      sitekey: "0x4AAAAAAHJfVp1kUHYWgcpQ",
      appearance: "interaction-only", action: "feedback", cData: id,
      theme: theme === "dark" ? "dark" : "light", size: size === "compact" ? "compact" : "normal",
      language: "zh-cn", retry: "never", "refresh-expired": "never",
      "before-interactive-callback": () => port.postMessage("interactive"),
      "error-callback": failed, "timeout-callback": failed, "expired-callback": failed,
      "unsupported-callback": failed, callback: proof => port.postMessage("verified:" + proof)
    });
  } catch (_) { failed(); }
});
</script></body></html>`, {headers:{
    "Content-Type":"text/html; charset=utf-8", "Cache-Control":"no-store",
    "Content-Security-Policy": `default-src 'none'; script-src 'nonce-${nonce}' https://challenges.cloudflare.com; frame-src https://challenges.cloudflare.com; style-src 'nonce-${nonce}'; connect-src https://challenges.cloudflare.com; frame-ancestors 'none'; base-uri 'none'; form-action 'none'`,
    "Referrer-Policy":"strict-origin", "X-Content-Type-Options":"nosniff",
    "X-Robots-Tag":"noindex, noarchive"
  }})
}

// Forward submissions through an account-local service binding only.
// Preview deployments must never be able to create a real issue.
export default {
  fetch(request, env) {
    const url = new URL(request.url)
    if (url.origin !== "https://answer-assistant-feedback.pages.dev" || url.search) {
      return new Response(null, {status: 404})
    }
    if (request.method === "GET" && url.pathname === "/challenge") return challenge()
    const read = request.method === "GET" &&
      (url.pathname === "/health" || /^\/image\/[a-f0-9-]{36}\.jpg$/.test(url.pathname))
    const submit = request.method === "POST" && url.pathname === "/feedback"
    if (!(read || submit)) {
      return new Response(null, {status: 404})
    }
    return env.FEEDBACK.fetch(request)
  }
}
