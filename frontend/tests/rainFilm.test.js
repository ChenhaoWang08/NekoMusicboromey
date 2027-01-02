import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createRenderer, nextTick, markRaw } from 'vue'
import { parse, compileScript } from 'vue/compiler-sfc'

const source = readFileSync(new URL('../src/components/tide/RainFilm.vue', import.meta.url), 'utf8')
async function mount(alpha = 0) {
  let probes = 0
  globalThis.document = { createElement: () => ({ getContext: () => ({
    drawImage() { probes++ },
    getImageData() { return { data: [0, 0, 0, alpha] } },
  }) }) }
  const code = compileScript(parse(source).descriptor, { id: 'film' }).content
    .replace("from 'vue'", "from '" + import.meta.resolve('vue') + "'")
    .replace("import film from '@/assets/weather/rain-r19.webm?url'", "const film='rain.webm'")
  const component = (await import('data:text/javascript;base64,' + Buffer.from(code).toString('base64'))).default
  const engine = createRenderer({ createComment: () => ({}), insert(){}, remove(){}, parentNode(){}, nextSibling(){} })
  const el = markRaw({ paused:true, plays:0, async play(){ this.paused=false; this.plays++ }, pause(){ this.paused=true } })
  let vm
  const app = engine.createApp({ ...component, setup(props, ctx) {
    vm = component.setup(props, ctx)
    return () => null
  } }, { active:false, storm:false })
  app.mount({})
  return {el, vm, app, probes:()=>probes}
}

test('透明片只在起播后加载，切换雨势复用元素，暂停、卸载停止视频', async () => {
  const {el, vm, app, probes} = await mount()
  assert.equal(vm.started.value,false)
  app._instance.props.active=true
  await nextTick()
  assert.equal(vm.started.value,true)
  vm.video.value=el
  await nextTick()
  assert.ok(el.muted && !el.paused)
  vm.checkAlpha()
  vm.checkAlpha()
  assert.equal(probes(),1)
  assert.ok(vm.ready.value)
  app._instance.props.storm=true
  await nextTick()
  assert.equal(el.plays,1)
  assert.equal(el.playbackRate,1.18)
  app._instance.props.active=false
  await nextTick()
  assert.ok(el.paused)
  app._instance.props.active=true
  await nextTick()
  assert.equal(el.plays,2)
  app.unmount()
  assert.ok(el.paused)
})

test('丢失透明通道时停止解码并退回原封面', async () => {
  const {el, vm, app} = await mount(255)
  app._instance.props.active=true
  vm.video.value=el
  await nextTick()
  vm.checkAlpha()
  assert.ok(vm.failed.value && el.paused && !vm.ready.value)
  app.unmount()
})

test('网页版雨景没有逐帧物理、音频节点或鼠标交互入口', () => {
  assert.doesNotMatch(source,/requestAnimationFrame|new Audio|pointerdown|\.advance\(/)
  assert.match(source,/muted playsinline loop/)
  for (const name of ['PlayerView','HomeView','PlaylistDetailView']) {
    const page=readFileSync(new URL('../src/views/'+name+'.vue',import.meta.url),'utf8')
    assert.doesNotMatch(page,/RainGlass|CoverDew/)
  }
})

test('雨势变化不吞掉未完成的播放失败，失败后释放视频资源',async()=>{
  const {el,vm,app}=await mount()
  const pending=Promise.withResolvers()
  el.play=()=>{el.paused=false;return pending.promise}
  const calls=[]
  el.removeAttribute=name=>calls.push(name)
  el.load=()=>calls.push('load')
  app._instance.props.active=true
  vm.video.value=el
  await nextTick()
  app._instance.props.storm=true
  await nextTick()
  pending.reject(new Error('解码器不可用'))
  await nextTick()
  assert.equal(vm.failed.value,true)
  assert.equal(el.paused,true)
  assert.deepEqual(calls,['src','load'])
  app.unmount()
  assert.equal(calls.length,2)
})

test('暂停后迟到的拒绝不能关闭新一轮播放，恢复时沿用原时间轴',async()=>{
  const {el,vm,app}=await mount()
  const first=Promise.withResolvers()
  el.currentTime=13
  el.play=()=>{el.paused=false;return ++el.plays===1?first.promise:Promise.resolve()}
  app._instance.props.active=true
  vm.video.value=el
  await nextTick()
  app._instance.props.active=false
  await nextTick()
  app._instance.props.active=true
  await nextTick()
  first.reject(new Error('已暂停'))
  await nextTick()
  assert.ok(!vm.failed.value && !el.paused)
  assert.equal(el.currentTime,13)
  app.unmount()
})

test('系统切换减弱动态时停止解码，卸载归还监听器和视频源',async()=>{
  const media=new EventTarget()
  media.matches=true
  globalThis.window={matchMedia:()=>media}
  try {
    const {el,vm,app}=await mount()
    let released=0
    el.removeAttribute=name=>assert.equal(name,'src')
    el.load=()=>released++
    app._instance.props.active=true
    await nextTick()
    assert.equal(vm.started.value,false)
    const reduce=value=>{media.matches=value;media.dispatchEvent(new Event('change'))}
    reduce(false)
    vm.video.value=el
    await nextTick()
    assert.equal(el.plays,1)
    reduce(true)
    await nextTick()
    assert.ok(el.paused)
    app.unmount()
    assert.equal(released,1)
    reduce(false)
    assert.equal(vm.still.value,true)
  } finally { delete globalThis.window }
})

test('同步播放异常只降级雨片，关闭后迟到的消息不再请求播放',async()=>{
  const {el,vm,app}=await mount()
  el.play=()=>{ el.plays++; throw new Error('不支持视频播放') }
  vm.video.value=el
  app._instance.props.active=true
  await nextTick()
  assert.ok(vm.failed.value && !vm.ready.value)
  vm.checkAlpha()
  app._instance.props.storm=true
  await nextTick()
  assert.equal(el.plays,1)
  app.unmount()
})

test('反复进出二十次后无残留动态偏好监听和未释放视频源',async()=>{
  const listeners=new Set()
  let released=0
  globalThis.window={matchMedia:()=>({
    matches:false,
    addEventListener:(_,fn)=>listeners.add(fn),
    removeEventListener:(_,fn)=>listeners.delete(fn),
  })}
  try {
    for(let i=0;i<20;i++){
      const {el,vm,app}=await mount()
      el.removeAttribute=()=>released++
      vm.video.value=el
      app._instance.props.active=true
      await nextTick()
      assert.equal(listeners.size,1)
      assert.ok(!el.paused)
      app.unmount()
      assert.ok(el.paused)
      assert.equal(listeners.size,0)
      assert.equal(released,i+1)
    }
  } finally { delete globalThis.window }
})
