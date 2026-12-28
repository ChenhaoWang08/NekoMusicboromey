import assert from 'node:assert/strict'
import { test } from 'node:test'
import { disconnectMusic, loadMusicKit, ownsMusicSession, rememberMusicSession } from '../src/utils/appleMusicKit.js'

test('按需加载 Apple 官方 SDK，合并并发加载，网络失败后可以重试', async t => {
  const scripts = []
  globalThis.window = { setTimeout }
  globalThis.document = {
    createElement(tag) {
      assert.equal(tag, 'script')
      return { remove() { scripts.splice(scripts.indexOf(this), 1) } }
    },
    head: { appendChild(script) { scripts.push(script) } },
  }
  t.after(() => {
    delete globalThis.window
    delete globalThis.document
  })
  const initial = loadMusicKit()
  assert.equal(initial, loadMusicKit())
  assert.equal(scripts.length, 1)
  assert.equal(scripts[0].src, 'https://js-cdn.music.apple.com/musickit/v3/musickit.js')
  scripts[0].onerror()
  await assert.rejects(initial, /无法加载/)
  assert.equal(scripts.length, 0)
  const retry = loadMusicKit()
  window.MusicKit = { configure() {} }
  scripts[0].onload()
  assert.equal(await retry, window.MusicKit)
  assert.equal(await loadMusicKit(), window.MusicKit)
  assert.equal(scripts.length, 1)
})

test('只记录本站账号，切换账号不复用授权，断开后清除关联', async t => {
  const values = new Map()
  globalThis.localStorage = {
    getItem: key => values.get(key),
    setItem: (key, value) => values.set(key, value),
    removeItem: key => values.delete(key),
  }
  t.after(() => { delete globalThis.localStorage })
  assert.equal(ownsMusicSession(7), false)
  rememberMusicSession(7)
  assert.deepEqual([...values.values()], ['7'])
  assert.equal(ownsMusicSession(7), true)
  assert.equal(ownsMusicSession(8), false)
  const unauthorize = t.mock.fn(async () => {})
  await disconnectMusic({ unauthorize })
  assert.equal(unauthorize.mock.callCount(), 1)
  assert.equal(ownsMusicSession(7), false)
  assert.equal(values.size, 0)
})
