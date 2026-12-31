import { createIssue, GitHubError, installationToken } from "./github.mjs"

const origin = "https://answer-assistant-feedback.pages.dev"
const legacyOrigin = "https://answer-assistant-feedback.jacobhu0723.workers.dev"
const kinds = new Map([["bug", "问题报告"], ["idea", "功能建议"], ["other", "其他反馈"]])
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/
const verificationHeader = "CF-Turnstile-Response"
const ttl = 90 * 86400
const reply = (status, data = {}) => Response.json(data, {
  status, headers: { "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" }
})

// Each attempt needs a new proof. Bind it to this draft before touching quota,
// image storage or GitHub, even when servicing a retry on the legacy hostname.
async function verifySubmission(request, secret, id) {
  const token = request.headers.get(verificationHeader)
  try {
    const res = await fetch("https://challenges.cloudflare.com/turnstile/v0/siteverify", {
      method: "POST", redirect: "manual", signal: AbortSignal.timeout(10000),
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({secret, response: token})
    })
    if (!res.ok) return reply(503, {stage:"verification"})
    const result = await res.json()
    if (result.success !== true || result.hostname !== new URL(origin).hostname ||
        result.action !== "feedback" || result.cdata !== id) return reply(403, {stage:"verification"})
    return null
  } catch {
    return reply(503, {stage:"verification"})
  }
}

// Only accept baseline JPEGs from the Android encoder. Reject EXIF, XMP, comments,
// embedded files, oversized frames and unexpected markers before saving any bytes.
export function validPhoto(bytes) {
  const size = bytes.length
  if (size > 1000000 || bytes[0] !== 255 || bytes[1] !== 216) return false
  const word = i => bytes[i] * 256 + bytes[i + 1]
  let frame = false
  for (let i = 2; i + 3 < size;) {
    if (bytes[i++] !== 255) return false
    const tag = bytes[i++]
    const len = word(i)
    if (len < 2 || i + len >= size) return false
    if (tag === 0xc0) {
      const w = word(i + 5), h = word(i + 3)
      if (len < 11 || !w || !h || w > 2000 || h > 2000 || frame) return false
      frame = true
    } else if (tag === 0xda) {
      if (!frame || len < 8 || i + len >= size - 2) return false
      for (let j = i + len; j < size; j++) {
        if (bytes[j] !== 255) continue
        const next = bytes[++j]
        if (next === 217) return j === size - 1
        if (next !== 0 && !(next >= 208 && next <= 215)) return false
      }
      return false
    } else if (tag === 0xe0) {
      if (len !== 16 || word(i+2) !== 0x4a46 || word(i+4) !== 0x4946) return false
    } else if (![0xdb, 0xc4, 0xdd].includes(tag)) return false
    i += len
  }
  return false
}

const sensitive = /(?:sk-[\w-]{12,}|gh[pousr]_[\w-]{12,}|github_pat_|-----BEGIN .*PRIVATE KEY|Bearer\s+\S{8,}|api[_ -]?key\s*[:=]\s*\S{6,})/i

export async function parseFeedback(request) {
  const data = await request.formData()
  const kind = kinds.get(data.get("kind"))
  const id = data.get("id")
  const text = data.get("text")
  const device = data.get("device") || ""
  const file = data.get("image")
  if (!kind || typeof id !== "string" || !uuid.test(id) ||
      typeof text !== "string" || !text.trim() || text.length > 2000 ||
      typeof device !== "string" || device.length > 140 || /[\r\n]/.test(device) ||
      data.getAll("image").length > 1 || data.get("public") !== "yes") return null
  if (sensitive.test(text + "\n" + device)) return null
  let image = null
  if (file) {
    if (file.type !== "image/jpeg" || file.size > 1000000) return null
    image = new Uint8Array(await file.arrayBuffer())
    if (!validPhoto(image)) return null
  }
  // Indented code blocks keep user Markdown, remote images and mentions inert.
  const quote = s => s.replace(/\r\n?/g, "\n").replace(/@/g, "＠").split("\n").map(l => "    " + l).join("\n")
  const title = "【" + kind + "】" + Array.from(text.trim().replace(/\s+/g," ")
    .replace(/[@#<>]/g, c => ({"@":"＠","#":"＃","<":"＜",">":"＞"})[c])).slice(0,64).join("")
  let body = "来自识题助手的匿名反馈\n\n" + quote(text.trim())
  if (device) body += "\n\n**用户选择附带的环境信息**\n\n" + quote(device)
  return {id, title, body, image}
}

// A single SQLite-backed Durable Object bounds image storage and serializes retries.
// Only random request IDs, issue numbers, timestamps and counters persist here.
export class FeedbackQuota {
  constructor(ctx, env) {
    this.storage = ctx.storage
    this.env = env
  }

  async fetch(request) {
    try {
      return await this.submit(request)
    } catch {
      return reply(502)
    }
  }

  async submit(request) {
    const feedback = await parseFeedback(request).catch(() => null)
    if (!feedback) return reply(400)
    const {id, title, image} = feedback
    const denied = await verifySubmission(request, this.env.TURNSTILE_SECRET, id)
    if (denied) return denied
    const now = Date.now()
    const result = await this.storage.transaction(async tx => {
      const quota = await tx.get("quota") || { recent: [] }
      quota.recent = quota.recent.filter(x => now - x.time < 86400000)
      const prior = quota.recent.find(x => x.id === id)
      if (prior) return prior.number ? reply(200, {number: prior.number}) : reply(409)
      if (quota.recent.length >= 40 || quota.recent.filter(x => now - x.time < 60000).length >= 4 ||
          quota.recent.reduce((n,x) => n + x.bytes, image?.length || 0) > 8000000) return reply(429)
      quota.recent.push({id, time: now, bytes: image?.length || 0})
      await tx.put("quota", quota)
      return null
    })
    if (result) return result

    let stage = "authentication"
    let number
    try {
      const token = await installationToken(this.env.GITHUB_PRIVATE_KEY)
      let body = feedback.body
      if (image) {
        stage = "attachment"
        const key = crypto.randomUUID()
        await this.env.IMAGES.put(key, image.buffer, { expirationTtl: ttl })
        body += "\n\n![反馈截图](" + origin + "/image/" + key + ".jpg)\n\n原图保留 90 天"
      }
      stage = "issue"
      number = await createIssue(token, {title, body})
    } catch (error) {
      // Keep ambiguous POSTs reserved to avoid duplicates after a network timeout.
      if (stage !== "issue" || (error instanceof GitHubError && error.status < 500)) {
        await this.storage.transaction(async tx => {
          const quota = await tx.get("quota")
          const item = quota.recent.find(x => x.id === id)
          if (item) {
            delete item.id
            if (stage === "authentication") item.bytes = 0
          }
          await tx.put("quota", quota)
        })
      }
      return reply(502, {stage, status: error instanceof GitHubError ? error.status : undefined})
    }
    await this.storage.transaction(async tx => {
      const quota = await tx.get("quota")
      const item = quota.recent.find(x => x.id === id)
      if (item) item.number = number
      await tx.put("quota", quota)
    })
    return reply(201, {number})
  }
}

export default {
  async fetch(request, env) {
    try {
      const url = new URL(request.url)
      if (url.origin !== origin && url.origin !== legacyOrigin) return reply(404)
      const ip = request.headers.get("CF-Connecting-IP") || "unknown"
      const ready = !!(env.GITHUB_PRIVATE_KEY && env.TURNSTILE_SECRET)
      if (request.method === "GET" && url.pathname === "/health") {
        return reply(ready ? 200 : 503, {ready})
      }
      if (request.method === "GET" && url.pathname.startsWith("/image/")) {
        const key = url.pathname.slice(7,-4)
        if (!url.pathname.endsWith(".jpg") || !uuid.test(key)) return reply(404)
        if (!(await env.GET_LIMIT.limit({key:ip})).success) return reply(429)
        const data = await env.IMAGES.get(key, "arrayBuffer")
        return data ? new Response(data,{headers:{
          "Content-Type":"image/jpeg", "X-Content-Type-Options":"nosniff",
          "Cache-Control":"no-store", "Content-Security-Policy":"default-src 'none'; sandbox",
          "X-Robots-Tag":"noindex, noarchive"
        }}) : reply(404)
      }
      if (url.pathname !== "/feedback" || request.method !== "POST") return reply(404)
      if (!ready) return reply(503)
      if (!(await env.POST_LIMIT.limit({key:ip})).success) return reply(429)
      if (!request.headers.get("content-type")?.startsWith("multipart/form-data;")) return reply(415)
      const length = Number(request.headers.get("content-length"))
      if (!Number.isSafeInteger(length) || length <= 0 || length > 1024000) return reply(413)
      const proof = request.headers.get(verificationHeader)
      if (!proof || proof.length > 2048) return reply(403, {stage:"verification"})
      const gate = env.QUOTA.get(env.QUOTA.idFromName("public-feedback"))
      return await gate.fetch(request)
    } catch {
      return reply(502)
    }
  }
}
