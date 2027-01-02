import {glass,combine} from '../../src/components/tide/rain/glass.mjs'
import assert from 'node:assert/strict'
function create(i){
 const g=glass('rain',()=>((i=i*16807%2147483647)/2147483647))
 g.drops.length=0
 return g
}
const mass=g=>g.drops.reduce((s,d)=>s+d.r**3,0)+g.trails.reduce((s,d)=>s+d.volume,0)
function run(g,n){for(let t=0;t<n;t++)g.advance(1/60,0,0,0,true)}
for(let i=1;i<=20;i++){
 const g=create(i)
 g.touch.seed()
 const d=g.drops[0];d.y=160
 const m=mass(g)
 assert(g.touch.press(146,160))
 assert(Math.abs(mass(g)-m)<1e-6)
 run(g,45)
 assert(Math.abs(mass(g)-m)<1e-6)
 assert(g.trails.length>5)
 run(g,220)
 assert(g.drops.length>3)
 assert(g.drops.every(d=>Number.isFinite(d.x+d.y+d.r)&&d.r<34))
}
const g=create(3304)
for(const y of [72,190]){
 g.touch.seed();let d=g.drops.at(-1)
 Object.assign(d,{r:5,x:47,y,interactive:false})
 g.touch.seed();d=g.drops.at(-1);Object.assign(d,{r:18,x:135,y,interactive:true})
}
for(const y of [72,190]){
 let merged=false
 const count=g.drops.length
 for(let t=0;t<90;t++){
  const expiry=g.light.elapsed+1/60-g.life
  const before=mass(g)-g.trails.filter(a=>a.t<expiry).reduce((n,a)=>n+a.volume,0),n=g.drops.length
  g.touch.move(47+t,y,1000*y+16*t);run(g,1)
  if(g.drops.length<n){
    assert(g.touch.held()?.r>18)
    assert(Math.abs(mass(g)-before)<1e-6)
    merged=true
  }
 }
 assert(merged&&g.drops.length===count-1&&g.touch.held()?.r>17)
 g.touch.move(268,y,1000*y+16*90)
 assert(!g.touch.held())
 run(g,23)
}
assert.equal(g.drops.length,2)
assert(g.drops.every(d=>d.r>17&&d.r<18))
console.log('20 split cases, volume, wet trails, two independent drag/merge/flick sequences OK')
