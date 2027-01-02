import assert from 'node:assert/strict'
import {glass} from '../../src/components/tide/rain/glass.mjs'
for(const fps of [30,60,120]){
 for(const [dx,dy] of [[1,0],[-1,0],[0,-1],[0,1],[.707,-.707]]){
  const g=glass('rain',()=>.5)
  g.drops.length=0
  g.touch.seed(160,160)
  const d=g.drops[0]
  let t=1000
  function step(z){
   g.touch.move(160+dx*z,160+dy*z,t)
   g.advance(1/fps,0,0,0,true)
   t+=1000/fps
  }
  step(0)
  for(let i=1;i<=fps/2;i++)step(i*160/fps)
  assert(d.caught)
  assert(d.shapeX*dx+d.shapeY*dy>.57)
  if(dy<0)assert(d.y>160+dy*80)
  const start=d.taper
  step(80-160/fps)
  assert(d.shapeX*dx+d.shapeY*dy>0)
  for(let i=2;i<=fps/2;i++)step(80-i*160/fps)
  assert(d.shapeX*dx+d.shapeY*dy<-.54)
  for(let i=0;i<fps*2;i++)step(0)
  assert(d.taper<start*.55&&Math.abs(d.shapeX)<.005&&d.shapeY>0)
  assert(!g.touch.busy())
  g.touch.release()
  for(let i=0;i<fps/2;i++)g.advance(1/fps,0,0,0,true)
  assert(d.sliding&&d.vy>0)
 }
 console.log(fps,'Hz 五方向、反向、静止和释放通过')
}
