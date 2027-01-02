import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { parse, compileScript } from 'vue/compiler-sfc'

const source = file => readFileSync(new URL('../src/' + file, import.meta.url), 'utf8')
const uri = js => 'data:text/javascript;base64,' + Buffer.from(js).toString('base64')
const stub = uri(`
  export default {BASE_URL: ''}
  export const t = k => k, useRouter = () => ({}), useToast = () => ({})
  export const NButton='button', NCard='section', NSkeleton='span', PageShell='div', AmbientBackdrop='i'
  export const NOTIFICATION_SYNC_EVENT='badge', subscribeNotifications=()=>({close(){}})
  export const fetchNotifications = (...args) => globalThis.inbox(...args)
  export const markNotificationsRead = () => {throw Error()}
  export const DEFAULT_LOCALE='zh-CN', LOCALE_ENTRIES=[]
  export const patchUser = value => globalThis.updated.push(value)
`)
function load(code) {
  return import(uri(code.replace(/from ['"]([^'"]+)['"]/g, (_, name) =>
    'from "' + (name.endsWith('/sessionGuard.js') ? new URL('../src/utils/sessionGuard.js', import.meta.url).href : name.endsWith('/requestDeadline.js') ? new URL('../src/utils/requestDeadline.js', import.meta.url).href : name === 'vue' ? import.meta.resolve('vue') : stub) + '"')))
}
globalThis.window = new EventTarget()
let identity = 'A'
globalThis.localStorage = { getItem: () => identity }

test('登录入口：403 后可重试，保留原页面，连点只发一次', async () => {
  const calls = [], redirects = []
  window.location = { origin:'https://test.invalid', pathname:'/vip', search:'?a=1',hash:'#plans',assign:u=>redirects.push(u) }
  globalThis.fetch = async (url, options) => {
    calls.push([url,options])
    return calls.length === 1 ? new Response('internal', {status:403}) :
      Response.json({success:true,data:{url:'https://auth.invalid/login'}})
  }
  const { useAuthDialog } = await load(source('composables/useAuthDialog.js'))
  const auth = useAuthDialog()
  await Promise.all([auth.openAuthDialog(),auth.openAuthDialog()])
  assert.equal(calls.length,1)
  assert.equal(auth.authFailed.value,true)
  assert.equal(auth.redirecting.value,false)
  assert.deepEqual(redirects,[])
  window.location.pathname = '/'
  await auth.retryLogin()
  assert.equal(calls[1][1].method,'POST')
  assert.equal(calls[1][0],'/api/user/sso/login-entry')
  assert.equal(JSON.parse(calls[1][1].body).returnTo,'/vip?a=1#plans')
  assert.equal(auth.authFailed.value,false)
  assert.deepEqual(redirects,['https://auth.invalid/login'])
})

test('法律正文：403、HTML 回退不能当正文；重试后可选择语言', async () => {
  const api = await load(source('api/legal.js'))
  for (const status of [403,200]) {
    globalThis.fetch = async () => new Response('<html>internal</html>',{status,headers:{'content-type':'text/html'}})
    await assert.rejects(api.fetchLegalDocuments(),e=>e.status===status && !e.message.includes('internal'))
  }
  globalThis.fetch = async () => Response.json({success:true,data:{privacyPolicy:{translations:{en:{content:'sample'}}}}})
  const data = await api.fetchLegalDocuments()
  assert.equal(api.selectLegalTranslation(data.privacyPolicy,'en').translation.content,'sample')
})

test('通知组件：失败、重试为空、迟到的 A 消息及实时推送不能污染 B', async () => {
  identity = 'A'
  const {descriptor} = parse(source('views/NotificationsView.vue'))
  const view = (await load(compileScript(descriptor,{id:'notice'}).content)).default
  let state
  await renderToString(createSSRApp({...view, setup(props,ctx) {
    state = view.setup(props,ctx)
    return () => null
  }}))
  globalThis.inbox = async () => {throw Error('403')}
  await state.loadFirstPage()
  assert.equal(state.failed.value,true)
  assert.equal(state.loading.value,false)
  globalThis.inbox = async () => ({items:[]})
  await state.loadFirstPage()
  assert.equal(state.failed.value,false)
  assert.equal(state.isEmpty.value,true)
  let done
  globalThis.inbox = () => new Promise(resolve=>{done=resolve})
  const pending = state.loadFirstPage()
  identity = 'B'
  done({items:[{id:1,title:'A'}],unread:1})
  await pending
  state.handleStreamMessage({id:2})
  assert.deepEqual(state.items.value,[])
  assert.equal(state.unread.value,0)
})

test('会员同步：账号切换后不再应用上一账号的会员标记', async () => {
  globalThis.updated = []
  identity = 'A'
  const api = await load(source('utils/userVip.js'))
  globalThis.fetch = async () => Response.json({success:true,isVip:true})
  const pending = api.syncUserVipFromPlaylistsApi()
  identity = 'B'
  await pending
  assert.equal(updated.length,0)
  await api.syncUserVipFromPlaylistsApi()
  assert.equal(updated.length,1)
})

test('六语言新增操作文案齐全，客户端回跳保留名称参数', async () => {
  for (const lang of ['zh-CN','zh-HK','zh-TW','ja','ko','en']) {
    const {default: messages} = await import('../src/i18n/locales/'+lang+'.js')
    assert.equal(Object.keys(messages.m07).length,9)
    assert.match(messages.m07.returning,/\{client\}/)
    assert.ok(Object.values(messages.m07).every(value=>value.trim()))
  }
})

test('通知代理把 HTML 当作 200 返回时应报告失败，合法空列表正常返回', async () => {
  const api = await load(source('api/notifications.js'))
  globalThis.fetch = async () => new Response('<html>not json</html>')
  await assert.rejects(api.fetchNotifications())
  globalThis.fetch = async () => Response.json({success:true,data:{items:[]}})
  assert.deepEqual((await api.fetchNotifications()).items,[])
})

test('会员价格拒绝访问或结构错误不能冒充空套餐', async () => {
  const api = await load(source('api/vipPricing.js'))
  for (const response of [Response.json({success:true,data:[]},{status:403}), Response.json({success:true,data:{}})]) {
    globalThis.fetch = async () => response
    await assert.rejects(api.fetchVipPricing())
  }
  globalThis.fetch = async () => Response.json({success:true,data:[]})
  assert.deepEqual(await api.fetchVipPricing(),[])
})

test('旧 WebView 没有原生 timeout 也能登录，直接登录页不会循环回跳', async () => {
  const original = AbortSignal.timeout
  const sent = []
  window.location = { origin:'https://test.invalid', pathname:'/login', search:'', hash:'', assign() {} }
  globalThis.fetch = async (_, options) => {
    sent.push(JSON.parse(options.body).returnTo)
    return Response.json({ success:true, data:{url:'https://auth.invalid/login'} })
  }
  try {
    AbortSignal.timeout = undefined
    const { openAuthDialog } = await load(source('composables/useAuthDialog.js'))
    await openAuthDialog()
    await openAuthDialog('login', '/detail/4855?comments=1#top')
    await openAuthDialog('login', '//outside.invalid')
    assert.deepEqual(sent, ['/', '/detail/4855?comments=1#top', '/'])
  } finally { AbortSignal.timeout = original }
})

test('旧浏览器的截止时间会中断慢请求，已完成请求清理计时器', async () => {
  const { requestDeadline } = await import('../src/utils/requestDeadline.js')
  const slow = requestDeadline(5)
  const done = requestDeadline(5)
  done.dispose()
  await new Promise(resolve => setTimeout(resolve,20))
  assert.equal(slow.signal.aborted,true)
  assert.equal(done.signal.aborted,false)
})

test('会员同步：提示已切到 B 而本地令牌仍为 A 时不应用旧会员数据', async t => {
  const api = await load(source('utils/userVip.js'))
  const previousIdentity = identity
  t.after(() => { identity = previousIdentity })
  identity = 'A'
  let hint = 'A'
  // 只读模拟浏览器提供的会话提示，测试不写入 Cookie。
  globalThis.document = { get cookie() { return 'nekoauth_session_hint=' + hint } }
  t.after(() => { delete globalThis.document })
  globalThis.updated = []
  const fetchVip = t.mock.method(globalThis, 'fetch', async () =>
    Response.json({ success: true, isVip: true }))
  const pending = api.syncUserVipFromPlaylistsApi()
  assert.equal(fetchVip.mock.calls[0].arguments[1].headers.Authorization, 'A')
  hint = 'B'
  await pending
  assert.equal(updated.length, 0)

  hint = 'A'
  await api.syncUserVipFromPlaylistsApi()
  assert.deepEqual(updated, [{ isVip: true, vipExpiresAt: null }])
})

test('会员同步：慢请求不能覆盖后发请求已确认的普通用户状态', async t => {
  const api = await load(source('utils/userVip.js'))
  const first = Promise.withResolvers()
  const previous = identity
  identity = 'A'
  t.after(() => { identity = previous })
  globalThis.updated = []
  let calls = 0
  t.mock.method(globalThis, 'fetch', async () => ++calls === 1 ? first.promise :
    Response.json({ success: true, isVip: false }))
  const slow = api.syncUserVipFromPlaylistsApi()
  await api.syncUserVipFromPlaylistsApi()
  first.resolve(Response.json({ success: true, isVip: true, vipExpiresAt: 'old' }))
  await slow
  assert.deepEqual(updated, [{ isVip: false, vipExpiresAt: null }])
})

test('歌单页与顶栏共享会员更新顺序，换号后旧响应失效', async t => {
  const api = await load(source('utils/userVip.js'))
  const previous = identity
  identity = 'A'
  let hint = 'A'
  globalThis.document = { get cookie() { return 'nekoauth_session_hint=' + hint } }
  t.after(() => { identity = previous; delete globalThis.document })
  globalThis.updated = []
  const oldPage = api.beginPlaylistRead(identity)
  t.mock.method(globalThis, 'fetch', async () => Response.json({ success: true, isVip: true }))
  await api.syncUserVipFromPlaylistsApi()
  oldPage.applyVip({ success: true, isVip: false })
  const page = api.beginPlaylistRead(identity)
  assert.equal(page.isCurrent(), true)
  hint = 'B'
  assert.equal(page.isCurrent(), false)
  page.applyVip({ success: true, isVip: false })
  assert.deepEqual(updated, [{ isVip: true, vipExpiresAt: null }])
})

test('会员同步：失败响应不抢占有效请求的顺序，同一响应只生效一次', async () => {
  const api = await load(source('utils/userVip.js'))
  globalThis.updated = []
  const first = api.beginPlaylistRead(identity)
  api.beginPlaylistRead(identity).applyVip({ success: false, isVip: true })
  first.applyVip({ success: true, isVip: false })
  first.applyVip({ success: true, isVip: true })
  assert.deepEqual(updated, [{ isVip: false, vipExpiresAt: null }])
})
