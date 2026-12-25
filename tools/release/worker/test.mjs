import { test, beforeEach } from "node:test"
import assert from "node:assert/strict"
import worker from "./index.mjs"

const origin = "https://lmusic.lalilu.cn"
const releases = "https://github.com/cy745/LMusic-KMP/releases"
const signed = "https://release-assets.githubusercontent.com/a?se=" + new Date(Date.now() + 3600000).toISOString()
const zip = "/releases/1.2.3/LMusic-1.2.3-Windows-x64.zip"
const redirect = location => new Response(null, { status: 302, headers: { location } })
const json = data => {
  const body = JSON.stringify(data)
  return new Response(body, { headers: { "Content-Length": String(Buffer.byteLength(body)) } })
}

let store, calls, responses
beforeEach(() => {
  store = new Map()
  calls = []
  responses = []
  globalThis.caches = { default: {
    match: key => store.get(key)?.clone(),
    put: (key, value) => store.set(key, value),
    delete: key => store.delete(key)
  } }
  globalThis.fetch = async (url, options) => {
    calls.push({ url, ...options })
    return responses.shift()
  }
})

async function request(path, options) {
  const waits = []
  const result = await worker.fetch(new Request(origin + path, options), {}, { waitUntil: p => waits.push(p) })
  await Promise.all(waits)
  return result
}

test("reject arbitrary upstreams, mismatched filenames, writes and multipart ranges locally", async () => {
  for (const path of ["/_asset/download/v1.2.3/test", zip + "?url=https://example.org",
    zip.replace("/1.2.3/", "/1.2.4/"), zip + ".exe", "/releases/snapshot/test.msi"]) {
    assert.equal((await request(path)).status, 404)
  }
  assert.equal((await request(zip, { method: "POST" })).status, 405)
  assert.equal((await request(zip, { headers: { Range: "bytes=0-1,4-6" } })).status, 416)
  assert.equal(calls.length, 0)
})

test("stream ranges and reuse only the signed URL, without forwarding credentials", async () => {
  responses.push(redirect(signed), new Response("abc", { status: 206, headers: {
    "Content-Range": "bytes 0-2/5", "Set-Cookie": "ignored=1"
  } }), new Response(null, { headers: { "Content-Length": "5" } }))
  const res = await request(zip, { headers: { Range: "bytes=0-2", Cookie: "x=y", Authorization: "test" } })
  assert.equal(res.status, 206)
  assert.equal(res.headers.get("Content-Range"), "bytes 0-2/5")
  assert.equal(res.headers.has("Set-Cookie"), false)
  assert.match(res.headers.get("Cache-Control"), /no-store/)
  assert.equal(await res.text(), "abc")
  assert.equal(store.size, 1)
  assert.equal(await [...store.values()][0].clone().text(), signed)
  assert.equal(calls[0].url, releases + "/download/v1.2.3/LMusic-1.2.3-Windows-x64.zip")
  for (const call of calls) {
    assert.equal(call.redirect, "manual")
    assert.equal(call.headers.Range, "bytes=0-2")
    assert.equal(call.headers.Cookie ?? call.headers.Authorization, undefined)
  }
  const head = await request(zip, { method: "HEAD" })
  assert.equal(head.headers.get("Content-Length"), "5")
  assert.equal(calls.length, 3)
  assert.equal(calls[2].url, signed)
  assert.equal(calls[2].method, "HEAD")
})

test("retry stale asset URL once and reject unexpected redirects", async () => {
  responses.push(redirect(signed), new Response("abc"), new Response(null, { status: 403 }),
    redirect("https://release-assets.githubusercontent.com.example.org/"))
  assert.equal((await request(zip)).status, 200)
  assert.equal((await request(zip)).status, 502)
  assert.equal(calls.length, 4)
  assert.equal(calls[3].url, calls[0].url)
  assert.equal(store.size, 0)
})

test("all five release assets support beta and propagate missing files", async () => {
  const names = ["Android.apk", "Linux-x64.deb", "macOS-arm64.dmg", "Windows-x64-Setup.exe", "Windows-x64.zip"]
  for (const suffix of names) {
    responses.push(new Response(null, { status: 404 }))
    const file = "LMusic-1.2.3-beta.1-" + suffix
    assert.equal((await request("/releases/1.2.3-beta.1/" + file)).status, 404)
    assert.equal(calls.at(-1).url, releases + "/download/v1.2.3-beta.1/" + file)
  }
})

test("stable follows GitHub Latest and caches only the validated manifest", async () => {
  const info = { channel: "stable", version: "1.2.3" }
  responses.push(redirect(releases + "/download/v1.2.3/latest.json"), redirect(signed), json(info))
  const path = "/stable/latest.json"
  assert.deepEqual(await (await request(path)).json(), info)
  assert.equal(calls[0].url, releases + "/latest/download/latest.json")
  assert.equal((await request(path, { method: "HEAD" })).body, null)
  assert.equal(calls.length, 3)
  assert.equal(store.size, 1)
})

test("beta ignores snapshots and stable tags and checks the matched version", async () => {
  const feed = tags => new Response(tags.map(t => "<id>tag:github.com,2008:Repository/123/" + t + "</id>").join(""))
  const path = "/beta/latest.json"
  const info = { channel: "beta", version: "2.0.0-beta.2" }
  responses.push(feed(["snapshot", "v1.2.3"]), feed(["v2.0.0-beta.3"]), json(info),
    feed(["snapshot", "v" + info.version, "v2.0.0-beta.1"]), json(info))
  assert.equal((await request(path)).status, 404)
  assert.equal((await request(path)).status, 502)
  assert.deepEqual(await (await request(path)).json(), info)
  assert.equal(calls[0].url, releases + ".atom")
  assert.equal(calls.at(-1).url, releases + "/download/v" + info.version + "/latest.json")
})

test("do not cache wrong-channel, oversized, truncated or failed manifests", async () => {
  responses.push(json({ channel: "beta" }), json({ channel: "stable", data: "x".repeat(65536) }),
    new Response('{"channel":"stable"}', { headers: { "Content-Length": "42" } }),
    new Response(null, { status: 429 }))
  for (let i = 0; i < 4; i++) assert.equal((await request("/stable/latest.json")).status, 502)
  assert.equal(store.size, 0)
})
