import test from 'node:test'
import assert from 'node:assert/strict'
import { setImmediate as flush } from 'node:timers/promises'
import { createDiscovery, artwork, durationText, tracks } from '../src/components/home/discovery.js'

function setup(t) {
  let token = null
  const requests = [], plays = [], notices = []
  // 即使请求已取消也允许模拟服务器返回，用于验证旧结果被丢弃。
  t.mock.method(globalThis, 'fetch', (url, options) => new Promise(resolve => {
    requests.push({ url, options, reply: (body, status = 200) => resolve(Response.json({ success: true, ...body }, { status })) })
  }))
  const state = createDiscovery({
    api: path => '/api/' + path, getToken: () => token,
    musicCoverUrl: item => item.coverUrl || '/cover/' + item.id,
    resolveCoverPath: url => url, t: key => key,
    playTracks: (list, index) => plays.push([list.map(m => m.id), index]),
    playTrackInList: (song, list) => plays.push([list.map(m => m.id), song.id]),
    toast: { error: msg => notices.push(msg), warning: msg => notices.push(msg) },
  })
  t.after(state.dispose)
  return { state, requests, plays, notices, login(value) { token = value; state.syncIdentity() } }
}

test('只按服务端顺序取可播曲目，保留带版本号封面，忽略损坏项', () => {
  const item = { id: 4, coverUrl: '/cover/4?v=9' }
  assert.deepEqual(tracks([item, null, { id: '4' }, { id: 2, playable: false }, { id: 0 }, { id: 1 }]), [item, { id: 1 }])
  assert.equal(durationText(270), '4:30')
  assert.equal(durationText(undefined), '')
})

test('歌单封面不重复填充，缺图使用现有回退路径', () => {
  assert.deepEqual(artwork({ coverUrls: ['a', 'a', 'b', 'c'] }), ['a'])
  assert.deepEqual(artwork({ coverUrls: ['a', 'b', null, 'c', 'd', 'e'] }), ['a', 'b', 'c', 'd'])
  assert.deepEqual(artwork({ firstMusicCover: 'cover' }), ['cover'])
})

test('游客只请求一次歌单，热门与最新分别降级和重试', async t => {
  const { state, requests, login, plays } = setup(t)
  login(null)
  login(null)
  assert.equal(requests.length, 1)
  assert.equal(requests[0].options.cache, 'no-store')
  assert.deepEqual(requests[0].options.headers, {})
  state.loadPublic('ranking')
  state.loadPublic('latest')
  requests[1].reply({}, 503)
  requests[2].reply({ data: [{ id: 9 }] })
  await flush()
  assert.equal(state.failed.value.ranking, true)
  assert.equal(state.recent.value[0].id, 9)
  const retry = state.loadPublic('ranking')
  requests[3].reply({ data: [{ id: 4 }, { id: 6 }] })
  await retry
  assert.equal(state.hero.value.id, 4)
  state.playHero()
  state.playSong(state.hot.value[1], state.hot.value)
  assert.deepEqual(plays, [[[4,6],0], [[4,6],6]])
})

test('每日推荐采用 musicId，账号轮换清空旧数据并忽略迟到响应', async t => {
  const { state, requests, login, plays } = setup(t)
  login('A')
  requests[0].reply({ data: [{ musicId: 31, id: 111 }] })
  requests[1].reply({ personalized: true, data: [{ id: 1, name: 'A' }] })
  await flush()
  state.playHero()
  assert.deepEqual(plays, [[[31],0]])
  state.loadPlaylists()
  assert.equal(state.playlists.value.length, 1)
  login('B')
  assert.equal(state.hero.value, undefined)
  assert.equal(state.playlists.value.length, 0)
  login(null)
  requests[5].reply({ data: [{ id: 3, name: '游客' }] })
  requests[2].reply({ data: [{ id: 1, name: '旧账号' }] })
  requests[3].reply({ data: [{ musicId: 22 }] })
  requests[4].reply({ data: [{ id: 2, name: 'B' }] })
  await flush()
  assert.equal(state.playlists.value[0].name, '游客')
  assert.equal(state.hasDaily.value, false)
})

test('过期身份只对推荐歌单重试一次游客请求，换一批失败保留原内容', async t => {
  const { state, requests, login } = setup(t)
  login('A')
  requests[0].reply({}, 401)
  requests[1].reply({}, 401)
  await flush()
  assert.equal(requests.length, 3)
  assert.deepEqual(requests[2].options.headers, {})
  requests[2].reply({ data: [{ id: 9, name: '原内容' }] })
  await flush()
  state.loadPlaylists()
  state.loadPlaylists()
  assert.equal(requests.length, 4)
  assert.match(requests[3].url, /refresh=true/)
  requests[3].reply({ success: false })
  await flush()
  assert.equal(state.playlists.value[0].id, 9)
  assert.equal(state.failed.value.playlists, true)
})

test('歌单只在点播时取曲目，快速切换、重复点击、部分不可播只触发一次播放', async t => {
  const { state, requests, plays } = setup(t)
  state.playPlaylist(4)
  state.playPlaylist(4)
  state.playPlaylist(7)
  assert.equal(requests.length, 2)
  assert.equal(requests[1].url, '/api/user/playlist/music/7')
  requests[1].reply({ musicList: [{ id: 1, playable: false }, { id: 8 }, { id: 5 }] })
  requests[0].reply({ musicList: [{ id: 4 }] })
  await flush()
  assert.deepEqual(plays, [[[8,5],0]])
})

test('空歌单、离开首页及后点的单曲均不能被迟到的歌单覆盖', async t => {
  const { state, requests, plays, notices } = setup(t)
  state.playPlaylist(1)
  requests[0].reply({ musicList: [] })
  await flush()
  assert.equal(notices.length, 1)
  state.playPlaylist(2)
  state.playSong({ id: 9 }, [{ id: 9 }])
  requests[1].reply({ musicList: [{ id: 5 }] })
  state.playPlaylist(3)
  state.dispose()
  requests[2].reply({ musicList: [{ id: 4 }] })
  await flush()
  assert.deepEqual(plays, [[[9],9]])
})

test('歌单详情的响应式封面失败时清除旧候选，默认图失败不会重复赋值', async () => {
  const { fallbackCover } = await import('../src/utils/coverFallback.js')
  const attrs = { src: '/broken', srcset: '/broken?size=160 160w' }
  let writes = 0
  const image = {
    removeAttribute(key) { delete attrs[key] },
    getAttribute(key) { return attrs[key] },
    set src(value) { assert.ok(!attrs.srcset); attrs.src = value; writes++ },
  }
  fallbackCover(image, '/cover/0')
  fallbackCover(image, '/cover/0')
  assert.equal(writes, 1)
  assert.equal(attrs.src, '/cover/0')
})
