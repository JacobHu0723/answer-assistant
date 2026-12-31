import { sign } from "node:crypto"
import { Buffer } from "node:buffer"

const repo = "JacobHu0723/answer-assistant"
const appId = 6457260
const encode = obj => Buffer.from(JSON.stringify(obj)).toString("base64url")

export function appJwt(pem) {
  const now = Math.floor(Date.now() / 1000)
  const data = encode({ alg: "RS256", typ: "JWT" }) + "." +
    encode({ iat: now - 60, exp: now + 480, iss: appId })
  return data + "." + sign("RSA-SHA256", Buffer.from(data), pem).toString("base64url")
}

async function github(path, token, payload) {
  const response = await fetch("https://api.github.com" + path, {
    method: payload ? "POST" : "GET",
    // Do not follow a redirect with an installation token or an app JWT.
    redirect: "manual",
    signal: AbortSignal.timeout(12000),
    headers: {
      Authorization: "Bearer " + token,
      "User-Agent": "Answer-Assistant-Feedback",
      Accept: "application/vnd.github+json",
      "Content-Type": "application/json",
    },
    body: payload && JSON.stringify(payload)
  })
  if (!response.ok) throw new GitHubError(response.status)
  return response.json()
}

export class GitHubError extends Error {
  constructor(status) {
    super("GitHub HTTP " + status)
    this.status = status
  }
}

let cached
export async function installationToken(pem) {
  if (cached && cached.expires > Date.now() + 60000) return cached.token
  const jwt = appJwt(pem.trim())
  const install = await github("/repos/" + repo + "/installation", jwt)
  if (install.app_id !== appId || install.repository_selection !== "selected" ||
      install.permissions.issues !== "write" || install.suspended_at) throw new Error("Invalid installation")
  const result = await github("/app/installations/" + install.id + "/access_tokens", jwt, {
    repositories: ["answer-assistant"], permissions: { issues: "write" }
  })
  cached = { token: result.token, expires: Date.parse(result.expires_at) }
  return cached.token
}

export async function createIssue(token, payload) {
  const issue = await github("/repos/" + repo + "/issues", token, payload)
  if (!Number.isSafeInteger(issue.number) || issue.number < 1) throw new Error("Invalid issue")
  return issue.number
}
