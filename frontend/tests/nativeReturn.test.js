import test from 'node:test'
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
import {runInNewContext} from 'node:vm'
import {computed,ref} from 'vue'

const source = file => readFileSync(new URL('../src/' + file, import.meta.url),'utf8')
const native = source('views/AuthNativeSsoCompleteView.vue')
const header = source('layouts/SiteHeader.vue')

// 仅模拟浏览器调度与客户端交接，禁止实际打开协议或连接认证中心。
function page(query='?client=android&handoff=sample%2Bcode&access_token=ignored') {
  const launches=[], timers=new Map()
  let mount,exit
  const history={state:{back:'/favorites',current:'/sso/native-complete'+query,position:4},
    replaceState(state,_,url){history.state=state;win.location.search=new URL(url,win.location.href).search}}
  const win=Object.assign(new EventTarget(),{history,location:{search:query,href:'https://test.invalid/sso/native-complete'+query,
    assign(value){launches.push(value)}},setTimeout(f){timers.set(1,f);return 1},clearTimeout:id=>timers.delete(id)})
  const document=Object.assign(new EventTarget(),{hidden:false})
  const state={window:win,document,history,URL,URLSearchParams,clearTimeout:win.clearTimeout,ref,computed,
    onMounted:fn=>{mount=fn},onBeforeUnmount:fn=>{exit=fn},
    useRouter:()=>({replace:path=>history.replaceState({...history.state,current:path},'',path)})}
  const code=native.slice(native.indexOf('const handoff ='),native.indexOf('</script>'))
  runInNewContext(source('utils/routerHistory.js').replaceAll('export ','')+'\n'+code,state)
  mount()
  return {launches,history,win,document,exit,open:state.openClient,fire(){const task=timers.get(1);timers.clear();task?.()}}
}
test('客户端完成页清理交接参数但保持路由位置，协议仅接收一次性交接码',()=>{
  const p=page()
  assert.equal(p.win.location.search,'')
  assert.deepEqual(p.history.state,{back:'/favorites',current:'/sso/native-complete',position:4})
  p.fire()
  assert.deepEqual(p.launches,['nekomusic://sso/complete?handoff=sample%2Bcode'])
  p.exit()
})
test('手动打开、窗口失焦、离开页面、隐藏及卸载不会留下延迟唤起',()=>{
  for(const action of ['manual','blur','pagehide','hidden','exit']){
    const p=page()
    if(action==='manual') p.open()
    else if(action==='hidden'){p.document.hidden=true;p.document.dispatchEvent(new Event('visibilitychange'))}
    else if(action==='exit') p.exit()
    else p.win.dispatchEvent(new Event(action))
    p.fire()
    assert.equal(p.launches.length,action==='manual'?1:0,action)
  }
})
test('缺少交接码不唤起，浏览器拦截后仍可手动重试',()=>{
  const empty=page('?client=pc')
  empty.fire()
  empty.open()
  assert.equal(empty.launches.length,0)
  const p=page()
  const fn=p.win.location.assign
  p.win.location.assign=()=>{throw Error('blocked')}
  assert.doesNotThrow(()=>p.fire())
  p.win.location.assign=fn
  p.open()
  assert.equal(p.launches.length,1)
})

function dialog() {
  let owner='A', hint='first'
  const calls=[]
  const state={ref,localStorage:{getItem:()=>owner},readAuthSessionHint:()=>hint,
    showLocalLogout:ref(false),getUser:()=>null, logout:keep=>{calls.push(keep);state.showLocalLogout.value=false}}
  const script=header.slice(header.indexOf('const isLoggedIn ='),header.indexOf('function handleStorageChange'))+
    header.slice(header.indexOf('const logoutTrigger ='),header.indexOf('watch(showLocalLogout,'))
  runInNewContext(script,state)
  return {state,calls,change:(value,session)=>{owner=value;hint=session}}
}
test('资料接口不可用仍能打开退出，取消不撤销，重复确认只执行一次',()=>{
  for(const keep of [true,false]){
    const {state,calls}=dialog()
    state.requestLogout()
    assert.equal(state.showLocalLogout.value,true)
    state.showLocalLogout.value=false
    state.confirmLogout(keep)
    assert.deepEqual(calls,[])
    state.requestLogout()
    state.confirmLogout(keep)
    state.confirmLogout(keep)
    assert.deepEqual(calls,[keep])
  }
})
test('回跳期间身份改变、会话轮换或跨标签退出后，旧确认失效',()=>{
  for(const next of [['B','first'],['A','next'],[null,'']]){
    const {state,calls,change}=dialog()
    state.requestLogout()
    change(...next)
    state.confirmLogout(false)
    assert.equal(state.showLocalLogout.value,false)
    assert.deepEqual(calls,[])
  }
})
