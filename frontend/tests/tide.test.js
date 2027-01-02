import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { anchor, chance, neck, pull, smooth, preferences, scenes } from '../src/components/tide/tide.js'
import { workspaceScroll, createScrollRestorer } from '../src/router/workspace.js'
import { parse, compileScript } from 'vue/compiler-sfc'
import { createRenderer, nextTick, ref } from 'vue'

test('外观只持久化白名单；初始不自动换景、不随机滴落', () => {
  assert.deepEqual(preferences({ scene:'bad', token:'private', spontaneous:'true' }),
    { scene:'original', motion:true, glass:true, drops:true, spontaneous:false })
  for (const scene of scenes) assert.equal(preferences({scene}).scene,scene)
  assert.equal(preferences({motion:false}).motion,false)
})
test('封面边缘、尺寸分级、中央禁区和播放键保护', () => {
  assert.equal(anchor(95,140,2,10),null)
  assert.equal(anchor(96,96,10,16).large,false)
  assert.deepEqual(anchor(192,192,36,5),{ left:36,top:15,large:true })
  assert.equal(anchor(192,192,96,96),null)
  assert.equal(anchor(192,192,167,156),null)
})
test('未黏住时位移不超过 6，拉丝由粗变细，达到 28 才断开', () => {
  for (let i=0;i<50;i++) assert.ok(pull(i,0,false).reach<=6)
  assert.equal(pull(27,0,true).snap,false)
  assert.equal(pull(0,-28,true).snap,true)
  assert.equal(pull(50,0,true).reach,25)
  assert.ok(neck(8)>neck(18) && neck(18)>neck(25))
})
test('随机水滴全页限频，空窗不补播', () => {
  assert.equal(chance(99000,[41000,61000],0),false)
  assert.equal(chance(101000,[41000,61000],.34),true)
  assert.equal(chance(101000,[],.35),false)
})
test('频段高光响应快于衰减，静音收敛', () => {
  assert.ok(smooth(0,1,140)>1-smooth(1,0,140))
  assert.ok(smooth(1,0,3000)<.01)
  assert.ok(smooth(0,100,1000)<=1)
})
test('换查询回到顶部，同查询加载下一页不重置', () => {
  const a={name:'search',path:'/search',query:{q:'a'}}
  assert.equal(workspaceScroll(a,a),false)
  assert.equal(workspaceScroll({...a,query:{q:'b'}},a).top,0)
})
test('异步列表等待高度，用户滚动和再次切页取消旧恢复并释放观察器', async () => {
  const env=new EventTarget()
  const root={scrollHeight:600}
  let fire, count=0
  Object.assign(env,{innerHeight:500,setTimeout,clearTimeout,document:{documentElement:root,querySelector:()=>({})},
    ResizeObserver:class { constructor(fn){fire=fn} observe(){count++} disconnect(){count--} }})
  const restore=createScrollRestorer(env)
  const page={name:'ranking',path:'/ranking'}
  const first=restore(page,{}, {top:720})
  env.dispatchEvent(new Event('wheel'))
  assert.equal(await first,false)
  const old=restore(page,{}, {top:720})
  const target=restore(page,{}, {top:500})
  assert.equal(await old,false)
  root.scrollHeight=1200
  fire()
  assert.equal((await target).top,500)
  assert.equal(count,0)
})
test('六种语言的六个天气与设置均有译文，保留 M07',async ()=>{
  for (const language of ['zh-CN','zh-HK','zh-TW','en','ja','ko']) {
    const {default:m}=await import('../src/i18n/locales/'+language+'.js')
    for (const k of [...scenes,'title','motion','glass','drops','hint','spontaneous']) assert.ok(m.tide[k],language+k)
    assert.ok(m.m07.expired)
  }
})
test('实际天气组件只读频段，暂停、切换静态、卸载时释放画面任务',async ()=>{
  const raw=readFileSync(new URL('../src/components/tide/TideWeather.vue',import.meta.url),'utf8')
  assert.doesNotMatch(raw,/new Audio|\.play\(|\.pause\(|fetch\(|createMediaElementSource|resolveMediaUrl/)
  const uri=s=>'data:text/javascript;base64,'+Buffer.from(s).toString('base64')
  let reads=0, tick=null
  globalThis.weatherProbe={ready:ref(true),failed:ref(false),readBand(){reads++;return .6}}
  globalThis.document={hidden:false,querySelector:()=>({volume:1,readyState:4})}
  globalThis.requestAnimationFrame=fn=>{tick=fn;return 1}
  globalThis.cancelAnimationFrame=()=>{tick=null}
  const code=compileScript(parse(raw).descriptor,{id:'rain'}).content
    .replace("from 'vue'","from '"+import.meta.resolve('vue')+"'")
    .replace("from '@/composables/useAudioAnalyser'","from '"+uri('export const useAudioAnalyser=()=>globalThis.weatherProbe')+"'")
    .replace("from './tide'","from '"+new URL('../src/components/tide/tide.js',import.meta.url).href+"'")
  const view=(await import(uri(code))).default
  const renderer=createRenderer({createComment:()=>({}),insert(){},remove(){},parentNode(){},nextSibling(){}})
  let page
  const app=renderer.createApp({...view,setup(props,ctx){page=view.setup(props,ctx);return ()=>null}},{active:true,scene:'rain',still:false})
  app.mount({})
  page.layer.value={classList:{toggle(){},remove(){}},style:{setProperty(){},removeProperty(){}},querySelectorAll:()=>[]}
  await nextTick()
  tick(performance.now()+110)
  assert.equal(reads,2)
  app._instance.props.active=false
  await nextTick()
  assert.equal(tick,null)
  app._instance.props.active=true
  await nextTick()
  assert.equal(typeof tick,'function')
  app._instance.props.still=true
  await nextTick()
  assert.equal(tick,null)
  app._instance.props.still=false
  await nextTick()
  app.unmount()
  assert.equal(tick,null)
})

test('独立试听站首次展示夜雨，已有选择和普通网站保持原样', () => {
  for (const host of ['quiet-tide.localhost:18473','quiet-tide.localhost:18475']) {
    assert.equal(preferences(null, host).scene, 'rain')
    const saved = preferences({ scene: 'original', motion: false, drops: false }, host)
    assert.equal(saved.scene, 'original')
    assert.equal(saved.motion || saved.drops, false)
  }
  assert.equal(preferences(null, 'music.nekocore.cn').scene, 'original')
})
