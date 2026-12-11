/**
 * 拾账 · 更新分发 Worker
 *
 * 为什么不用 GitHub Releases 直发：国内直连 GitHub 时快时慢（实测 130KB/s ~ 3MB/s），
 * 而且反代随时会挂。把 APK 放 R2 由 Cloudflare 边缘分发，速度和稳定性都更可控，
 * 还顺带能做「清单」——App 只读一个 /latest.json，不用解析 GitHub 的 API。
 *
 * 路由：
 *   GET /latest.json        更新清单（App 用）
 *   GET /download/<key>     下载 APK，支持 Range 断点续传
 *   GET /                   下载页
 *   GET /health             存活探针
 */

const APK_CONTENT_TYPE = 'application/vnd.android.package-archive'

/** 下载和清单都允许跨域，方便以后做网页版下载页 */
function withCors(res) {
  const h = new Headers(res.headers)
  h.set('access-control-allow-origin', '*')
  h.set('access-control-allow-methods', 'GET,HEAD,OPTIONS')
  h.set('access-control-allow-headers', 'range,if-none-match')
  h.set('access-control-expose-headers', 'content-range,content-length,etag')
  return new Response(res.body, { status: res.status, statusText: res.statusText, headers: h })
}

function json(data, status = 200, cache = 'no-store') {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': cache }
  })
}

/** 只接受 apk/ 开头、不含 .. 的键，避免路径穿越 */
function safeKey(raw) {
  const key = decodeURIComponent(raw)
  if (!key || key.startsWith('/') || key.includes('..')) return null
  if (!key.startsWith('apk/')) return null
  return key
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url)
    const path = url.pathname

    if (request.method === 'OPTIONS') {
      return withCors(new Response(null, { status: 204 }))
    }
    if (request.method !== 'GET' && request.method !== 'HEAD') {
      return withCors(json({ error: 'method not allowed' }, 405))
    }

    if (path === '/health') {
      return withCors(json({ ok: true }))
    }

    // ---------------- 更新清单 ----------------
    if (path === '/latest.json') {
      const obj = await env.APK_BUCKET.get('latest.json')
      if (!obj) return withCors(json({ error: 'no release published' }, 404))
      const body = await obj.text()
      const res = new Response(body, {
        headers: {
          'content-type': 'application/json; charset=utf-8',
          // 清单短缓存：发版后一分钟内全球可见，又不至于每次都回源
          'cache-control': 'public, max-age=60',
          etag: obj.httpEtag
        }
      })
      return withCors(res)
    }

    // ---------------- 下载 ----------------
    if (path.startsWith('/download/')) {
      const key = safeKey(path.slice('/download/'.length))
      if (!key) return withCors(json({ error: 'invalid key' }, 400))

      // 传 Range 给 R2，支持断点续传
      const rangeHeader = request.headers.get('range')
      const obj = await env.APK_BUCKET.get(
        key,
        rangeHeader ? { range: request.headers } : undefined
      )
      if (!obj) return withCors(json({ error: 'not found' }, 404))
      // 条件请求命中时 R2 会返回没有 body 的对象
      if (!obj.body) return withCors(new Response(null, { status: 304 }))

      const headers = new Headers()
      obj.writeHttpMetadata(headers)
      if (!headers.has('content-type')) headers.set('content-type', APK_CONTENT_TYPE)
      headers.set('etag', obj.httpEtag)
      // APK 以版本号命名、永不覆盖，可以长缓存
      headers.set('cache-control', 'public, max-age=31536000, immutable')
      headers.set('content-disposition', `attachment; filename="${key.split('/').pop()}"`)
      headers.set('accept-ranges', 'bytes')

      let status = 200
      // 只有在「真的只取了一部分」时才回 206。
      // 注意：某些本地模拟（miniflare）对不带 Range 的请求也会给出
      // 覆盖整段的 range，直接按 206 会让人以为下载被截断。
      const r = obj.range
      const isPartial = r && !(r.offset === 0 && r.length === obj.size)
      if (isPartial) {
        const start = r.offset ?? 0
        const length = r.length ?? obj.size - start
        headers.set('content-range', `bytes ${start}-${start + length - 1}/${obj.size}`)
        headers.set('content-length', String(length))
        status = 206
      } else {
        headers.set('content-length', String(obj.size))
      }

      return withCors(new Response(obj.body, { status, headers }))
    }

    // ---------------- 首页 ----------------
    if (path === '/' || path === '') {
      const obj = await env.APK_BUCKET.get('latest.json')
      let latest = null
      if (obj) {
        try {
          latest = JSON.parse(await obj.text())
        } catch {
          latest = null
        }
      }
      return withCors(
        new Response(renderIndex(latest), {
          headers: { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store' }
        })
      )
    }

    return withCors(json({ error: 'not found' }, 404))
  }
}

function renderIndex(latest) {
  const size = latest?.apk?.size
  const sizeText = size ? `${(size / 1024 / 1024).toFixed(1)} MB` : '未知大小'
  const link = latest?.apk?.url ? `<a class="btn" href="${escapeHtml(latest.apk.url)}">下载 ${escapeHtml(latest.tag || '')}</a>` : '<p class="muted">还没有发布任何版本。</p>'
  const notes = latest?.notes ? `<pre class="notes">${escapeHtml(latest.notes)}</pre>` : ''
  return `<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>拾账 · 下载</title>
<style>
  :root{--bg:#FCF9F4;--ink:#352F27;--muted:#6B6255;--line:#E8E0D4;--accent:#8A6A4B}
  body{margin:0;min-height:100vh;display:grid;place-items:center;background:var(--bg);color:var(--ink);
       font-family:-apple-system,"Segoe UI","PingFang SC","Microsoft YaHei",sans-serif;padding:24px}
  .card{max-width:520px;width:100%;background:#FFFDF9;border:1px solid var(--line);border-radius:20px;padding:28px}
  h1{margin:0 0 4px;font-size:20px}
  .sub{color:var(--muted);font-size:13px;margin:0 0 20px}
  .btn{display:block;text-align:center;background:var(--accent);color:#fff;text-decoration:none;
       padding:12px;border-radius:12px;font-weight:600;font-size:14px}
  .meta{color:var(--muted);font-size:12px;margin:10px 0 0}
  .notes{margin:18px 0 0;padding:14px;background:#F5F4F1;border-radius:12px;font-size:12.5px;
         line-height:1.6;white-space:pre-wrap;color:var(--muted);max-height:240px;overflow:auto}
  .muted{color:var(--muted);font-size:13px}
  footer{margin-top:18px;color:var(--muted);font-size:11.5px;text-align:center}
</style></head>
<body><div class="card">
  <h1>拾账</h1>
  <p class="sub">把月预算拆成每日额度，结余攒成娱乐池的本地记账 App</p>
  ${link}
  <p class="meta">${latest ? `${escapeHtml(latest.tag || '')} · ${sizeText}` : ''}</p>
  ${notes}
  <footer>下载后需要允许「安装未知应用」。数据全在本机，不联网。</footer>
</div></body></html>`
}

function escapeHtml(s) {
  return String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]))
}
