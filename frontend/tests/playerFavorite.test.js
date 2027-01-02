import test from 'node:test'
import assert from 'node:assert/strict'
import { ref, nextTick } from 'vue'
import { readFileSync } from 'node:fs'

function fixture(token) {
  globalThis.owner = token
  globalThis.remoteVersion = ref(0)
  globalThis.localStorage = { getItem: () => token.value }
  const code = readFileSync(new URL('../src/composables/usePlayerFavorite.js', import.meta.url), 'utf8')
    .replace("import { remoteFavoritesVersion } from '@/localLibrary/runtime.js'", 'const remoteFavoritesVersion = globalThis.remoteVersion')
    .replace("from 'vue'", 'from "' + import.meta.resolve('vue') + '"')
    .replace("import { useAuth } from './useAuth.js'", 'const useAuth = () => ({token:globalThis.owner})')
    .replace("import API_CONFIG from '@/config/apiConfig.js'", 'const API_CONFIG = { BASE_URL: "" }')
    .replace("import { t } from '@/i18n'", 'const t = key => key')
    .replace('@/utils/requestDeadline.js', new URL('../src/utils/requestDeadline.js', import.meta.url).href)
  return import('data:text/javascript;base64,' + Buffer.from(code + '\n// ' + token.value).toString('base64'))
}

test('底栏和详情共用收藏，连点去重，切歌与换号隔离，读取失败不写入', async () => {
  const token = ref('A')
  const { usePlayerFavorite } = await fixture(token)
  let reads = 0, writes = [], fail = false
  globalThis.fetch = async (_, opts) => {
    if (opts.method) return new Promise(resolve => writes.push({opts, resolve}))
    reads++
    if (fail) throw new TypeError()
    return Response.json({success:true, favorites:[]})
  }
  const music = ref({id:1}), n = ref(3), other = ref(3)
  const toast = {success(){}, error(){}}
  const a = usePlayerFavorite(music, n, toast)
  const b = usePlayerFavorite(ref({id:1}), other, toast)
  const flush = () => new Promise(resolve => setImmediate(resolve))
  await flush()
  assert.equal(reads,1)
  const requests = Promise.all([a.toggleFavorite(), b.toggleFavorite()])
  assert.equal(writes.length,1)
  assert.equal(writes[0].opts.method,'POST')
  music.value = {id:2}
  await nextTick()
  writes[0].resolve(Response.json({success:true}))
  await requests
  assert.equal(a.isFavorite.value,false)
  assert.equal(b.isFavorite.value,true)
  assert.deepEqual([n.value,other.value],[3,4])
  const remove = b.toggleFavorite()
  assert.equal(writes[1].opts.method,'DELETE')
  fail = true
  token.value = 'B'
  writes[1].resolve(Response.json({success:true}))
  await remove
  await flush()
  await b.toggleFavorite()
  assert.equal(writes.length,2)
  assert.equal(b.isFavorite.value,false)
  assert.equal(other.value,4)
})

test('已有快照后再次读取失败或分页不全，保留显示且不发错方向的写请求', async () => {
  const token = ref('C')
  const { usePlayerFavorite } = await fixture(token)
  let writes = 0, result = { success:true, favorites:[{id:1},{id:2}] }
  globalThis.fetch = async (_, opts) => {
    if (opts.method) { writes++; return Response.json({success:true}) }
    if (!result) throw new TypeError()
    return Response.json(result)
  }
  const music = ref({id:1})
  const page = usePlayerFavorite(music,ref(1),{success(){},error(){}})
  const flush = () => new Promise(resolve => setImmediate(resolve))
  await flush()
  assert.equal(page.isFavorite.value,true)
  result = null
  music.value = {id:2}
  await flush()
  await page.toggleFavorite()
  assert.equal(writes,0)
  for (const body of [{hasMore:true},{total:2},{nextCursor:'next'},{favorites:[{}]}]) {
    result = {success:true,favorites:[],...body}
    await page.toggleFavorite()
    assert.equal(page.isFavorite.value,true)
    assert.equal(writes,0)
  }
  result = {success:true,favorites:[{id:2}]}
  await page.toggleFavorite()
  assert.equal(writes,1)
  assert.equal(page.isFavorite.value,false)
})

test('收藏页与播放器共用写入锁，取消后图标和数量同步，旧读取不覆盖', async () => {
  const token = ref('list-A')
  const { usePlayerFavorite, beginFavoriteRemoval, onPlayerFavoriteChange } = await fixture(token)
  const track = ref({ id: 3 }), count = ref(8)
  const delayed = Promise.withResolvers()
  let reads = 0, writes = 0, updates = 0
  globalThis.fetch = async (_, opts) => {
    if (opts.method) { writes++; return Response.json({success:true}) }
    if (++reads === 2) return delayed.promise
    return Response.json({success:true,favorites:[{id:3}]})
  }
  const flush = () => new Promise(resolve => setImmediate(resolve))
  const page = usePlayerFavorite(track,count,{success(){},error(){}})
  await flush()
  assert.equal(page.isFavorite.value,true)
  const stop = onPlayerFavoriteChange(()=>updates++)
  track.value = {id:4}
  await flush()
  const finish = beginFavoriteRemoval('list-A',3)
  assert.equal(beginFavoriteRemoval('list-A',3),null)
  track.value = {id:3}
  await nextTick()
  assert.equal(page.favoriteBusy.value,true)
  await page.toggleFavorite()
  assert.equal(writes,0)
  finish(true)
  delayed.resolve(Response.json({success:true,favorites:[{id:3}]}))
  await flush()
  assert.equal(page.isFavorite.value,false)
  assert.equal(count.value,7)
  assert.equal(updates,0)
  token.value='list-B'
  await flush()
  assert.equal(beginFavoriteRemoval('list-A',3),null)
  await page.toggleFavorite()
  await nextTick()
  assert.equal(updates,1)
  stop()
})

test('跨标签收藏变更只补读，等待未完成的操作结束且不重放写入', async () => {
  const token = ref('remote')
  const { usePlayerFavorite } = await fixture(token)
  const flush = () => new Promise(resolve => setImmediate(resolve))
  const finish = Promise.withResolvers()
  let reads = 0, writes = 0, favorites = []
  globalThis.fetch = async (_, options) => {
    if (options.method) { writes++; return finish.promise }
    reads++
    return Response.json({success:true, favorites})
  }
  const player = usePlayerFavorite(ref({id:7}),ref(0),{success(){},error(){}})
  await flush()
  favorites = [{id:7}]
  globalThis.remoteVersion.value++
  await flush()
  assert.equal(player.isFavorite.value, true)
  const pending = player.toggleFavorite()
  globalThis.remoteVersion.value++
  globalThis.remoteVersion.value++
  assert.equal(reads, 2)
  finish.resolve(Response.json({success:true}))
  await pending
  await flush()
  assert.equal(player.isFavorite.value, true)
  assert.equal(reads, 3)
  assert.equal(writes, 1)
})
