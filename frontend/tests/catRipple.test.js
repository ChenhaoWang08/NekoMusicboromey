import test from 'node:test'
import assert from 'node:assert/strict'
import { backgroundAt, fits, planWave } from '../src/components/home/catRipple.js'

test('首页只允许布局留白，卡片、未知组件和页面外元素默认拒绝', () => {
  const main = { contains: target => !!target?.inside }
  const element = (name, inside = true) => ({ inside, matches: s => s.split(', ').includes(name) })
  assert.ok(backgroundAt(main, main))
  assert.ok(backgroundAt(main, element('.home-head')))
  for (const name of ['.playlist-card', '.cover-card', '.feature-panel', '.side-panel', 'button', 'img', '.future']) {
    assert.equal(backgroundAt(main, element(name)), false)
  }
  assert.equal(backgroundAt(main, element('.home-page', false)), false)
  assert.equal(backgroundAt(main, null), false)
})

test('整张猫脸与卡片留出两像素，过窄的间隙保持空白', () => {
  const boxes = [{ left: 0, right: 100, top: 0, bottom: 100 }]
  assert.equal(fits(110, 50, boxes), false)
  assert.equal(fits(111, 50, boxes), true)
  assert.equal(fits(108, 108, boxes), false)
  boxes.push({ left: 121, right: 200, top: 0, bottom: 100 })
  for (let x = 100; x <= 121; x++) assert.equal(fits(x, 50, boxes), false)
})

test('三圈较密且依次缓慢扩散，无遮挡时每波最多十二张', () => {
  const faces = planWave(0, 0, () => true, () => .1)
  assert.deepEqual(faces.map(f => Math.round(Math.hypot(f.x, f.y))), [34,34,34,94,94,94,94,164,164,164,164,164])
  assert.equal(new Set(faces.map(f => f.column)).size, 12)
  for (const [i, f] of faces.entries()) {
    assert.ok(f.column >= 0 && f.column < 12 && f.row >= 0 && f.row < 4)
    for (const other of faces.slice(0, i)) {
      assert.ok(Math.hypot(f.x - other.x, f.y - other.y) >= 36)
      assert.ok(f.delay >= other.delay && f.opacity <= other.opacity)
    }
  }
})

test('密集布局自动减量，无可用区域时不生成', () => {
  const faces = planWave(0, 0, (x, y) => Math.abs(y) < 5, () => 0)
  assert.ok(faces.length > 0 && faces.length < 12)
  assert.ok(faces.every(f => Math.abs(f.y) < 5))
  assert.deepEqual(planWave(0, 0, () => false), [])
})

// 外圈到达后仍留出完整淡出时间，避免波纹突然消失。
test('外圈半径略增，传播速度放慢，最后一圈完整淡出', () => {
  const faces = planWave(0, 0, () => true, () => .1)
  const delays = [...new Set(faces.map(f => f.delay))]
  assert.equal(delays.length, 3)
  assert.ok(delays[0] > 50)
  assert.ok(delays[1] - delays[0] > 250)
  assert.ok(delays[2] - delays[1] > 300)
  assert.ok(delays[2] > 600 && delays[2] + 300 < 930)
})
