import assert from 'node:assert/strict'
import {glass,combine} from '../../src/components/tide/rain/glass.mjs'
import {forces,evolveShape} from '../../src/components/tide/rain/gravity.mjs'
for(const interactive of [true,false]){
 const pair=[0,1].map(seed=>({seed,x:100+seed,y:32,r:60,interactive,v:0,vx:0,vy:0,life:60}))
 const film=[]
 combine(pair,0,film)
 assert.equal(pair.length,1)
 assert(Math.abs(pair[0].r**3-432000)<1e-6&&film.length===0)
}
assert(forces(35).load>1&&forces(13).load<1)
for(const fps of [30,60,120]){
 const g=glass('rain',()=>.5)
 g.drops.length=0
 const step=n=>{for(let i=0;i<n;i++)g.advance(1/fps,0,0,0,true)}
 g.touch.seed()
 const d=g.drops[0]
 step(fps/2)
 assert(d.y>58&&d.taper>.42&&d.sliding)
 g.touch.move(d.x,d.y,100)
 step(fps)
 assert(d.caught&&!d.sliding)
 const y=d.y
 g.touch.release()
 step(fps/2)
 assert(d.y>y&&d.sliding)
 g.touch.move(d.x,d.y,2000)
 step(fps/2)
 assert(d.caught)
 g.touch.release();step(6*fps)
 assert.equal(g.drops.length,0)
 console.log(fps,'重滴自行滑动、接住、松开、复接与离场通过')
}
const d={r:10,v:124}
evolveShape(d,1)
const moving=d.taper;d.v=0;evolveShape(d,1)
assert(d.taper<moving*.4)
