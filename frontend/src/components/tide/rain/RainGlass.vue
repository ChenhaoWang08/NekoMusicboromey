<script setup>
import { onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { useAudioAnalyser } from '@/composables/useAudioAnalyser'
import { optics } from './optics.mjs'
import { glass,envelope,spread } from './glass.mjs'
const emit=defineEmits(['seeded'])

const props=defineProps({natural:Boolean,initialDrop:Boolean,bigDrop:Boolean,glassStrength:Number,scene:String, media:Object, demo:Boolean, active:Boolean, enabled:Boolean})
const canvas=ref(null),outside=ref(null)
const analyser=useAudioAnalyser()
const bins=new Float32Array(512)
let demoTime=0
// 在未压缩的分贝数据上求频带总能量，避免响亮乐段始终饱和。
function loudness(dt){
  if(!analyser.readFloat(bins))return 0
  let energy=0
  for(let i=1;i<bins.length;i++)energy+=10**(bins[i]/10)
  const db=10*Math.log10(energy+1e-12)
  return adapt(db,dt)
}
let model=glass(props.scene,Math.random,false,()=>props.natural),ctx,art,frame,last=0
const colors={sun:'#ffdf94',dusk:'#ffad85',lake:'#acefe5',rain:'#c9edff',storm:'#cebfff'}
if(props.initialDrop){model.touch.seed();emit('seeded')}
let refract,held=null,pending=null,until=0,quality=1,slow=0
let sample=null,slowWing=false
const adapt=envelope()
function wake(){
  if(props.enabled && refract && !frame){last=performance.now();frame=requestAnimationFrame(step)}
}
function clearHold(){
  if(held)held.d.held=false
  held=null
  clearTimeout(pending)
  pending=null
}
function demonstrate(wing=false){
  model.touch.release()
  slowWing=wing===true
  clearHold()
  sample=glass(props.scene,()=>.5,slowWing?'wing':true)
  wake()
}
function addDrop(){
  if(!props.enabled||model.drops.length>=210)return
  sample=null
  model.touch.seed(70+Math.random()*180,46+Math.random()*26)
  wake()
}
defineExpose({demonstrate,addDrop})
let target=null
function point(e){
  if(!refract||!props.enabled||e.pointerType!=='mouse'||e.buttons||sample||performance.now()<until)return
  const box=canvas.value.getBoundingClientRect()
  const x=(e.clientX-box.left)*320/box.width,y=(e.clientY-box.top)*320/box.height
  target={x,y}
  if(props.bigDrop){
    model.touch.move(x,y,e.timeStamp)
    wake()
    return
  }
  if(held){held.x=x;held.y=y;wake();return}
  if(pending)return
  let best=9,drop
  for(const d of model.drops){
    const distance=Math.hypot(x-d.x,y-d.y)-d.r
    if(!d.mobile && d.r>=1.6 && distance<best){drop=d;best=distance}
  }
  if(!drop)return
  pending=setTimeout(()=>{
    pending=null
    if(drop.mobile||!model.drops.includes(drop)||Math.hypot(target.x-drop.x,target.y-drop.y)>drop.r+10)return
    held={d:drop,...target,dx:0,dy:0}
    drop.held=true
    wake()
  },82)
}
function splash(e){
  if(!refract||e.button!==0||!props.bigDrop||!props.enabled||sample)return
  const box=canvas.value.getBoundingClientRect()
  if(model.touch.press((e.clientX-box.left)*320/box.width,(e.clientY-box.top)*320/box.height)){wake()}
}
function leave(){
  if(props.bigDrop){model.touch.release();wake()}
  if(held){held.release=true;until=performance.now()+600;wake()}
  clearTimeout(pending);pending=null
}
function pull(a,dx,dy){
  const distance=Math.hypot(dx,dy)
  const ratio=Math.min(1,distance/(a.r*2+12))
  const b={x:a.x+dx,y:a.y+dy,r:a.r*(.44+.37*ratio)}
  refract.stamp(a.x,a.y,a.r*(1-.26*ratio))
  refract.stamp(b.x,b.y,b.r)
  if(distance>a.r*.65)refract.bridge(a,b,Math.max(.8,a.r*(.52-.44*ratio)))
}
function animate(dt){
  if(sample){
    sample.advance(slowWing&&sample.light.elapsed<.46?dt/8:dt,.38,.32,.6)
    if(sample.light.elapsed>=(slowWing?2.32:4.5))sample=null
  }
  if(!held)return
  const {d,x,y}=held
  if(d.gone||d.mobile||!model.drops.includes(d)){clearHold();return}
  if(!held.release&&Math.hypot(x-d.x,y-d.y)>Math.min(32,d.r*2+15))leave()
  if(held.release){
    held.age=(held.age||0)+dt
    if(held.age>.17)clearHold()
    return
  }
  const f=1-Math.exp(-dt*19)
  held.dx+=((held.release?0:x-d.x)-held.dx)*f
  held.dy+=((held.release?0:y-d.y)-held.dy)*f

}
function surface(light){
  if(!refract)return
  const rain=sample||model
  const time=rain.light.elapsed
  for(const d of rain.drops){
    if(d===held?.d){
      if(!held.release)pull(d,held.dx,held.dy)
      else{
        const t=Math.min(1,(held.age||0)/.17)
        refract.stamp(d.x,d.y,d.r*(1-.24*(1-t)))
        refract.stamp(d.x+held.dx*(1-.38*t),d.y+held.dy*(1-.38*t),d.r*.76*(1-t))
      }
      continue
    }
    if(sample&&!slowWing&&time>1.2&&time<2.3){
      const k=Math.min(1,(time-1.2)/.88,(2.3-time)/.22)
      const u=k*k*(3-2*k)
      pull(d,21*u,29*u)
      continue
    }
    if(d.interactive){
      // 合滴时先收起被吞并的球冠，避免水珠内部出现第二圈折射。

      const m=d.merge,age=m?(time-m.t)/m.duration:1
      const speed=Math.hypot(d.vx,d.vy)
      const scale=1+Math.min(.16,speed*.00051)-.10*d.wobble
      let r=d.r
      if(age<1){
        const f=(1-age)**2
        r=Math.cbrt(d.r**3*(1-f)+m.parts[0].r**3*f)
        for(const b of m.parts.slice(1)){
          const dx=b.x-m.x,dy=b.y-m.y,L=Math.hypot(dx,dy)
          if(L<.01)continue
          const reach=L-(1-f)*b.r*1.3
          const br=b.r*Math.sqrt(f)
          if(reach+br<=r||br<.35)continue
          const end={x:d.x+dx*reach/L,y:d.y+dy*reach/L}
          const root={x:d.x+dx*r*.84/L,y:d.y+dy*r*.84/L}
          refract.bridge(root,end,br*(.35+.24*(1-f)))
          refract.stamp(end.x,end.y,br)
        }
      }
      refract.stamp(d.x,d.y,r,scale,d.relaxing?0:Math.max(-.22,Math.min(.22,d.vx/(140+Math.abs(d.vy)))),d.taper||0,d.relaxing?d:null)
      continue
    }
    const m=d.merge
    if(m && time-m.t<m.duration){
      // 小滴先在接触点搭桥，再向质心流动。滑动的主滴先行，尾滴滞后。
      const t=(time-m.t)/m.duration, mix=t*t*(3-2*t), f=1-mix
      const a=m.parts[0]
      function part(b,r,lag){
        const x=d.x+(b.x-m.x)*f-(d.x-m.x)*lag
        const y=d.y+(b.y-m.y)*f-(d.y-m.y)*lag
        const k=b.wing?spread((time-b.birth)/b.wing.duration)*f:0
        if(k>.001)refract.sheet(x,y,r,k,b.wing)
        else refract.stamp(x,y,r,1+Math.min(.29,d.v*.003)*mix,d.mobile?(d.slope||0)*mix:0,(d.taper||0)*(b===a?1:mix))
        return {x,y}
      }
      const head=part(a,Math.cbrt(a.r**3*f+d.r**3*mix),a.mobile?0:.25*f)
      for(let i=1;i<m.parts.length;i++){
        const b=m.parts[i]
        const end=part(b,b.r*Math.sqrt(f),b.mobile?0:.66*f)
        const width=Math.min(a.r,b.r)*(.11+.49*Math.sin(Math.PI*t))*(1-mix)
        if(width>.12)refract.bridge(head,end,width)
      }
      continue
    }
    const age=time-d.birth
    if(d.wing && age<d.wing.duration){
      refract.sheet(d.x,d.y,d.r*(.44+.56*Math.min(1,age/.055)),spread(age/d.wing.duration),d.wing,Math.min(.29,d.v*.003),d.slope||0)
      continue
    }
    const bounce=age<.18?.32*Math.sin(age*44)*Math.exp(-age*14):0
    const stretch=1+Math.min(.29,d.v*.003)-.14*d.wobble-bounce
    const radius=d.r*(.32+.68*Math.min(1,age/.045))
    refract.stamp(d.x,d.y,radius,stretch,d.mobile?d.slope||0:0,d.taper||0)
    if(d.mobile && d.v>18){
      const length=Math.min(d.r*2.4,d.v*.26,Math.max(0,d.y-d.wakeY))
      refract.bridge(d,{x:d.x+(d.wakeX-d.x)*length/Math.max(1,d.y-d.wakeY),y:d.y-length},Math.max(.65,d.r*(.13+.14*Math.min(1,d.v/80))))
    }
  }
  const coverage=refract.shade(ctx,light,props.glassStrength)
  rain.feedback(coverage,quality)
}
function render(){
  try{drawFrame()}catch{fallback()}
}
function drawFrame(){
  ctx.clearRect(0,0,320,320)
  if(!refract)return
  const rain=sample||model
  refract.background(ctx,rain.trails,rain.light.elapsed,rain.life)
  const {scene}=props,light=model.light
  const {phase,flash,pulse,elapsed}=light
  ctx.save()
  ctx.globalCompositeOperation='screen'
  const sun=scene==='sun', lake=scene==='lake', dusk=scene==='dusk'
  if(sun||lake||dusk){
    ctx.translate(160,160)
    ctx.rotate(sun?-.65:dusk?.16:0)
    for(let i=0;i<9;i++){
      ctx.save()
      ctx.translate(115*Math.sin(phase*(lake?.36:1)+i*11), (dusk?64:0)+110*Math.cos(i*4.4)+Math.sin(phase+i)*8)
      ctx.scale(62+44*Math.cos(i*7+phase),lake?1.3+pulse*2:sun?6+flash*8:12)
      const g=ctx.createRadialGradient(0,0,0,0,0,1)
      g.addColorStop(0,colors[scene]);g.addColorStop(1,'transparent')
      ctx.globalAlpha=.14+.33*flash+.1*pulse;ctx.fillStyle=g
      ctx.fillRect(-1,-1,2,2)
      ctx.restore()
    }
  }else{
    ctx.fillStyle='#badbfe';ctx.globalAlpha=.03+.03*flash;ctx.fillRect(0,0,320,320)
    ctx.translate(100+62*Math.sin(phase*.49),158)
    ctx.rotate(.34)
    const glint=ctx.createLinearGradient(-54,0,54,0)
    glint.addColorStop(0,'transparent');glint.addColorStop(.5,'#d9fbff');glint.addColorStop(1,'transparent')
    ctx.globalAlpha=.06+.06*flash;ctx.fillStyle=glint;ctx.fillRect(-54,-260,108,520)
  }
  ctx.restore()
  surface(light)
  // 仅绘制封面外缘，避免重复采样已经折射的部分。

  const ext=outside.value.getContext('2d')
  ext.clearRect(0,0,448,448)
  for(const d of rain.drops){
    if(!d.interactive||Math.min(d.x,d.y,320-d.x,320-d.y)>d.r*2)continue
    const x=d.x+64,y=d.y+64,r=d.r
    ext.save()
    ext.beginPath();ext.rect(0,0,448,448);ext.rect(64,64,320,320);ext.clip('evenodd')
    const g=ext.createRadialGradient(x-r*.42,y-r*.48,0,x,y,r)
    g.addColorStop(0,'#f1fbffba');g.addColorStop(.17,'#8fb8df35')
    g.addColorStop(.58,'#afd7ed11');g.addColorStop(.88,'#14212e48');g.addColorStop(1,'#e2f6ff94')
    ext.fillStyle=g;ext.beginPath();const t=d.taper||0,len=Math.hypot(d.shapeX||0,d.shapeY||0)
    const nx=len?d.shapeX/len:0,ny=len?d.shapeY/len:1
    const stretch=1+Math.min(.16,Math.hypot(d.vx,d.vy)*.00051)-.10*d.wobble+.39*t
    for(let i=0;i<=80;i++){
      const angle=i*Math.PI/40,v=Math.sin(angle)
      const width=Math.max(.14,1+.83*t*v*(1-.23*v))
      const lean=d.relaxing?0:Math.max(-.22,Math.min(.22,d.vx/(140+Math.abs(d.vy))))
      const u=r*(Math.cos(angle)*width/Math.sqrt(stretch)+lean*v*stretch+(d.sag||0)*Math.min(0,v)**2)
      const z=r*(v*stretch-.26*t)
      ext.lineTo(x+ny*u+nx*z,y-nx*u+ny*z)
    }
    ext.closePath();ext.fill()
    ext.restore()
  }

}
function fallback(){
  cancelAnimationFrame(frame)
  frame=0
  clearHold()
  refract=null
  ctx?.clearRect(0,0,320,320)
  outside.value?.getContext('2d')?.clearRect(0,0,448,448)
}
function step(now){
  try{tick(now)}catch{fallback()}
}
function restingRain(){return props.natural && (props.scene==='rain'||props.scene==='storm') && !props.demo}
function drifting(){return !sample && ((restingRain() && model.drops.some(d=>d.mobile||d.r>2.15&&!d.interactive))||model.touch.busy()||model.trails.length>0)}
function tick(now){
  frame=0
  const running=props.demo||props.active
  if(!running && !held && !sample && !drifting()){render();return}
  if(now-last<(quality<.7?58:running?30:48)){frame=requestAnimationFrame(step);return}
  const interval=now-last
  const dt=Math.min(.065,interval/1000)
  last=now
  const start=performance.now()
  animate(dt)

  if(running || held || sample || drifting())frame=requestAnimationFrame(step)

  if(props.demo){
    demoTime+=dt
    const rain=.61+.22*Math.sin(demoTime*.69)+.11*Math.sin(demoTime*1.57)
    model.advance(dt,rain*.76,rain*.64,rain)
  }
  else {
    const a=props.media || document.querySelector('.global-player audio:not([aria-hidden])')
    if(!running || !a || a.muted || !a.volume || a.seeking || a.paused || a.readyState<2 || !analyser.ready.value || analyser.failed.value) {
      if(!sample&&drifting())model.advance(dt,0,0,0,!restingRain(),true)
    }else{
      const low=analyser.readBand(60,150),high=analyser.readBand(2000,6000)
      model.advance(dt,low,high,loudness(dt))
    }
  }
  render()
  const cost=performance.now()-start

  if(cost>12)slow++;else slow=Math.max(0,slow-1)
  if(slow>12){
    // 降低刷新率，避免慢帧让整张封面永久冻结。
    quality=.68;slow=0
  }
}
function sync(){
  cancelAnimationFrame(frame)
  frame=0
  if(!ctx||!refract) return
  if(!props.enabled){clearHold();model.touch.release();sample=null;render();return}
  render()
  if(refract && props.enabled && (props.demo || props.active || sample || held || drifting())){
    last=performance.now()
    frame=requestAnimationFrame(step)
  }
}
const listeners=new AbortController()
onMounted(()=>{
  const el=canvas.value
  art=el?.previousElementSibling
  if(!art || matchMedia('(prefers-reduced-motion:reduce), (forced-colors:active)').matches)return
  el.width=el.height=640
  ctx=el.getContext('2d',{willReadFrequently:true})
  ctx?.scale(2,2)
  if(!ctx || !art.parentNode)return
  const {signal}=listeners
  for(const ev of ['scroll','blur','pointerdown','pointercancel'])window.addEventListener(ev,clearHold,{capture:true,signal})
  window.addEventListener('blur',leave,{signal})
  art.addEventListener('load',prepare,{signal})
  art.parentNode.addEventListener('pointermove',point,{signal})
  art.parentNode.addEventListener('pointerdown',splash,{signal})
  art.parentNode.addEventListener('pointercancel',leave,{signal})
  art.parentNode.addEventListener('pointerleave',leave,{signal})
  if(art.naturalWidth)prepare()
})
function prepare(){
  if(!ctx || !art.naturalWidth)return
  try{refract=optics(art, !props.media && !props.demo)}catch{fallback();return}
  sync()
}
watch(()=>props.bigDrop,()=>{clearHold();model.touch.release();sync()})
watch(()=>props.glassStrength,()=>{if(ctx&&refract&&props.enabled&&!frame)render()})
watch(()=>[props.enabled,props.demo,props.active],sync)
onBeforeUnmount(()=>{
  listeners.abort()
  cancelAnimationFrame(frame)
  clearHold()
  refract=art=ctx=sample=null
})
</script>
<template><canvas ref="canvas" aria-hidden="true" /><canvas class="outside" width="448" height="448" ref="outside" aria-hidden="true" /></template>
<style scoped>
canvas{position:absolute;inset:0;width:100%;height:100%;pointer-events:none}
canvas:not(.outside){border-radius:inherit} canvas.outside{inset:-20%;width:140%;height:140%}
</style>
