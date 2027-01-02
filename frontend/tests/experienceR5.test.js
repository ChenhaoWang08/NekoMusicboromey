import test from 'node:test'
import assert from 'node:assert/strict'
import { createScrollRestorer } from '../src/router/workspace.js'
import { fallbackCover } from '../src/utils/coverFallback.js'

for (const name of ['home','privacy','terms']) {
  test(name + ' 等高骨架替换后才还原，用户接管后不会抢回滚动位置', async () => {
    let busy = true, count = 0, update
    const main = { querySelector: () => busy }
    class Observer {
      constructor(fn) { update = fn }
      observe() { count++ }
      disconnect() { count-- }
    }
    const env = Object.assign(new EventTarget(), {
      innerHeight: 600, setTimeout, clearTimeout, ResizeObserver: Observer, MutationObserver: Observer,
      document: { querySelector: () => main, documentElement: { scrollHeight: 1500 } },
    })
    const restore = createScrollRestorer(env)
    const pos = { top: 620, left: 0 }
    const first = restore({name}, {}, pos)
    assert.equal(count, 2)
    env.dispatchEvent(new Event('touchstart'))
    assert.equal(await first, false)
    assert.equal(count, 0)
    const next = restore({name}, {}, pos)
    update()
    assert.equal(count, 2)
    busy = false
    update()
    assert.deepEqual(await next, {...pos, behavior:'instant'})
    assert.equal(count, 0)
  })
}

test('缺图直接使用站内已打包标志，失败不会循环重试', () => {
  let src = '/missing', writes = 0
  const img = { removeAttribute(key) { assert.equal(key,'srcset') }, getAttribute() { return src },
    set src(value) { src = value; writes++ } }
  fallbackCover(img)
  fallbackCover(img)
  assert.equal(src, '/logo.svg')
  assert.equal(writes, 1)
})
