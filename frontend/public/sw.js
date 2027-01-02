// 仅安装时写入匿名公共资源。页面确认 SKIP_WAITING 后接管，保留上一版分块。
const CACHE_VERSION = /* __CACHE_VERSION__ */ 'v1'
const CORE_CACHE = `neko-core-${CACHE_VERSION}`
const SHELL_SHA256 = /* __SHELL_SHA256__ */ ''

/** 构建时注入：本次产物的带哈希资源（/assets/xxx），用于离线首屏 */
const BUILD_ASSETS = /* __PRECACHE_MANIFEST__ */ []

/** 预缓存清单：应用外壳 + 安装所需资源 + 本次构建的哈希资源 */
const CORE_ASSETS = [
  '/',
  '/manifest.webmanifest',
  '/favicon.ico',
  '/logo.svg',
  '/apple-touch-icon.png',
  '/icons/icon-192.png',
  '/icons/icon-512.png',
  '/icons/icon-maskable-192.png',
  '/icons/icon-maskable-512.png',
].concat(BUILD_ASSETS)

/** 永不拦截的路径前缀 / 精确路径 */
const BYPASS_PREFIXES = ['/sso/', '/media/', '/api/', '/loser/', '/update/', '/.well-known/']
const BYPASS_PATHS = ['/version', '/sw.js']

const OFFLINE_HTML = `<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, viewport-fit=cover">
<meta name="theme-color" content="#04090b">
<title>离线 · Neko歌姬计划</title>
<style>
  html,body{margin:0;height:100%;background:#04090b;color:rgba(255,255,255,.9);
    font-family:'PingFang SC','Microsoft YaHei',system-ui,sans-serif}
  .wrap{height:100%;display:grid;place-items:center;text-align:center;padding:24px;box-sizing:border-box}
  .logo{width:96px;height:96px;border-radius:22px}
  h1{font-size:1.15rem;margin:16px 0 6px}
  p{margin:0;color:rgba(255,255,255,.55);font-size:.9rem;line-height:1.6}
</style></head>
<body><div class="wrap"><div>
  <img class="logo" src="/icons/icon-192.png" alt="">
  <h1>当前处于离线状态</h1>
  <p>网络恢复后即可继续搜索与播放。<br>已缓存的页面仍可访问。</p>
</div></div></body></html>`

const OLD_CORE = /^neko-core-(?:v1|[a-f0-9]{8}|[a-f0-9]{16})$/
const OLD_RUNTIME = /^neko-runtime-(?:v1|[a-f0-9]{8})$/
const CHUNK = /^\/assets\/[\w/-]+-[\w-]{8,}\.(?:js|css|woff2?|svg|png|webp)$/

function shouldBypass(url, request) {
  if (url.origin !== self.location.origin || BYPASS_PATHS.includes(url.pathname)) return true
  if (BYPASS_PREFIXES.some(prefix => url.pathname.startsWith(prefix) || url.pathname === prefix.slice(0, -1))) return true
  return request.headers.has('range') || request.headers.has('authorization') || request.cache === 'no-store'
}

function publicResponse(path, response) {
  if (!response || response.status !== 200 || response.type !== 'basic' || response.redirected) return false
  if (response.url !== self.location.origin + path) return false
  if (/\b(private|no-store)\b/i.test(response.headers.get('Cache-Control') || '')) return false
  if (/cookie|authorization|\*/i.test(response.headers.get('Vary') || '')) return false
  const mime = response.headers.get('Content-Type')?.split(';')[0].trim().toLowerCase()
  if (path === '/') return mime === 'text/html'
  if (path.endsWith('.js')) return /^(application|text)\/(java|ecma)script$/.test(mime)
  if (path.endsWith('.css')) return mime === 'text/css'
  return !!mime && mime !== 'text/html'
}

async function precache(path, cache) {
  const response = await fetch(new Request(path, { cache: 'reload', credentials: 'omit', redirect: 'error' }))
  if (!publicResponse(path, response)) throw new Error('预缓存响应无效 ' + path)
  if (path === '/') {
    const digest = await crypto.subtle.digest('SHA-256', await response.clone().arrayBuffer())
    const hex = Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, '0')).join('')
    if (hex !== SHELL_SHA256) throw new Error('首页与构建版本不符')
  }
  await cache.put(path, response)
}

async function install() {
  const cache = await caches.open(CORE_CACHE)
  await Promise.all(CORE_ASSETS.slice(1).map(async path => {
    try {
      await precache(path, cache)
    } catch (error) {
      // 非必需图标缺失时不阻止升级，脚本和样式不完整则保留现有版本。
      if (BUILD_ASSETS.includes(path)) throw error
    }
  }))
  // 首页最后写入，作为本轮资源已备齐的标记。
  await precache('/', cache)
}

self.addEventListener('install', event => event.waitUntil(install()))

async function previousCaches() {
  return (await caches.keys()).filter(key => OLD_CORE.test(key) && key !== CORE_CACHE)
}

async function activate() {
  const previous = await previousCaches()
  // 中断的安装也可能留下同名前缀的空缓存，不能让它挤掉正在使用的旧版。
  let last
  for (const name of previous) {
    if (await (await caches.open(name)).match('/')) last = name
  }
  for (const key of await caches.keys()) {
    if (OLD_RUNTIME.test(key) || (previous.includes(key) && key !== last)) await caches.delete(key)
  }
  if (last) {
    const old = await caches.open(last)
    for (const request of await old.keys()) {
      const url = new URL(request.url)
      if (url.origin !== self.location.origin || url.search || !CHUNK.test(url.pathname) ||
          !publicResponse(url.pathname, await old.match(request))) await old.delete(request)
    }
  }
  await self.clients.claim()
}

self.addEventListener('activate', event => event.waitUntil(activate()))
self.addEventListener('message', event => {
  if (event.data?.type === 'SKIP_WAITING') self.skipWaiting()
})

// 仅网络异常才读取公共壳。保留服务端的重定向和所有 HTTP 错误。
async function networkFirst(request, fallback) {
  try {
    return await fetch(request)
  } catch (error) {
    const cached = await (await caches.open(CORE_CACHE)).match(fallback)
    if (cached) return cached
    if (fallback !== '/') throw error
    return new Response(OFFLINE_HTML, { headers: { 'Content-Type': 'text/html; charset=UTF-8' } })
  }
}

async function chunk(request, path) {
  const cached = await (await caches.open(CORE_CACHE)).match(request)
  if (cached && publicResponse(path, cached)) return cached
  for (const name of await previousCaches()) {
    const old = await (await caches.open(name)).match(request)
    if (publicResponse(path, old)) return old
  }
  return fetch(request)
}

self.addEventListener('fetch', event => {
  const request = event.request
  if (request.method !== 'GET') return
  const url = new URL(request.url)
  if (shouldBypass(url, request)) return
  const path = url.pathname
  if (path.startsWith('/assets/')) {
    if (!url.search && (BUILD_ASSETS.includes(path) || CHUNK.test(path))) event.respondWith(chunk(request, path))
  } else if (request.mode === 'navigate') {
    event.respondWith(networkFirst(request, '/'))
  } else if (!url.search && path !== '/' && CORE_ASSETS.includes(path)) {
    event.respondWith(networkFirst(request, path))
  }
})
