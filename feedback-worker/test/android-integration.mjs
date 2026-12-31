// Run from the repository root after exporting the synthetic Android test fixture.
// Miniflare intercepts every outbound request. No production credentials are loaded.
import {createRequire} from 'node:module'
import {readFileSync} from 'node:fs'
import {generateKeyPairSync} from 'node:crypto'
import assert from 'node:assert/strict'
const {Miniflare,convertV4MiniflareOptions,Response}=createRequire(import.meta.url)(process.env.FEEDBACK_MINIFLARE || "miniflare")
const config=JSON.parse(readFileSync("feedback-worker/wrangler.jsonc"))
const pages=JSON.parse(readFileSync("feedback-worker/pages/wrangler.jsonc"))
const origin="https://" + pages.name + ".pages.dev"
const sampleDir="app/build/feedback-test/"
const fixture=readFileSync(sampleDir+"android.multipart")
const multipart=readFileSync(sampleDir+"content-type.txt","utf8")
const posts=[]
const draftId=fixture.toString("latin1").match(/name="id"[^]*?\r\n\r\n([a-f0-9-]{36})/)[1]
const mf=new Miniflare(convertV4MiniflareOptions({workers:[{
  name:"pages",
  modules:[{type:"ESModule",path:"feedback-worker/pages/public/_worker.js"}],
  compatibilityDate:pages.compatibility_date,
  serviceBindings:Object.fromEntries(pages.services.map(({binding,service}) => [binding,service])),
  outboundService:async () => { throw new Error("Gateway attempted a public fetch") }
},{
  name:config.name,
  modules:["index","github"].map(name=>({type:"ESModule",path:"feedback-worker/src/"+name+".mjs"})),
  compatibilityDate:config.compatibility_date,compatibilityFlags:config.compatibility_flags,
  durableObjects:{QUOTA:{className:'FeedbackQuota',useSQLite:true}},
  kvNamespaces:["IMAGES"],ratelimits:Object.fromEntries(config.ratelimits.map(({name,...params})=>[name,params])),
  bindings:{TURNSTILE_SECRET:"integration-only",GITHUB_PRIVATE_KEY:generateKeyPairSync("rsa",{modulusLength:2048}).privateKey.export({type:'pkcs1',format:'pem'})},
  outboundService:async (req)=>{
    const url=new URL(req.url)
    if (url.origin==="https://challenges.cloudflare.com") {
      assert.equal(url.pathname,"/turnstile/v0/siteverify")
      const check=await req.json()
      assert.equal(check.secret,"integration-only")
      assert.ok(check.response.startsWith("test."))
      return Response.json({success:true,hostname:new URL(origin).hostname,action:"feedback",cdata:draftId})
    }
    assert.equal(url.origin,"https://api.github.com")
    if (url.pathname.endsWith("/installation")) return Response.json({id:1,app_id:6457260,repository_selection:"selected",permissions:{issues:"write"}})
    if (url.pathname.endsWith("/access_tokens")) return Response.json({token:"fake",expires_at:new Date(Date.now()+3600000).toISOString()})
    assert.ok(url.pathname.endsWith("/issues"))
    posts.push(await req.json())
    return Response.json({number:17},{status:201})
  }
}]}))
try {
  assert.equal((await mf.dispatchFetch(origin+"/health")).status,200)
  assert.equal((await mf.dispatchFetch("https://preview.answer-assistant-feedback.pages.dev/health")).status,404)
  assert.equal((await mf.dispatchFetch(origin+"/challenge")).status,200)
  const submit=()=>mf.dispatchFetch(origin+"/feedback",{method:"POST",body:fixture,headers:{
    "content-type":multipart,"CF-Turnstile-Response":"test."+crypto.randomUUID()
  }})
  const result = await submit()
  assert.equal(result.status,201)
  assert.deepEqual(await result.json(),{number:17})
  const imageUrl=posts[0].body.match(/\((https:\/\/[^)]+\.jpg)\)/)[1]
  assert.equal(new URL(imageUrl).origin,origin)
  const pic=await mf.dispatchFetch(imageUrl)
  const binary=Buffer.from(await pic.arrayBuffer())
  assert.equal(pic.status,200)
  assert.ok(fixture.includes(binary) && binary.length>256)
  assert.ok(posts[0].body.includes("Android 14") && posts[0].body.includes("建议保留深色模式"))
  const retry = await submit()
  assert.equal(retry.status,200)
  assert.deepEqual(await retry.json(),{number:17})
  assert.equal((await submit()).status,200)
  assert.equal((await submit()).status,429)
  assert.equal(posts.length,1)
  console.log("PASS workerd: Pages binding, multipart, Unicode, rate limiting, SQLite DO, KV JPEG " + binary.length + " bytes, retry created no duplicate; all outbound calls mocked")
}finally{await mf.dispose()}
