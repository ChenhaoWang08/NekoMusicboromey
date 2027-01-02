import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createHash, webcrypto } from 'node:crypto'
import { runInNewContext } from 'node:vm'

const origin = 'https://upgrade.invalid'
const asset = '/assets/index-ABCDEFGH.js'
const hash = createHash('sha256').update('shell').digest('hex')
const worker = readFileSync(new URL('../public/sw.js', import.meta.url), 'utf8')
  .replace("/* __SHELL_SHA256__ */ ''", JSON.stringify(hash))
  .replace('/* __PRECACHE_MANIFEST__ */ []', JSON.stringify([asset]))

function reply(path, body, headers = {}, status = 200, redirected = false) {
  const type = path.endsWith('.js') ? 'text/javascript' : path === '/' ? 'text/html' : 'image/png'
  return Object.defineProperties(new Response(body, {status, headers:{'Content-Type':type,...headers}}), {
    type:{value:'basic'}, url:{value:origin+path}, redirected:{value:redirected},
  })
}

// 在独立环境执行真正的事件处理器，模拟同源缓存跨版本保留。
function lab() {
  const events = {}, stores = new Map()
  const key = r => new URL(r.url || r, origin).href
  const caches = {
    keys:async()=>[...stores.keys()], delete:async name=>stores.delete(name),
    async open(name) {
      if (!stores.has(name)) stores.set(name,new Map())
      const data=stores.get(name)
      return {
        put:async(r,res)=>data.set(key(r),res),
        match:async r=>{const res=data.get(key(r));return res && reply(new URL(res.url).pathname,await res.clone().text(),res.headers,res.status,res.redirected)},
        keys:async()=>[...data.keys()].map(url=>new Request(url)),
        delete:async r=>data.delete(key(r)),
      }
    }
  }
  const net={ fetch:r=>reply(new URL(r.url).pathname,'shell') }
  runInNewContext(worker, {
    self:{location:{origin},clients:{claim(){}},addEventListener:(name,fn)=>{events[name]=fn}},
    URL, Response, crypto:webcrypto, caches, fetch:r=>net.fetch(r),
    Request:class extends Request {constructor(path,opts){super(key(path),opts)}},
  })
  function run(name,request) {
    let promise
    const accept=p=>{promise=p}
    events[name]({request,waitUntil:accept,respondWith:accept})
    return promise
  }
  const get=(path,mode='navigate',headers={})=>run('fetch',{url:key(path),headers:new Headers(headers),method:'GET',mode})
  return {run,get,net,caches}
}

test('普通导航、私人响应、跳转和错误均不能替换离线首页',async()=>{
  const {net,get,run}=lab()
  await run('install')
  for(const [headers,status,redirect] of [[{},200,false],[{'Cache-Control':'private, no-store'},200,false],[{},200,true],[{},403,false]]){
    net.fetch=()=>reply('/favorites','private',headers,status,redirect)
    assert.equal((await get('/favorites')).status,status)
    net.fetch=()=>{throw Error('offline')}
    assert.equal(await (await get('/')).text(),'shell')
  }
})

test('认证、媒体、接口、非清单资源和授权请求直接放行',()=>{
  const {get}=lab()
  for(const path of ['/sso/nekocore/callback?code=sample','/api/user/info','/media/cover/1','/loser/x','/version','/update/x','/sso','https://other.invalid/']) {
    assert.equal(get(path),undefined,path)
  }
  for(const path of ['/profile','/assets/webm/rain-r19-a.webm',asset+'?signature=sample']) assert.equal(get(path,'cors'),undefined)
  for(const headers of [{Range:'bytes=0-1'},{Authorization:'sample'}]) assert.equal(get(asset,'cors',headers),undefined)
})

test('安装仅用匿名请求，错误首页、私人首页和伪装成脚本的 HTML 均阻止更新',async()=>{
  for(const [path,body,headers] of [['/','wrong',{}],['/','shell',{'Cache-Control':'private'}],['/','shell',{'Cache-Control':'no-store'}],[asset,'html',{'Content-Type':'text/html'}]]){
    const {run,net}=lab()
    const seen=[]
    net.fetch=r=>{
      seen.push(r.credentials)
      const p=new URL(r.url).pathname
      return p===path?reply(p,body,headers):reply(p,'shell')
    }
    await assert.rejects(run('install'))
    assert.ok(seen.length && seen.every(x=>x==='omit'))
  }
})

test('升级保留旧标签的分块、清除旧壳且不碰其他缓存',async()=>{
  const {run,net,caches,get}=lab()
  const old=await caches.open('neko-core-74f2b212')
  const chunk='/assets/old-12345678.js'
  await old.put(chunk,reply(chunk,'old'))
  await old.put('/',reply('/','private'))
  await caches.open('neko-library')
  await caches.open('neko-core-00001234')
  await run('install')
  await run('activate')
  assert.ok((await caches.keys()).includes('neko-library'))
  assert.equal(await old.match('/'),undefined)
  net.fetch=()=>{throw Error('offline')}
  assert.equal(await (await get(chunk,'cors')).text(),'old')
  assert.equal(await (await get(asset,'cors')).text(),'shell')
})
