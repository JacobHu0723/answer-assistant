import test from "node:test"
import assert from "node:assert/strict"
import { generateKeyPairSync, verify } from "node:crypto"
import worker, { FeedbackQuota, parseFeedback, validPhoto } from "../src/index.mjs"
import { appJwt } from "../src/github.mjs"

const origin = "https://answer-assistant-feedback.jacobhu0723.workers.dev"
const pages = "https://answer-assistant-feedback.pages.dev"
const repo = "/repos/JacobHu0723/answer-assistant"
const sample = Buffer.from("/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/2wBDAQkJCQwLDBgNDRgyIRwhMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjL/wAARCAACAAIDASIAAhEBAxEB/8QAFQABAQAAAAAAAAAAAAAAAAAAAAb/xAAUEAEAAAAAAAAAAAAAAAAAAAAA/8QAFQEBAQAAAAAAAAAAAAAAAAAAAQb/xAAUEQEAAAAAAAAAAAAAAAAAAAAA/9oADAMBAAIRAxEAPwC9AKjf/9k=", "base64")
const { privateKey, publicKey } = generateKeyPairSync("rsa", { modulusLength: 2048 })
const pem = privateKey.export({ format: "pem", type: "pkcs1" })

function request(fields = {}, photos = []) {
  const body = new FormData()
  const all = { id: crypto.randomUUID(), kind: "idea", text: "希望可以调整字号", public: "yes", ...fields }
  for (const [key, value] of Object.entries(all)) if (value != null) body.set(key, value)
  for (const photo of photos) body.append("image", new Blob([photo], {type: "image/jpeg"}), "local.jpg")
  const req = new Request(origin + "/feedback", {method: "POST", body})
  req.headers.set("content-length", "3500")
  req.headers.set("CF-Turnstile-Response", "test." + all.id)
  return req
}

function harness(t, { tokenStatus = 200, issueStatus = 201, failure, quota = [], verification } = {}) {
  const store = new Map([["quota", {recent: quota}]])
  const storage = {
    async transaction(fn) { return fn(storage) },
    async get(key) { return structuredClone(store.get(key)) },
    async put(key, data) { store.set(key, structuredClone(data)) },
  }
  const uploads = new Map()
  const calls = []
  const sent = []
  const limit = async () => ({success:true})
  const env = {
    TURNSTILE_SECRET: "siteverify-test-only",
    GITHUB_PRIVATE_KEY: pem,
    GET_LIMIT: {limit}, POST_LIMIT: {limit},
    IMAGES: {
      async put(key, data, options) {
        assert.equal(options.expirationTtl, 90 * 86400)
        assert.ok(data instanceof ArrayBuffer)
        if (failure === "attachment") throw new Error("write failed")
        uploads.set(key, data)
      },
      async get(key, type) {
        assert.equal(type, "arrayBuffer")
        return uploads.get(key)
      }
    }
  }
  const gate = new FeedbackQuota({ storage }, env)
  env.QUOTA = { idFromName: s => s, get: () => gate }
  t.mock.method(globalThis, "fetch", async (url, options) => {
    assert.equal(options.redirect, "manual")
    const {origin, pathname} = new URL(url)
    if (origin === "https://challenges.cloudflare.com") {
      assert.equal(pathname, "/turnstile/v0/siteverify")
      assert.equal(options.method, "POST")
      const data = JSON.parse(options.body)
      assert.deepEqual(Object.keys(data).sort(), ["response","secret"])
      assert.equal(data.secret,env.TURNSTILE_SECRET)
      if (verification) return verification(data.response)
      return Response.json({
        success:true, hostname:new URL(pages).hostname, action:"feedback", cdata:data.response.slice(5)
      })
    }
    assert.equal(origin, "https://api.github.com")
    calls.push(pathname)
    if (pathname === repo + "/installation") {
      assert.equal(options.method,"GET")
      return Response.json({
        app_id:6457260, id:10, repository_selection:"selected", permissions:{issues:"write"}
      })
    }
    if (pathname === "/app/installations/10/access_tokens") {
      assert.deepEqual(JSON.parse(options.body),{repositories:["answer-assistant"],permissions:{issues:"write"}})
      return Response.json({token:"mock-token",expires_at:new Date(0).toISOString()}, {status:tokenStatus})
    }
    assert.equal(pathname,repo + "/issues")
    assert.equal(options.headers.Authorization,"Bearer mock-token")
    const body = JSON.parse(options.body)
    assert.deepEqual(Object.keys(body).sort(), ["body", "title"])
    sent.push(body)
    if (failure === "timeout") throw new Error("ambiguous network timeout")
    return Response.json({number:13},{status:issueStatus})
  })
  return { env, calls, sent, uploads, store, send: req => worker.fetch(req,env) }
}

test("the app JWT verifies against an ephemeral public key and expires within ten minutes", () => {
  const token = appJwt(pem)
  const [header, body, sig] = token.split(".")
  const claims = JSON.parse(Buffer.from(body,"base64url"))
  assert.equal(claims.iss,6457260)
  assert.ok(claims.exp - claims.iat <= 600)
  assert.ok(verify("RSA-SHA256",Buffer.from(header + "." + body),publicKey,Buffer.from(sig,"base64url")))
})

test("both submission routes reject missing, invalid or mismatched proofs before any side effects", async t => {
  let result
  const {send,env,store,calls,uploads} = harness(t, {verification:()=>Response.json(result)})
  const id = crypto.randomUUID()
  const expected = {success:true,hostname:new URL(pages).hostname,action:"feedback",cdata:id}
  for (const url of [origin,pages]) {
    for (const bad of [null,"", "a".repeat(2049)]) {
      const req = new Request(url+"/feedback",request({id},[sample]))
      if (bad === null) req.headers.delete("CF-Turnstile-Response")
      else req.headers.set("CF-Turnstile-Response",bad)
      assert.equal((await send(req)).status,403)
    }
    for (const override of [{success:false},{success:"true"},{hostname:"untrusted.example"},
      {action:"other"},{cdata:crypto.randomUUID()},{cdata:null}]) {
      result = {...expected,...override}
      const denied = await send(new Request(url+"/feedback",request({id},[sample])))
      assert.equal(denied.status,403)
      assert.deepEqual(await denied.json(),{stage:"verification"})
    }
  }
  env.TURNSTILE_SECRET = ""
  assert.equal((await send(request({id}))).status,503)
  assert.equal((await send(new Request(pages+"/health"))).status,503)
  assert.equal(calls.length,0)
  assert.equal(uploads.size,0)
  assert.deepEqual(store.get("quota").recent,[])
})

test("an unavailable Siteverify fails closed, without reserving a submission", async t => {
  const {send,store,calls} = harness(t, {verification:()=>{throw new Error("timeout")}})
  assert.equal((await send(request())).status,503)
  assert.equal(calls.length,0)
  assert.deepEqual(store.get("quota").recent,[])
})

test("an expired token must be replaced, and a new proof recovers the original receipt", async t => {
  const id = crypto.randomUUID()
  const used = new Set()
  const {send,sent} = harness(t,{verification:proof=>{
    if (used.has(proof)) return Response.json({success:false,"error-codes":["timeout-or-duplicate"]})
    used.add(proof)
    return Response.json({success:true,hostname:new URL(pages).hostname,action:"feedback",cdata:id})
  }})
  assert.equal((await send(request({id}))).status,201)
  assert.equal((await send(request({id}))).status,403)
  const retry=request({id})
  retry.headers.set("CF-Turnstile-Response","new-proof")
  assert.equal((await send(retry)).status,200)
  assert.equal(sent.length,1)
  assert.ok(!JSON.stringify(sent).includes(id))
})

test("only the canonical Pages domain serves the isolated managed challenge", async () => {
  const {default: gateway} = await import("../pages/public/_worker.js")
  const res=await gateway.fetch(new Request(pages+"/challenge"),{})
  assert.equal(res.status,200)
  const html=await res.text()
  assert.ok(html.includes("interaction-only"))
  assert.ok(html.includes("challenges.cloudflare.com/turnstile/v0/api.js"))
  assert.ok(res.headers.get("Content-Security-Policy").includes("frame-ancestors 'none'"))
  assert.equal((await gateway.fetch(new Request("https://other.example/challenge"),{})).status,404)
})

test("missing consent, wrong category, invalid fields, credentials and duplicate images are rejected", async () => {
  for (const invalid of [
    {public:null},{public:"no"},{kind:"custom"},{id:"wrong"},{text:" \t "},{text:"x".repeat(2001)},
    {text:"sk-" + "z".repeat(20)},{text:"Bearer 1234567890"},{text:"api_key = abcdefghi"},
    {device:"x".repeat(141)},{device:"extra\nline"},{device:"github_pat_" + "z".repeat(25)}
  ]) assert.equal(await parseFeedback(request(invalid)),null)
  assert.equal(await parseFeedback(request({}, [sample,sample])), null)
  assert.equal(await parseFeedback(request({}, [Buffer.from("invalid")])), null)
  assert.ok(await parseFeedback(request({text:"字".repeat(2000)})))
})

test("rejects EXIF, comments, metadata, malformed JPEG frames and oversized images", () => {
  assert.ok(validPhoto(sample))
  for (const marker of [0xe1,0xe2,0xfe,0xec]) {
    const added = Buffer.from([255,marker,0,4,1,2])
    assert.equal(validPhoto(Buffer.concat([sample.subarray(0,2),added,sample.subarray(2)])),false)
  }
  const huge = Buffer.from(sample)
  huge.writeUInt16BE(9999,huge.indexOf(Buffer.from([255,192]))+5)
  for (const invalid of [
    huge, sample.subarray(0,-1), Buffer.concat([sample,Buffer.from([0])]),
    Buffer.concat([sample,Buffer.alloc(1000000)]),Buffer.from([255,216,1,2,3])
  ]) assert.equal(validPhoto(invalid),false)
})

test("user text, mentions and untrusted Markdown cannot add GitHub images or tags", async () => {
  const item = await parseFeedback(request({text:"@account #9\n\n![bad](https://example.invalid/)\n\u0060\u0060\u0060\n@team"}))
  assert.ok(!item.title.includes("@") && !item.title.includes("#"))
  assert.ok(!item.body.includes("@"))
  assert.ok(item.body.includes("\n    ![bad]"))
  assert.equal(item.image,null)
})

test("one post yields one receipt, a public JPEG with a random URL and a private quota record", async t => {
  const {send, sent, uploads, store} = harness(t)
  const id = crypto.randomUUID()
  const post = () => request({id,device:"Android · Test"},[sample])
  const result = await send(post())
  assert.equal(result.status,201)
  assert.deepEqual(await result.json(),{number:13})
  assert.equal(sent.length,1)
  assert.ok(sent[0].body.includes("Android · Test"))
  assert.ok(sent[0].body.includes("90 天"))
  const [key] = uploads.keys()
  assert.notEqual(key,id)
  const url = pages + "/image/" + key + ".jpg"
  assert.ok(sent[0].body.includes(url))
  const response = await send(new Request(url))
  assert.equal(response.headers.get("Content-Type"), "image/jpeg")
  assert.equal(response.headers.get("Cache-Control"),"no-store")
  assert.deepEqual(Buffer.from(await response.arrayBuffer()),sample)
  const legacy = await send(new Request(url.replace(pages, origin)))
  assert.deepEqual(Buffer.from(await legacy.arrayBuffer()), sample)
  const again = await send(post())
  assert.equal(again.status,200)
  assert.deepEqual(await again.json(),{number:13})
  assert.equal(sent.length,1)
  assert.equal(uploads.size,1)
  assert.deepEqual(Object.keys(store.get("quota").recent[0]).sort(), ["bytes","id","number","time"])
})

test("Pages only passes production requests to the existing Worker and shares retry state", async t => {
  const {default: gateway} = await import("../pages/public/_worker.js")
  const {send, sent} = harness(t)
  const env = {FEEDBACK: {fetch: send}}
  const id = crypto.randomUUID()
  const form = request({id}, [sample])
  const req = new Request(pages + "/feedback", form)
  req.headers.set("CF-Connecting-IP", "192.0.2.1")
  const response = await gateway.fetch(req, env)
  assert.equal(response.status, 201)
  assert.deepEqual(await response.json(), {number: 13})
  assert.equal((await send(request({id}, [sample]))).status, 200)
  assert.equal(sent.length, 1)
  const key = sent[0].body.match(/\/image\/([a-f0-9-]+)\.jpg/)[1]
  const photo = await gateway.fetch(new Request(pages + "/image/" + key + ".jpg"), env)
  assert.deepEqual(Buffer.from(await photo.arrayBuffer()), sample)
  const health = await gateway.fetch(new Request(pages + "/health"), env)
  assert.equal(health.status, 200)
  for (const url of ["https://preview.answer-assistant-feedback.pages.dev/health",
    pages + "/other", pages + "/feedback", pages + "/image/../health?x=1"]) {
    assert.equal((await gateway.fetch(new Request(url), {})).status, 404)
  }
})

test("plain text creates no files and does not include optional fields", async t => {
  const {send,sent,uploads} = harness(t)
  assert.equal((await send(request())).status,201)
  assert.equal(uploads.size,0)
  assert.ok(!sent[0].body.includes("环境信息"))
  assert.ok(!sent[0].body.includes("反馈截图"))
})

test("temporary authentication failure can be retried without uploading a file", async t => {
  const {send,uploads,sent} = harness(t,{tokenStatus:403})
  const id = crypto.randomUUID()
  for (let i=0; i<2; i++) assert.equal((await send(request({id},[sample]))).status,502)
  assert.equal(uploads.size,0)
  assert.equal(sent.length,0)
})

test("a failed image write never publishes an issue with a broken link", async t => {
  const {send,sent} = harness(t,{failure:"attachment"})
  assert.equal((await send(request({},[sample]))).status,502)
  assert.equal(sent.length,0)
})

test("an ambiguous GitHub timeout reserves the request to avoid duplicates", async t => {
  const {send,sent} = harness(t,{failure:"timeout"})
  const id = crypto.randomUUID()
  assert.equal((await send(request({id}))).status,502)
  assert.equal((await send(request({id}))).status,409)
  assert.equal(sent.length,1)
})

test("enforces minute, daily and storage budgets before any outbound request", async t => {
  const now = Date.now()
  const make = (n,age,bytes) => Array.from({length:n}, () => ({id:crypto.randomUUID(),time:now-age,bytes}))
  const {send,store,calls} = harness(t)
  for (const recent of [make(4,10,0),make(40,61000,0),make(8,61000,1000000)]) {
    store.set("quota",{recent})
    assert.equal((await send(request({},[sample]))).status,429)
  }
  assert.equal(calls.length,0)
  store.set("quota",{recent:make(40,86400001,1000000)})
  assert.equal((await send(request({},[sample]))).status,201)
})

test("enforces origin, request limits, content type and available credentials", async t => {
  const {send,calls,env} = harness(t)
  assert.equal((await send(new Request("https://example.invalid/health"))).status,404)
  assert.equal((await send(new Request(origin + "/image/unknown.jpg"))).status,404)
  assert.equal((await send(new Request(origin + "/feedback", {method:"POST",body:"abc"}))).status,415)
  const large = request()
  large.headers.set("content-length","1024001")
  assert.equal((await send(large)).status,413)
  env.POST_LIMIT.limit = async () => ({success:false})
  assert.equal((await send(request())).status,429)
  env.GITHUB_PRIVATE_KEY = ""
  assert.equal((await send(new Request(origin + "/health"))).status,503)
  assert.equal((await send(request())).status,503)
  assert.equal(calls.length,0)
})
