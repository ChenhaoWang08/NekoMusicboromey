import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { runInNewContext } from 'node:vm'
import { ownsPlaylist } from '../src/utils/libraryPresentation.js'

// 只执行视图原有写入函数。所有请求均在内存中挂起，绝不访问实际账号。
const actions = [
  ['UserFavoritesView','removeFavorite',3],
  ['UserPlaylistsView','handleEditPlaylist'],
  ['UserPlaylistsView','handleDeletePlaylist'],
  ['PlaylistDetailView','addMusicToPlaylist',{id:3}],
  ['PlaylistDetailView','removeMusic',3],
  ['CreatePlaylistView','handleCreatePlaylist'],
]
function setup(view, name, owner = true) {
  const source = readFileSync(new URL('../src/views/'+view+'.vue', import.meta.url),'utf8')
  const match = source.match(new RegExp('(?:async function '+name+'\\(|const '+name+' = async )[^]*?\\n\\}'))
  assert.ok(match,name)
  const ref=value=>({value})
  const row={id:7,userId:owner?1:2,name:'A'}
  const calls=[], notices=[], refresh=[]
  let token='A'
  const getToken=()=>token
  const verifiedUser=()=>token==='A'?{id:1}:{id:2}
  const pending=Promise.withResolvers()
  const pendingIds = new Set()
  const ctx={
    getToken, localStorage:{getItem:getToken}, verifiedUser, currentSession:()=>token==='A',
    isPlaylistOwner:p=>ownsPlaylist(verifiedUser(),p), canEdit:()=>ownsPlaylist(verifiedUser(),row),
    currentPlaylist:ref(row),playlistToDelete:ref(row),editForm:ref({...row}),playlistId:ref(7),
    playlistName:ref('A'),playlistDescription:ref(''),favorites:ref([{id:3},{id:4}]),
    submitting:ref(false),writing:ref(false),beginFavoriteRemoval:(_,id)=>{
      if(pendingIds.has(id)) return null
      pendingIds.add(id)
      return ()=>pendingIds.delete(id)
    },revision:1,request:1,loadedFor:'A',mounted:true,
    fetch:(_url,opts)=>{calls.push(opts);return pending.promise},API_CONFIG:{BASE_URL:''},
    confirm:()=>true,t:k=>k,console:{error(){}},toast:{success:m=>notices.push(m),error:m=>notices.push(m)},
    router:{push:m=>refresh.push(m)},fetchPlaylists:()=>refresh.push(1),fetchPlaylistDetail:()=>refresh.push(1),
    closeAddMusicDialog(){},closeEditDialog(){},closeDeleteConfirm(){}
  }
  const run=runInNewContext(match[0]+'\n;'+name,ctx)
  return {ctx,run,calls,notices,refresh,pending,switchUser:()=>{token='B'}}
}
for (const [view,name,arg] of actions) {
  test(name+'：成功只确认一次，使用当前身份并刷新对应列表',async()=>{
    const f=setup(view,name)
    const task=f.run(arg)
    f.pending.resolve(Response.json({success:true}))
    await task
    assert.equal(f.calls.length,1)
    assert.equal(f.calls[0].headers.Authorization,'A')
    assert.equal(f.notices.length,1)
    if(name==='removeFavorite') assert.deepEqual(f.ctx.favorites.value.map(m=>m.id),[4])
    else assert.equal(f.refresh.length,1)
  })
  test(name+'：慢请求连点仅提交一次，拒绝后可重试',async()=>{
    const f=setup(view,name)
    const tasks=[f.run(arg),f.run(arg)]
    f.pending.resolve({ok:false,json:async()=>({success:true})})
    await Promise.all(tasks)
    assert.equal(f.calls.length,1)
    assert.equal(f.notices.length,1)
    assert.deepEqual(f.refresh,[])
    assert.equal(f.ctx.favorites.value.length,2)
    await f.run(arg)
    assert.equal(f.calls.length,2)
  })
  test(name+'：切换账号后忽略旧成功及异常',async()=>{
    for(const reject of [false,true]){
      const f=setup(view,name)
      const task=f.run(arg)
      assert.equal(f.calls.length,1)
      f.switchUser()
      if(reject) f.pending.reject(new TypeError('offline'))
      else f.pending.resolve(Response.json({success:true}))
      await task
      assert.deepEqual(f.notices,[])
      assert.deepEqual(f.refresh,[])
      assert.equal(f.ctx.favorites.value.length,2)
    }
  })
  if (view==='PlaylistDetailView'||view==='UserPlaylistsView') test(name+'：非所有者不写入',async()=>{
    const f=setup(view,name,false)
    f.pending.resolve(Response.json({success:false}))
    await f.run(arg)
    assert.equal(f.calls.length,0)
  })
}
