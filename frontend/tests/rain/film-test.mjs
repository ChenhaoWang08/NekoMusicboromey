import assert from 'node:assert/strict'
import {glass} from '../../src/components/tide/rain/glass.mjs'
const results=[]
for(const fps of [30,60,120]){
 const g=glass('rain',()=>.5)
 g.drops.length=0
 g.touch.seed(76,160)
 const d=g.drops[0],advance=()=>g.advance(1/fps,0,0,0,true)
 let clock=0
 function move(x){
  g.touch.move(x,160,clock+=1000/fps);advance()
 }
 function balance(){
  const film=g.trails.reduce((s,b)=>s+b.volume,0)
  assert(Math.abs(35**3-d.r**3-film)<1e-6)
 }
 move(76)
 for(let t=1;t<=fps*.7;t++)move(76+160*t/(fps*.7))
 for(let t=0;t<fps*.2;t++)move(236)
 balance()
 const first=d.r
 for(let t=1;t<=fps*.7;t++)move(236-160*t/(fps*.7))
 for(let t=0;t<fps*.2;t++)move(76)
 balance()
 const second=d.r
 assert(35-first>first-second&&second<first)
 for(let t=0;t<fps*3;t++)move(76)
 const still=d.r
 for(let t=0;t<fps;t++)move(76)
 assert(Math.abs(still-d.r)<1e-6&&g.trails.length===0)
 g.touch.release()
 for(let t=0;t<fps*.7;t++)advance()
 assert(d.y>180&&d.r<still)
 assert(Math.abs(still**3-d.r**3-g.trails.reduce((s,b)=>s+b.volume,0))<1e-6)
 results.push(second)
 console.log(fps,'Hz 干路、湿路、静止、滑落',first,second,still,d.r)
}
assert(Math.max(...results)-Math.min(...results)<.2)
