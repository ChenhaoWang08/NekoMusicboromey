// Unit tests only: memory store below is NOT IndexedDB.
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { LocalProfileController } from '../frontend/src/localLibrary/controller.js'
import { cleanTrack, cleanFavorites, cleanPlaylists, makeScope, emptySnapshot } from '../frontend/src/localLibrary/store.js'
import { createLibraryApi } from '../frontend/src/localLibrary/api.js'
const key = s => JSON.stringify([s.serverKey,s.ownerId])
const copy = structuredClone
const tr = id => ({id,title:'Song '+id,artist:'Artist',album:'A',duration:1,url:'https://invalid/ticket?x=secret',playable:true,token:'secret'})
function fakeStore() {
  const rows = new Map(), grants = new Map()
  const guard = ctx => {if(ctx?.signal?.aborted || (ctx?.guard && !ctx.guard())) throw new DOMException('stale','AbortError')}
  return {
    rows, grants,
    async read(s,ctx) {guard(ctx); if(ctx?.grant && grants.get(key(s))!==ctx.grant)return null;return copy(rows.get(key(s))||emptySnapshot())},
    async replace(s,section,items,ctx) {guard(ctx);const d=rows.get(key(s))||emptySnapshot(); const at=section+'At'; if(d[at]>ctx.startedAt)return false; d[section]=section==='favorites'?cleanFavorites(items):cleanPlaylists(items); d[at]=ctx.startedAt;rows.set(key(s),d);return true},
    async grant(s,g,ctx){guard(ctx);grants.set(key(s),g)},
    async purge(s,ctx){guard(ctx);grants.delete(key(s));rows.delete(key(s))},
    async addDownload(s,item,ctx){guard(ctx);const d=rows.get(key(s))||emptySnapshot();d.downloads.unshift({...item,state:'initiated'});rows.set(key(s),d)},
    close(){},
  }
}
function fixture() {
  let tok=null, hint=false, n=1, now=1000
  const storage=new Map(), store=fakeStore()
  const users={A:{id:101,favorites:[tr(1),tr(2),tr(3)],playlists:[{id:8,name:'A',tracks:[tr(1),tr(2),tr(1)]}]},B:{id:202,favorites:[tr(4),tr(5)],playlists:[]}}
  const failures=new Set(), calls=[]
  let held=null
  const api={async verify(c){calls.push(['verify',c.token]);if(!users[c.token])throw Object.assign(new Error('401'),{status:401});return users[c.token].id},async favorites(c){calls.push(['favorites',c.token]);if(failures.has('favorites'))throw Error('failed');const data=copy(users[c.token].favorites);if(held){const h=held;held=null;await h.promise}return data},async playlists(c){calls.push(['playlists',c.token]);if(failures.has('playlists'))throw Error('failed');return copy(users[c.token].playlists)}}
  const options={serverKey:'https://example.test',api,store,storage:{getItem:k=>storage.get(k)??null,setItem:(k,v)=>storage.set(k,v),removeItem:k=>storage.delete(k)},getToken:()=>tok,hasAuthHint:()=>hint,clock:()=>++now,id:()=>'nonce-'+n++}
  const ctrl=new LocalProfileController(options)
  return{ctrl,users,storage,store,calls,failures,setToken:t=>tok=t,setHint:h=>hint=h,another:()=>new LocalProfileController(options),hold:()=>{let release;const promise=new Promise(r=>release=r);held={promise};return release},async login(t,c=ctrl){tok=t;await c.refreshIdentity()},async logout(keep,c=ctrl){const ticket=c.beginLogout(keep);tok=null;return c.finishLogout(ticket)}}
}
const ids = c => c.state.data.favorites.map(x=>x.id)

test('metadata whitelist and strict stable identifiers',()=>{
 assert.deepEqual(cleanTrack(tr(2)),{id:2,title:'Song 2',artist:'Artist',album:'A',duration:1})
 for(const id of ['a','1e3','0',-1,2.3,{},2147483648])assert.throws(()=>cleanTrack(tr(id)))
 assert.throws(()=>makeScope('https://user:password@example.test',1))
 assert.equal(makeScope('https://example.test/',1).serverKey,'https://example.test')
})
test('favorite deduplication, playlist ordering and repeated entries',()=>{
 assert.deepEqual(cleanFavorites([tr(1),tr(1),tr(2)]).map(x=>x.id),[1,2])
 assert.deepEqual(cleanPlaylists([{id:3,tracks:[tr(1),tr(2),tr(1)]}])[0].tracks.map(x=>x.id),[1,2,1])
})
test('A retain, reload with no authenticated requests, B independent, A returns',async()=>{
 const f=fixture(),c=f.ctrl;await c.start();assert.equal(c.state.mode,'guest');await f.login('A');assert.deepEqual(ids(c),[1,2,3]);assert.ok(await f.logout(true));assert.equal(c.state.mode,'retained');const count=f.calls.length;const r=f.another();await r.start();assert.deepEqual(ids(r),[1,2,3]);assert.equal(f.calls.length,count);await f.login('B',r);assert.deepEqual(ids(r),[4,5]);await f.logout(true,r);assert.deepEqual(ids(r),[4,5]);await f.login('A',r);assert.deepEqual(ids(r),[1,2,3]);
})
test('safe logout purges only A and does not display previous grant',async()=>{
 const f=fixture(),c=f.ctrl;await c.start();await f.login('B');await f.logout(true);await f.login('A');await f.logout(false);assert.equal(c.state.mode,'guest');assert.equal(f.store.rows.has(key(makeScope(c.serverKey,101))),false);assert.equal(f.store.rows.has(key(makeScope(c.serverKey,202))),true);await f.another().start();assert.deepEqual(ids(c),[])
})
test('unexpected token revocation never exposes prior retained profile',async()=>{
 const f=fixture(),c=f.ctrl;await c.start();await f.login('A');await f.logout(true);await f.login('B');f.setToken(null);await c.refreshIdentity();assert.equal(c.state.mode,'guest');assert.deepEqual(ids(c),[])
})
test('SSO hint blocks retained library until identity settles',async()=>{
 const f=fixture(),c=f.ctrl;await c.start();await f.login('A');await f.logout(true);f.setHint(true);await c.refreshIdentity();assert.equal(c.state.mode,'pending');assert.deepEqual(ids(c),[]);f.setHint(false);await c.refreshIdentity();assert.equal(c.state.mode,'retained')
})
test('late A request cannot write or render B',async()=>{
 const f=fixture(),c=f.ctrl;await c.start();await f.login('A');const release=f.hold();f.users.A.favorites=[tr(99)];const pending=c.sync('favorites');await f.login('B');release();await pending;assert.deepEqual(ids(c),[4,5]);assert.deepEqual(f.store.rows.get(key(makeScope(c.serverKey,101))).favorites.map(x=>x.id),[1,2,3])
})
test('failed list does not replace last valid snapshot with empty data',async()=>{
 const f=fixture(),c=f.ctrl;await c.start();await f.login('A');f.failures.add('favorites');assert.equal(await c.sync('favorites'),false);assert.deepEqual(ids(c),[1,2,3]);assert.equal(c.state.error,'sync')
})
test('confirmed mutation invalidates stale reads and applies cloud snapshot',async()=>{
 const f=fixture(),c=f.ctrl;await c.start();await f.login('A');const release=f.hold();const pending=c.sync('favorites');f.users.A.favorites=[tr(3),tr(9)];const mutation=c.confirmedMutation('favorites',c.capture());release();await Promise.all([pending,mutation]);assert.deepEqual(ids(c),[3,9])
})
test('download captured by A cannot attach to B, guest is isolated',async()=>{
 const f=fixture(),c=f.ctrl;await c.start();const g=c.captureDownload();assert.ok(await c.recordDownload(g,tr(9),'guest.wav'));await f.login('A');assert.equal(c.state.data.downloads.length,0);const a=c.captureDownload();await f.login('B');assert.equal(await c.recordDownload(a,tr(1),'a.wav'),false);assert.equal(c.state.data.downloads.length,0)
})
test('retained read-only download history not silently mutated',async()=>{
 const f=fixture(),c=f.ctrl;await c.start();await f.login('A');await f.logout(true);assert.equal(await c.recordDownload(c.captureDownload(),tr(2),'a.wav'),false)
})
test('tampered/mismatched grant cannot reveal another local profile',async()=>{
 const f=fixture(),c=f.ctrl;await c.start();await f.login('A');await f.logout(true);const old=JSON.parse(f.storage.get(c.pointerKey));f.storage.set(c.pointerKey,JSON.stringify({...old,ownerId:'202'}));await c.refreshIdentity();assert.equal(c.state.mode,'guest');assert.deepEqual(ids(c),[])
})
test('API requires server verified identity and rejects partial list',async()=>{
 const ctrl=new AbortController(), ctx={token:'test',guard:()=>true,signal:ctrl.signal};let responses=[{success:true,data:{user:{id:3}}},{success:true,favorites:[tr(1)],total:2}];const api=createLibraryApi('https://example.test',async()=>new Response(JSON.stringify(responses.shift()),{status:200}));assert.equal(await api.verify(ctx),3);await assert.rejects(api.favorites(ctx),/Incomplete/);await assert.rejects(api.verify({...ctx,guard:()=>false}),{name:'AbortError'})
})
test('API saved and owned playlists retain order, reject partial details',async()=>{
 const ctx={token:'test',guard:()=>true,signal:new AbortController().signal};const map={'/api/user/playlists':{playlists:[{id:5,musicCount:2}]},'/api/user/favorite-playlists':{playlists:[{id:6,musicCount:1}]},'/api/user/playlist/music/5':{musicList:[tr(2),tr(2)],total:2},'/api/user/favorite-playlists/6':{music:[tr(3)]}};const api=createLibraryApi('https://example.test',async url=>new Response(JSON.stringify({success:true,...map[new URL(url).pathname]}),{status:200}));const result=await api.playlists(ctx);assert.deepEqual(result.map(p=>[p.kind,p.tracks.map(t=>t.id)]),[['owned',[2,2]],['favorite',[3]]]);map['/api/user/playlist/music/5']={musicList:[tr(2)],total:1};await assert.rejects(api.playlists(ctx),/Playlist changed/)
})
