import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { getEventListeners } from 'node:events'
import { parse, compileScript } from 'vue/compiler-sfc'
import { createRenderer, nextTick, h } from 'vue'

const source=readFileSync(new URL('../../src/components/tide/rain/RainGlass.vue',import.meta.url),'utf8')
const uri=s=>'data:text/javascript;base64,'+Buffer.from(s).toString('base64')
const code=compileScript(parse(source).descriptor,{id:'glass'}).content
  .replace("from 'vue'","from '"+import.meta.resolve('vue')+"'")
  .replace("from '@/composables/useAudioAnalyser'","from '"+uri('export const useAudioAnalyser=()=>({})')+"'")
  .replace("from './optics.mjs'","from '"+uri('export const optics=()=>globalThis.opticalProbe()')+"'")
  .replace("from './glass.mjs'","from '"+new URL('../../src/components/tide/rain/glass.mjs',import.meta.url).href+"'")
const view=(await import(uri(code))).default
test('水滴层不新建媒体、不发请求、不控制播放',()=>{
  assert.doesNotMatch(source,/new Audio|\.play\(|\.pause\(|fetch\(|createMediaElementSource|resolveMediaUrl/)
})
test('换曲、隐藏、跨域封面和减弱动态均释放绘制任务与指针监听', async()=>{
  globalThis.window=new EventTarget()
  let frames=0, reduced=false,fail=false
  globalThis.matchMedia=()=>({matches:reduced})
  globalThis.requestAnimationFrame=()=>++frames
  globalThis.cancelAnimationFrame=id=>{if(id)frames--}
  globalThis.opticalProbe=()=>{
    if(fail)throw Error('封面无法采样')
    return {background(){},stamp(){},shade(){return 0},bridge(){}}
  }
  const host=new EventTarget(),art=Object.assign(new EventTarget(),{naturalWidth:320,parentNode:host})
  const ctx=new Proxy({createLinearGradient:()=>({addColorStop(){}})},{get:(o,k)=>o[k]||(()=>{})})
  const renderer=createRenderer({createElement:()=>({previousElementSibling:art,getContext:()=>ctx}),
    createText:()=>({}),insert(){},remove(){},parentNode(){},nextSibling(){},patchProp(){}})
  for(let i=0;i<30;i++){
    fail=i%3===1
    reduced=i%3===2
    art.parentNode=host
    const app=renderer.createApp({...view,setup(props,context){
      const ui=view.setup(props,context)
      return ()=>h('div',{},[h('canvas',{ref:ui.canvas}),h('canvas',{ref:ui.outside})])
    }},{scene:'rain',active:true,enabled:true,natural:true})
    app.mount({})
    assert.equal(frames,fail||reduced?0:1)
    app._instance.props.enabled=false
    await nextTick()
    assert.equal(frames,0)
    art.parentNode=null
    app.unmount()
    for(const [el,events] of [[host,['pointermove','pointerdown','pointerleave','pointercancel']],[art,['load']],[window,['blur','scroll','pointerdown','pointercancel']]]){
      for(const event of events)assert.equal(getEventListeners(el,event).length,0)
    }
  }
})
