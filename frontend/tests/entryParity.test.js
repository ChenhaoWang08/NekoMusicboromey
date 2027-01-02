import {songLanguages, songLanguageCode} from '../src/config/songLanguages.js'
import {runInNewContext} from 'node:vm'
import {createMemoryHistory,createRouter} from 'vue-router'
import test from 'node:test'
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
import {createRenderer, nextTick, ref, h} from 'vue'
import {compileScript, parse} from 'vue/compiler-sfc'

const source = file => readFileSync(new URL('../src/' + file, import.meta.url),'utf8')
const uri = code => 'data:text/javascript;base64,' + Buffer.from(code).toString('base64')
const stub = uri(`
  export default {BASE_URL:'https://test.invalid'}
  export const t = key => key, useAuth = () => globalThis.auth, useToast = () => globalThis.toast
  export const avatarUrl = () => '', useAvatarVersion = () => 0, openAuthDialog = () => {}
  export const fetchComments = (...args) => globalThis.read(...args)
  export const postComment = (...args) => globalThis.post(...args)
  export const deleteComment = (...args) => globalThis.removeComment(...args)
`)
const load = code => import(uri(code.replace(/from ['"]([^'"]+)['"]/g, (_,id) =>
  'from "' + (id === 'vue' ? import.meta.resolve('vue') : stub) + '"')))
const api = await load(source('api/comments.js'))
const body = {musicId:1,page:1,comments:[],total:0,totalComments:0,hasMore:false}
globalThis.window = {confirm:()=>true}
globalThis.localStorage = {getItem:()=>globalThis.auth?.token.value}

test('评论拒绝 HTML、权限错误、错曲和错误写入回执，保留合法空列表',async()=>{
  globalThis.fetch = async()=>Response.json({success:true,data:body})
  assert.deepEqual(await api.fetchComments(1),body)
  for(const res of [new Response('html'),Response.json({success:true},{status:403}),
    Response.json({success:true,data:{...body,musicId:2}})]) {
    globalThis.fetch = async()=>res
    await assert.rejects(api.fetchComments(1))
  }
  globalThis.fetch = async()=>Response.json({success:true,data:{id:99}})
  await assert.rejects(api.postComment({musicId:1,content:'a'}))
  await assert.rejects(api.deleteComment(1))
  globalThis.fetch = async()=>Response.json({success:true,data:{id:1,musicId:1}})
  assert.equal((await api.postComment({musicId:1,content:'a'})).id,1)
  await api.deleteComment(1)
})

const tick = () => new Promise(resolve=>setImmediate(resolve))
async function comments(read) {
  globalThis.read = read
  globalThis.auth = {isLoggedIn:ref(true),token:ref('A')}
  globalThis.toast = {success(){},error(){}}
  const comp = (await load(compileScript(parse(source('components/CommentPanel.vue')).descriptor,{id:'comments'}).content)).default
  let panel
  const id = ref(1)
  const child = {...comp,setup(props,ctx){ panel = comp.setup(props,ctx);return ()=>null }}
  const renderer = createRenderer({createComment:()=>({}),insert(){},remove(){},parentNode(){},nextSibling(){}})
  const app = renderer.createApp({render:()=>h(child,{musicId:id.value})})
  app.mount({})
  return {panel,id,app}
}

test('切歌后先到的新评论不被旧响应覆盖，换号清空草稿',async()=>{
  let done
  const {panel,id,app} = await comments(song=>song===1 ? new Promise(r=>{done=r}) : {...body,comments:[{id:2}]})
  id.value=2
  await tick()
  done({...body,comments:[{id:1}]})
  await tick()
  assert.equal(panel.floors.value[0].id,2)
  panel.content.value='A'
  auth.token.value='B'
  await nextTick()
  assert.equal(panel.content.value,'')
  app.unmount()
})

test('评论连按仅提交一次，迟到的成功回执不清空新曲草稿',async()=>{
  const {panel,id,app} = await comments(async()=>body)
  let calls=0,done
  globalThis.post = ()=>{calls++;return new Promise(resolve=>{done=resolve})}
  panel.content.value='a'
  const pending=panel.submit()
  void panel.submit()
  assert.equal(calls,1)
  id.value=2
  await nextTick()
  panel.content.value='b'
  done()
  await pending
  assert.equal(panel.content.value,'b')
  app.unmount()
})

test('评论首次失败可重试，分页不可重入，删除需要权限且不可连点',async()=>{
  const {panel,app} = await comments(async()=>{throw Error('offline')})
  await tick()
  assert.equal(panel.loadFailed.value,true)
  let reads=0, deletes=0
  globalThis.read = async()=>({...body,comments:[{id:++reads}],hasMore:true})
  await panel.load()
  await Promise.all([panel.load(false),panel.load(false)])
  assert.deepEqual(panel.floors.value.map(x=>x.id),[1,2])
  globalThis.removeComment=async()=>{deletes++}
  await panel.remove({id:9,canDelete:false})
  await Promise.all([1,2].map(()=>panel.remove({id:1,canDelete:true})))
  assert.equal(deletes,1)
  app.unmount()
})

const section = (view,start,end) => {
  const src=source('views/'+view+'View.vue')
  const i=src.indexOf(start), j=src.indexOf(end,i)
  assert.ok(i>=0 && j>i)
  return src.slice(i,j)
}
function importer() {
  const state={TextDecoder,t:k=>k,toast:{error(){},success(){}},importProgress:ref({total:2,finished:0,failed:0,existed:0,imported:0}),
    importSummary:ref(null),importError:ref(''),importCurrent:ref(null),importFinishedIndexes:new Set()}
  runInNewContext(section('UserPlaylists','const handleImportEvent','onMounted(')+';this.run = stream => consumeSseStream(stream,handleImportEvent)',state)
  return state
}
function frames(events) {
  const data=events.map(([key,value])=>'event: '+key+'\r\ndata: '+JSON.stringify(value)+'\r\n\r\n').join('')
  return new ReadableStream({start(c){
    for(const byte of new TextEncoder().encode(data)) c.enqueue(Uint8Array.of(byte))
    c.close()
  }})
}
const summary={total:2,imported:1,existed:0,failed:1}
test('LX Music 分包、重复曲目事件与结束帧，只接受一次完成通知',async()=>{
  const state=importer()
  const track=['track',{index:1,status:'imported',title:'晴天'}]
  const body=frames([['start',{total:2}],track,track,['done',summary],['error',{message:'late'}]])
  await state.run(body)
  assert.equal(state.importSummary.value.imported,1)
  assert.equal(state.importError.value,'')
  assert.equal(body.locked,false)
})
test('LX Music 汇总数矛盾或先失败时不得显示成功',async()=>{
  for(const events of [[['done',{...summary,total:7}]],[['error',{message:'权限不足'}],['done',summary]]]){
    const state=importer()
    await state.run(frames(events))
    assert.equal(state.importSummary.value,null)
    assert.ok(state.importError.value)
  }
})
function report() {
  const state={owner:1,verifiedUser:()=>({id:1}),disposed:false,getToken:()=> 'A',isLoggedIn:ref(true),
    musicId:ref(1),submitting:ref(false),submittedId:ref(null),lines:ref([{text:'词',startSec:0,endSec:1}]),note:ref(''),
    Blob,requestDeadline:()=>({dispose(){}}),buildNekoDocument:()=>({}),API_CONFIG:{BASE_URL:''},t:k=>k,
    draftKey:ref('draft'),removed:0,login:0,openLogin(){state.login++},toast:{error(){}},
    window:{localStorage:{removeItem(){state.removed++}}}}
  runInNewContext(section('LyricsReport','async function submitReport()', '</script>'),state)
  return state
}
test('歌词报错丢失回执不清除草稿，重试成功才清除',async()=>{
  const s=report()
  s.fetch=async()=>Response.json({success:true,data:{}})
  await s.submitReport()
  assert.equal(s.removed,0)
  s.fetch=async()=>Response.json({success:true,data:{id:7,status:'pending'}})
  await s.submitReport()
  assert.equal(s.submittedId.value,7)
  assert.equal(s.removed,1)
})
test('歌词报错换号后旧 401 不干扰新用户',async()=>{
  const s=report()
  s.fetch=async()=>{s.getToken=()=> 'B';return new Response('',{status:401})}
  await s.submitReport()
  assert.equal(s.login,0)
  assert.equal(s.removed,0)
})

test('下载四入口共用校验，拒绝假成功、片段和旧身份，按真实格式命名',async()=>{
  for(const name of ['Latest','Ranking','SearchResults','Player']) {
    assert.match(source('views/'+name+'View.vue'),/=> downloadTrack\(/)
  }
  const calls=[]
  const state={pending:new Set(),previewSite:false,downloadTicket:()=>1,downloadStillCurrent:()=>true,
    t:k=>k,resolveMediaUrl:async()=>'/mock',URL,document:{body:{appendChild(){}},createElement:()=>({remove(){},click(){calls.push(this.download)}})},
    rememberDownload(){calls.push('record')}}
  const code=source('utils/trackDownload.js').replace(/^import .*$/gm,'').replace('export async','async')
  runInNewContext(code,state)
  const go=()=>state.downloadTrack({id:1,title:'A'},toast)
  let count=0
  state.fetch=async()=>{count++;return new Response('fixture',{headers:{'Content-Type':'audio/flac'}})}
  await Promise.all([go(),go()])
  assert.deepEqual(calls,['A.flac','record'])
  assert.equal(count,1)
  state.previewSite=true
  await go()
  assert.equal(count,1)
  state.previewSite=false
  for(const status of [403,206,200]){
    state.fetch=async()=>new Response('error',{status,headers:{'Content-Type':status===200?'text/html':'audio/mpeg'}})
    await go()
  }
  state.fetch=async()=>{state.downloadStillCurrent=()=>false;return new Response('x',{headers:{'Content-Type':'audio/flac'}})}
  await go()
  assert.equal(calls.length,2)
})

test('一起听只在有效链接自动唤起，离开或手动点击取消待执行的自动回跳',()=>{
  for(const action of ['invalid','exit','manual','auto','embedded']){
    let task,mount,exit
    const calls=[]
    const state={ref,computed:fn=>({get value(){return fn()}}),onMounted:f=>{mount=f},onBeforeUnmount:f=>{exit=f},
      useRoute:()=>({params:{token:action==='invalid'?'?':'sample_room'}}),detectInAppBrowser:()=>action==='embedded',
      tryOpenTogetherInApp:(_,options)=>calls.push(options.force),URL,
      window:{location:{href:'https://test.invalid/'},setTimeout(f){task=f;return 1},clearTimeout(){task=null}}}
    runInNewContext(section('TogetherLaunch','const route =','</script>'),state)
    mount()
    if(action==='exit') exit()
    if(action==='manual') state.openApp()
    task?.()
    assert.deepEqual(calls,action==='manual'?[true]:action==='auto'?[false]:[])
  }
})


function routes() {
  const src=source('router/index.js')
  const code=src.slice(src.indexOf('const adminGuard'),src.indexOf('// 全局路由守卫'))
    .replace('import.meta.env.BASE_URL',"'/'").replace(/\(\) => import\('[^']+'\)/g,'{}')
  const state={SITE_ORIGIN:'https://test.invalid',createRouter,createWebHistory:createMemoryHistory,createScrollRestorer:()=>undefined,
    window:{},openAuthDialog:()=>{},refreshAdminIdentity:()=>state.role}
  runInNewContext(code+';this.router=router',state)
  return state
}

test('历史分享、导入别名、页脚和未知路径在重新创建路由后仍可解析',async()=>{
  for(const path of ['/detail/4855?comments=1','/detail/1?videoJob=sample','/playlist/7','/together/sample_room',
    '/lyrics-report/4855','/search?q=5%3A20','/playlists?import=lxmc','/tools-lyr','/privacy','/terms','/about','/download','/lxmc','/luoxue-music']){
    const {router}=routes()
    await router.push(path)
    const route=router.currentRoute.value
    assert.notEqual(route.name,'not-found')
    assert.equal(routes().router.resolve(route.fullPath).fullPath,path)
  }
  assert.equal(routes().router.resolve('/missing-page').name,'not-found')
})

test('管理路由区分未登录、权限不足、允许访问，保留原地址',async()=>{
  for(const role of ['anonymous','forbidden','admin']){
    const state=routes()
    state.role=role
    const path='/admin/plugin/demo?tab=info'
    await state.router.push(path)
    const route=state.router.currentRoute.value
    if(role==='admin') assert.equal(route.fullPath,path)
    else {
      assert.equal(route.path,'/admin/login')
      assert.equal(route.query.returnTo,path)
      assert.equal(route.query.denied,role==='forbidden'?'1':undefined)
    }
  }
})

test('服务工作线程不把 API、导入、媒体和范围请求回退到网页',()=>{
  const src=source('../public/sw.js')
  const state={self:{location:{origin:'https://test.invalid'}}}
  runInNewContext(src.match(/^const BYPASS_.*$/gm).join('\n')+'\n'+src.match(/function shouldBypass[^]*?\n}/)[0],state)
  for(const path of ['/api/missing','/loser/lxmc/pull','/media/music/1','/version']){
    assert.equal(state.shouldBypass(new URL(path,state.self.location.origin),{headers:new Headers()}),true)
  }
  assert.equal(state.shouldBypass(new URL('https://test.invalid/other'),{headers:new Headers({range:'bytes=0-1'})}),true)
})

test('上传成功后返回首页，拒绝、HTML、断网和换号不能误报成功',async()=>{
  for(const mode of ['ok','denied','html','offline','switch']){
    let owner='A', redirected=false
    const messages=[]
    const state={ref,FormData,t:k=>k,disposed:false,uploading:ref(false),uploadProgress:ref(0),
      musicFile:ref(new Blob(['test'])),coverFile:ref(null),lyricsFile:ref(null),API_CONFIG:{BASE_URL:''},
      formData:ref({title:'test',artist:'test',language:'yue'}),localStorage:{getItem:()=>owner},
      router:{push:path=>{redirected=path}},setTimeout:f=>f(),showUploadNotice:kind=>messages.push(kind),
      uploadWithProgress:async(url,form)=>{
        assert.equal(form.get('language'),'yue')
        if(mode==='offline') throw Error()
        if(mode==='switch') owner='B'
        return {status:mode==='denied'?403:200,responseText:mode==='html'?'<html>':'{"success":true}'}
      }}
    runInNewContext(section('UploadMusic','const handleSubmit =','</script>')+';this.run=handleSubmit',state)
    await state.run()
    assert.equal(redirected,mode==='ok'?'/':false)
    assert.deepEqual(messages,mode==='switch'?[]:[mode==='ok'?'success':'error'])
    assert.equal(state.uploading.value,false)
  }
})

test('输入法确认与长按不提交，数字、错拼和特殊字符查询原样保留',()=>{
  const src=source('layouts/SiteHeader.vue')
  const queries=[]
  const state={searchQuery:ref(''),activeIndex:ref(-1),cancelSuggestions(){},router:{push:to=>queries.push(to.query.q)}}
  runInNewContext(src.slice(src.indexOf('function performSearch'),src.indexOf('function selectResult')),state)
  const cases=['2','5:20','Rager Dream','Just H Party 3.0','夜/雨']
  for(const query of cases){
    state.searchQuery.value=query
    for(const event of [{isComposing:true},{keyCode:229},{repeat:true},{}]) state.performSearch(event)
  }
  assert.deepEqual(queries,cases)
})

test('歌词工具只应用最后一次选择，手动编辑和读取失败保留文本',async()=>{
  let applied=0,errors=0
  const state={lyricsText:ref(''),applyLyrics(){applied++},toast:{error(){errors++}},
    MAX_LRC_BYTES:204800,MAX_NEKO_BYTES:1048576,lyricsReadRevision:0}
  runInNewContext(section('ToolsLyr','async function handleLyricsFileImport','function applyLyrics'),state)
  const read=text=>state.handleLyricsFileImport({target:{files:[{name:'test.lrc',size:2,text}]}})
  let done
  const first=read(()=>new Promise(resolve=>{done=resolve}))
  await read(async()=>'new')
  done('old')
  await first
  assert.equal(state.lyricsText.value,'new')
  const pending=read(()=>new Promise(resolve=>{done=resolve}))
  state.lyricsText.value='edit'
  done('late')
  await pending
  await read(async()=>{throw Error()})
  assert.equal(state.lyricsText.value,'edit')
  assert.equal(applied,1)
  assert.equal(errors,1)
})

test('语种下拉框显示本地化名称，后台编辑只提交变更的语种代码', async () => {
  assert.deepEqual(songLanguages.map(option => option.code),
    ['zh','yue','wuu','nan','en','ja','ko','fr','de','ru','es','pt','it','zxx'])
  for (const locale of ['zh-CN','zh-HK','zh-TW','en','ja','ko']) {
    const {default: messages} = await import('../src/i18n/locales/' + locale + '.js')
    for (const {code, name, labelKey} of songLanguages) {
      const label = messages.upload[labelKey.split('.')[1]]
      assert.ok(label && label !== code)
      assert.equal(songLanguageCode(name), code)
    }
  }
  const view = 'admin/AdminMusic'
  const state = {
    songLanguageCode, editingMusic: ref(null), editOriginalMusic: ref(null), musicList: ref([]),
    FormData, API_CONFIG: {BASE_URL:''}, localStorage: {getItem:()=>'token'},
    toast: {success(){}, error:assert.fail},
    fetch: async (_, options) => {
      state.sent = options.body
      return {json:async () => ({success:true})}
    }
  }
  runInNewContext(section(view, 'const editMusic =', 'const closeEditModal =') +
    section(view, 'const saveEdit =', 'const cancelEdit =') +
    ';this.open=editMusic;this.save=saveEdit', state)
  for (const changed of [false,true]) {
    await state.open({id:1, language:'粤语'})
    assert.equal(state.editingMusic.value.language, 'yue')
    state.editingMusic.value.title = '新标题'
    if (changed) state.editingMusic.value.language = 'nan'
    await state.save()
    assert.equal(state.sent.get('language'), changed ? 'nan' : null)
  }
})
