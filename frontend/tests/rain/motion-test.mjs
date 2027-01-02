import {glass,thresholds} from '../../src/components/tide/rain/glass.mjs'
import assert from 'node:assert/strict'
for(const hz of [30,60,120]){
 const g=glass('rain',()=>.5)
 const [a,b,c]=g.drops
 g.drops.length=0
 for(const d of [a,b,c])Object.assign(d,{x:141,y:42,r:5.5,pin:6.5,life:60})
 g.drops.push(a)
 const step=()=>g.advance(1/hz,.04,0,.04)
 for(let i=0;i<hz/2;i++)step()
 assert.equal(a.y,42)
 b.x+=10
 g.drops.push(b)
 let run=false
 for(let i=0;i<hz*6;i++){
  step()
  if(a.mobile)run=true
  if(run&&!a.mobile)break
 }
 console.log(hz,run,a.y,a.r,g.light.stops)
 assert(run&&!a.mobile&&a.y>50&&a.y<300&&a.r<5.5)
 assert(g.trails.some(p=>p.volume>0))
 const y=a.y
 for(let i=0;i<hz*.3;i++)step()
 assert.equal(a.y,y)
 c.x=a.x+5;c.y=y;c.r=6.4
 g.drops.push(c)
 for(let i=0;i<hz;i++)step()
 assert(g.drops.some(d=>d.mobile&&d.y>y+2))
}
