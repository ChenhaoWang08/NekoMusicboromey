import assert from 'node:assert/strict'
import {glass} from '../../src/components/tide/rain/glass.mjs'
for(const fps of [20,30,60]){
 let seed=75
 const g=glass('rain',()=>((seed=seed*16807%2147483647)/2147483647))
 const count=g.drops.length
 let movers=0
 for(let f=0;f<fps*10;f++){
  g.advance(1/fps,0,0,0,false,true)
  assert.equal(g.light.impacts,0)
  assert(g.drops.length<=count)
  movers+=g.drops.filter(d=>d.mobile&&d.v>1).length
 }
 assert(movers/(fps*10)>2)
 assert(g.trails.some(t=>t.volume>0))
}
