import {glass,combine,envelope} from '../../src/components/tide/rain/glass.mjs'
import assert from 'node:assert/strict'
const seeded=n=>()=>((n=n*16807%2147483647)/2147483647)
for(const radii of [[6,6],[5,6,7],[7,6,5],[13,14,12]]){
  const drops=radii.map(r=>({x:r,y:r,r,seed:r,v:0,life:1})),film=[]
  const sum=radii.reduce((a,b)=>a+b**3,0)
  combine(drops,0,film)
  assert.equal(drops.length,1)
  assert(Math.abs(drops[0].r**3+film.reduce((a,b)=>a+b.volume,0)-sum)<.00001)
  assert(Math.abs(drops[0].x-radii.reduce((a,b)=>a+b**4,0)/sum)<.00001)
}
const stats={}
for(const scene of ['rain','storm']){
  stats[scene]=[]
  for(let i=1;i<=5;i++){
    const pair=[]
    for(const level of [.16,.88]){
      const g=glass(scene,seeded(i))
      for(let t=0;t<600;t++){
        g.advance(1/30,level,level,level)
        assert(g.drops.length<=(scene==='storm'?186:135))
        assert(g.drops.filter(d=>d.mobile&&!d.short).length<=(scene==='storm'?2:1))
        assert(g.drops.every(d=>Number.isFinite(d.x+d.y+d.r)))
      }
      if(i===1)console.log(scene,level,g.light)
      pair.push(g.light.impacts)
    }
    assert(pair[1]>pair[0]*1.5)
    stats[scene].push(pair)
  }
}
const demo=glass('rain',()=>.5,true)
for(let i=0;i<135;i++)demo.advance(1/30,.38,.32,.6)
assert.equal(demo.light.joins,1)
assert(demo.trails.length>0)
const a=envelope()
assert.equal(a(-90,.033),0)
assert(a(-18,.033)>a(-47,.033))
console.log(JSON.stringify(stats))
import {spread} from '../../src/components/tide/rain/glass.mjs'
assert.equal(spread(0),0)
assert.equal(spread(.27),1)
assert.equal(spread(1),0)
const wing=glass('storm',seeded(9),'wing')
for(let i=0;i<48;i++){
  wing.advance(1/120,.4,.2,.5)
  assert(!wing.drops[0].mobile)
}
for(let i=0;i<90;i++)wing.advance(1/120,.4,.2,.5)
assert(wing.drops[0].y>145&&wing.trails.length>0)
console.log('wing OK')
for (const mode of ['rain','storm']){
 const g=glass(mode,seeded(27))
 let first=0,after=0
 const seen=new Set()
 for(let t=0;t<900;t++){
   g.advance(1/30,.41,.28,.58)
   for(const d of g.drops){
     if(!d.mobile||!d.wing||seen.has(d.seed))continue
     seen.add(d.seed)
     const age=g.light.elapsed-d.birth
     if(age<.23)first++
     if(age>.65)after++
   }
 }
 assert(first>0&&after>0)
 console.log(mode,'<230ms',first,'>650ms',after)
}
