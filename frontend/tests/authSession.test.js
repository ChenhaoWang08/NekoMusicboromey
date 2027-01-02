import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { runInNewContext } from 'node:vm'
import { requestDeadline } from '../src/utils/requestDeadline.js'

// 每个窗口单独执行真实的会话函数，只共享模拟浏览器存储和提示 Cookie。
const file = path => new URL('../src/' + path, import.meta.url)
const source = path => readFileSync(file(path), 'utf8')
const main = source('main.js')
const header = source('layouts/SiteHeader.vue')
const guard = source('utils/sessionGuard.js').replaceAll('export ', '')
const script = [
  guard,
  main.slice(main.indexOf('const SHARED_SESSION_TOKEN_PREFIX'), main.indexOf('/**',main.indexOf('const SHARED_SESSION_TOKEN_PREFIX'))),
  main.slice(main.indexOf('function clearLocalSession'),main.indexOf('async function bootstrap')),
  header.slice(header.indexOf('async function logout('),header.indexOf('function handleClickOutside')),
  '({ logout, syncSharedSsoLogin, validateSharedSession, refreshSharedSessionIfVisible })'
].join('\n')
function browser() {
  const data = new Map([['userToken','nekosso_A'],['nekoAuthSessionHint','A']])
  const document = { visibilityState:'visible', cookie:'nekoauth_session_hint=A' }
  const warnings = []
  const localStorage = {getItem:k=>data.get(k) ?? null,setItem:(k,v)=>data.set(k,String(v)),removeItem:k=>data.delete(k)}
  const shared = {
    document, localStorage, sessionStorage: {removeItem(){}}, requestDeadline, API_CONFIG:{BASE_URL:''},
    getToken:()=>localStorage.getItem('userToken'), StorageEvent:class {}, showLocalLogout:{}, router:{push(){}},
    beginLocalLibraryLogout:()=>({}), finishLocalLibraryLogout:async()=>true, refreshLocalLibraryIdentity(){},
    window:{dispatchEvent(){},alert:m=>warnings.push(m)}, logoutLabel:zh=>zh, t:k=>k,
    logoutUserGlobally:async()=>false, clearUser(){},setUser(){},
    fetch:async()=>Response.json({success:true,data:{token:'nekosso_A',user:{id:1,isVip:true}}})
  }
  return {data,document,warnings,tab:(options={})=>runInNewContext(script,{...shared,...options})}
}

test('退出请求未完成及失败后，另一标签聚焦和刷新不能重新兑换同一会话', async()=>{
  const {tab,data,warnings}=browser()
  const task=Promise.withResolvers()
  const other=tab()
  const logout=tab({logoutUserGlobally:()=>task.promise}).logout()
  await other.refreshSharedSessionIfVisible()
  assert.equal(data.has('userToken'),false)
  task.resolve(false)
  await logout
  await tab().syncSharedSsoLogin()
  assert.equal(data.has('userToken'),false)
  assert.equal(warnings.length,1)
})

test('服务器退出失败后可接受新的共享身份，旧账号权益不回填',async()=>{
  const {tab,document,data}=browser()
  await tab().logout()
  document.cookie='nekoauth_session_hint=B'
  let profile
  await tab({setUser:u=>{profile=u},fetch:async()=>Response.json({success:true,data:{token:'nekosso_B',user:{id:2,isVip:false}}})}).syncSharedSsoLogin()
  assert.equal(data.get('userToken'),'nekosso_B')
  assert.equal(profile.isVip,false)
})

test('撤销成功并清除提示后保持退出，新会话正常接续',async()=>{
  const {tab,document,data,warnings}=browser()
  await tab({logoutUserGlobally:async()=>{document.cookie='';return true}}).logout()
  assert.equal(warnings.length,0)
  assert.equal(data.has('userToken'),false)
  document.cookie='nekoauth_session_hint=C'
  assert.equal(await tab().syncSharedSsoLogin(),true)
})

test('退出期间已经发出的共享兑换，迟到时也不能复活账号',async()=>{
  const {tab,data}=browser()
  data.delete('userToken')
  const request=tab().syncSharedSsoLogin()
  data.set('userToken','nekosso_A')
  await tab().logout()
  assert.equal(await request,false)
  assert.equal(data.has('userToken'),false)
})

test('全局退出必须收到业务成功，超时、错误页和业务拒绝均未确认', async()=>{
  const src=source('api/session.js').split('export async function logoutUserGlobally')[1]
  for (const [response,expected] of [[Response.json({success:true}),true],[Response.json({success:false}),false],[new Response('<html>'),false],[null,false]]) {
    const logout=runInNewContext('(async function logoutUserGlobally'+src+')',{
      window:{},API_CONFIG:{BASE_URL:''},requestDeadline:()=>requestDeadline(5),
      fetch:(_,options)=>response || new Promise((_,reject)=>options.signal.addEventListener('abort',reject))
    })
    assert.equal(await logout('fixture'),expected)
  }
})
test('账号提示在资料请求期间变化，旧响应不再更新昵称或会员状态',async()=>{
  const {tab,document}=browser()
  let changes=0
  const task=tab({setUser:()=>changes++}).validateSharedSession()
  document.cookie='nekoauth_session_hint=B'
  await task
  assert.equal(changes,0)
})
test('共享提示换号且新身份兑换断网时不再持有旧共享令牌',async()=>{
  const {tab,data,document}=browser()
  document.cookie='nekoauth_session_hint=B'
  await tab({fetch:async()=>{ throw new TypeError() }}).refreshSharedSessionIfVisible()
  assert.equal(data.has('userToken'),false)
})

test('同源升级后保留旧 OIDC 和共享登录，资料暂不可用时不清凭据', async()=>{
  for (const token of ['legacy_A','nekosso_A']) {
    const {tab,data,document}=browser()
    data.set('userToken',token)
    if (token==='legacy_A') {
      document.cookie=''
      data.delete('nekoAuthSessionHint')
    }
    const before=[...data]
    await tab({fetch:async()=>new Response(null,{status:503})}).refreshSharedSessionIfVisible()
    assert.deepEqual([...data],before)
    let owner
    await tab({setUser:user=>{owner=user.id}}).refreshSharedSessionIfVisible()
    assert.equal(owner,1)
    assert.deepEqual([...data],before)
  }
})
