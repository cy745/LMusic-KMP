const repo = "cy745/LMusic-KMP"
const releases = "https://github.com/" + repo + "/releases"
const packagePath = /^\/releases\/((?:0|[1-9]\d*)\.(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)(?:-beta\.[1-9]\d*)?)\/(LMusic-\1-(?:Windows-x64-Setup\.exe|Windows-x64\.zip|Android\.apk|Linux-x64\.deb|macOS-arm64\.dmg))$/
const agent = { "User-Agent": "LMusic-Releases" }

function error(status) {
  return new Response(null, { status, headers: { "Cache-Control": "no-store" } })
}

// Only the public project and GitHub's signed asset host are valid upstreams.
const assetHost = "https://release-assets.githubusercontent.com"

async function upstream(url, method, range, ctx) {
  const headers = { ...agent, "Accept-Encoding": "identity" }
  if (range) headers.Range = range
  const options = { method, headers, redirect: "manual", cache: "no-store" }
  // Reuse only the short-lived public download URL, never cache the binary.
  const key = "https://lmusic.lalilu.cn/_asset/" + url.slice(releases.length + 1)
  const cached = ctx && await caches.default.match(key)
  if (cached) {
    const signed = new URL(await cached.text())
    if (signed.origin !== assetHost) throw Error("Unexpected host")
    const response = await fetch(signed.href, options)
    if (![401, 403, 404].includes(response.status)) return response
    await response.body?.cancel()
    await caches.default.delete(key)
  }
  for (let i = 0; i < 4; i++) {
    const response = await fetch(url, options)
    if (![301, 302, 303, 307, 308].includes(response.status)) return response
    await response.body?.cancel()
    const next = new URL(response.headers.get("Location"), url)
    if (next.origin === assetHost) {
      const result = await fetch(next.href, options)
      const expires = Date.parse(next.searchParams.get("se"))
      const ttl = Math.min(300, Math.floor((expires - Date.now()) / 1000) - 60)
      if (ctx && result.ok && ttl > 0) {
        ctx.waitUntil(caches.default.put(key, new Response(next.href, {
          headers: { "Cache-Control": "public, max-age=" + ttl }
        })))
      }
      return result
    }
    if (!next.href.startsWith(releases + "/download/")) throw Error("Unexpected host")
    url = next.href
  }
  throw Error("Too many redirects")
}

async function manifest(request, channel, ctx) {
  const cache = caches.default
  const hit = await cache.match(request.url)
  if (hit) return hit
  let path = "latest/download"
  if (channel === "beta") {
    // The public feed includes prereleases without using the shared anonymous API quota.
    const index = await fetch(releases + ".atom", { headers: agent, redirect: "manual" })
    if (!index.ok) return error(502)
    const match = /<id>tag:github\.com,2008:Repository\/\d+\/(v\d+\.\d+\.\d+-beta\.[1-9]\d*)<\/id>/.exec(await index.text())
    if (!match) return error(404)
    path = "download/" + match[1]
  }
  const res = await upstream(releases + "/" + path + "/latest.json", "GET")
  if (res.status !== 200) return error(res.status === 404 ? 404 : 502)
  const size = Number(res.headers.get("Content-Length"))
  if (!(size > 0 && size <= 65536)) return error(502)
  const data = await res.arrayBuffer()
  const info = JSON.parse(new TextDecoder().decode(data))
  if (data.byteLength !== size || info.channel !== channel ||
      (channel === "beta" && path !== "download/v" + info.version)) return error(502)
  const response = new Response(data, { headers: {
    "Content-Type": "application/json; charset=utf-8", "Cache-Control": "public, max-age=120"
  } })
  ctx.waitUntil(cache.put(request.url, response.clone()))
  return response
}

export default {
  async fetch(request, env, ctx) {
    const { pathname, search } = new URL(request.url)
    if (!["GET", "HEAD"].includes(request.method)) return error(405)
    if (search) return error(404)
    try {
      const channel = /^\/(stable|beta)\/latest\.json$/.exec(pathname)
      if (channel) {
        const result = await manifest(request, channel[1], ctx)
        return request.method === "HEAD" ? new Response(null, result) : result
      }
      const match = packagePath.exec(pathname)
      if (!match) return error(404)
      const name = match[2]
      const tag = "v" + match[1]
      const range = request.headers.get("Range")
      if (range !== null && !/^bytes=(?:\d+-\d*|-\d+)$/.test(range)) return error(416)
      const res = await upstream(releases + "/download/" + tag + "/" + name, request.method, range, ctx)
      if (![200, 206].includes(res.status)) return error([404, 416].includes(res.status) ? res.status : 502)
      const headers = new Headers({
        "Content-Type": "application/octet-stream",
        "Content-Disposition": 'attachment; filename="' + name + '"',
        "Cache-Control": "private, no-store, no-transform",
        "X-Content-Type-Options": "nosniff"
      })
      for (const key of ["Accept-Ranges", "Content-Length", "Content-Range", "ETag", "Last-Modified"]) {
        if (res.headers.has(key)) headers.set(key, res.headers.get(key))
      }
      return new Response(res.body, { status: res.status, headers })
    } catch {
      return error(502)
    }
  }
}
