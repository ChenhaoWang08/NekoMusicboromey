import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

// 运行实际协议解析器，所有传输都由内存流提供。
async function api(name) {
  const src = readFileSync(new URL('../src/api/' + name + '.js', import.meta.url), 'utf8')
    .replace(/^import API_CONFIG .*$/m, "const API_CONFIG = {BASE_URL:'https://test.invalid'}")
    .replace(/^import .*i18n.*$/m, 'const t = key => key')
  return import('data:text/javascript;base64,' + Buffer.from(src).toString('base64'))
}
const {requestStemSeparation} = await api('stemSeparation')
const {downloadVideoRenderFile} = await api('videoRender')

test('分离流支持跨包中文、排队、分片与缓存直出', async () => {
  for (const cached of [true,false]) {
    const events = []
    const frames = (cached ? '' : 'event: queued\r\ndata: {"message":"等待"}\r\n\r\nevent: chunk\ndata: {"index":0}\n\n') +
      'event: done\ndata: {"vocalsUrl":"/v","accompanimentUrl":"https://test.invalid/a"}\n\n'
    const body = new ReadableStream({start(c) {
      for (const byte of new TextEncoder().encode(frames)) c.enqueue(Uint8Array.of(byte))
    }})
    globalThis.fetch = async () => new Response(body)
    const data = await requestStemSeparation(1,{onProgress:(event,d)=>events.push(d.message || event)})
    assert.deepEqual(events,cached ? ['done'] : ['等待','chunk','done'])
    assert.equal(data.vocalsUrl,'https://test.invalid/v')
    assert.equal(data.accompanimentUrl,'https://test.invalid/a')
    assert.equal(body.locked,false)
  }
})

test('分离拒绝、错误、截断和缺轨不判成功，释放读取锁', async () => {
  globalThis.fetch = async () => new Response('{"message":"VIP"}',{status:403})
  await assert.rejects(requestStemSeparation(1),/VIP/)
  for (const [text,error] of [['event: error\ndata: {"message":"失败"}\n\n',/失败/],
    ['event: done\ndata: {',/interrupted/],['event: done\ndata: {"vocalsUrl":"/v"}\n\n',/url_missing/]]) {
    const res = new Response(text)
    globalThis.fetch = async () => res
    await assert.rejects(requestStemSeparation(1),error)
    assert.equal(res.body.locked,false)
  }
})

test('成片仅在当前身份有效时触发下载', async () => {
  let clicks = 0
  globalThis.window = {URL}
  globalThis.document = {body:{appendChild(){},removeChild(){}},createElement:()=>({click(){clicks++}})}
  globalThis.fetch = async () => new Response('fixture', {headers:{'Content-Type':'video/mp4'}})
  await downloadVideoRenderFile('sample','demo.mp4',()=>false)
  assert.equal(clicks,0)
  await downloadVideoRenderFile('sample','demo.mp4',()=>true)
  assert.equal(clicks,1)
})

test('纯音乐 422 及事件流拒绝不作为人声轨', async () => {
  globalThis.fetch = async () => new Response('{}', { status: 422 })
  assert.deepEqual(await requestStemSeparation(1), { instrumental: true })
  globalThis.fetch = async () => new Response('event: error\ndata: {"code":"instrumental"}\n\n')
  assert.deepEqual(await requestStemSeparation(1), { instrumental: true })
})

test('登录页、错误 JSON、空文件和部分响应不能保存为成片', async () => {
  const headers = {'Content-Type':'video/mp4'}
  for (const res of [
    new Response('<html>login</html>', {headers:{'Content-Type':'text/html'}}),
    Response.json({success:false}), new Response('', {headers}),
    new Response('partial', {status:206, headers}), new Response('{}', {status:403})
  ]) {
    globalThis.fetch = async () => res
    await assert.rejects(downloadVideoRenderFile('sample'), /api.downloadFailed/)
  }
})

test('播放地址拒绝错误载荷，保留同源路径、CDN 签名及 HTTP 错误状态', async () => {
  const {resolveMediaUrl} = await api('../utils/mediaUrl')
  for (const url of ['/media/music/5?x=%2B', 'https://cdn.example.test/a?x=%2B']) {
    globalThis.fetch = async () => Response.json({success:true,data:{url}})
    assert.equal(await resolveMediaUrl(5), url.startsWith('/') ? 'https://test.invalid'+url : url)
  }
  for (const [success,url] of [[false,'/media/music/5'],[true,'//bad.test'],[true,'javascript:x'],[true,42],[true,'https://user:pass@example.test']]) {
    globalThis.fetch = async () => Response.json({success,data:{url}})
    await assert.rejects(resolveMediaUrl(5), /api.playUrlMissing/)
  }
  for (const status of [401,403,429]) {
    globalThis.fetch = async () => new Response(null, {status})
    await assert.rejects(resolveMediaUrl(5), {status})
  }
})
