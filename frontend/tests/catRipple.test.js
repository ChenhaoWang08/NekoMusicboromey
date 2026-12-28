import test from 'node:test'
import assert from 'node:assert/strict'
import { backgroundAt, fits, planWave, sampleFace, rippleMotion, waveLifetime } from '../src/components/home/catRipple.js'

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

test('五个同心采样圈依次到达，圆周更长时增加猫脸但外圈更淡', () => {
  const faces = planWave(0, 0, () => true, () => .1)
  const counts = new Map()
  for (const f of faces) {
    const r = Math.round(Math.hypot(f.x, f.y))
    counts.set(r, (counts.get(r) || 0) + 1)
  }
  assert.deepEqual([...counts], [[26,4],[62,6],[98,8],[134,8],[170,8]])
  assert.equal(faces.length, 34)
  for (const [index, f] of faces.entries()) {
    assert.ok(f.column >= 0 && f.column < 12 && f.row >= 0 && f.row < 4)
    for (const other of faces.slice(0, index)) {
      assert.ok(Math.hypot(f.x - other.x, f.y - other.y) >= rippleMotion.minSpacing)
      assert.ok(f.delay >= other.delay && f.opacity <= other.opacity)
    }
  }
})

test('波峰经过固定位置，坐标不跳动，显隐连续且完整', () => {
  const faces = planWave(0, 0, () => true, () => .1)
  const f = faces[0]
  assert.equal(sampleFace(f, f.delay), null)
  assert.equal(sampleFace(f, f.delay + rippleMotion.lifetime), null)
  const samples = [1, 60, 120, 240, 360, 480, 599].map(age => sampleFace(f, f.delay + age))
  assert.ok(samples.every(s => s.x === f.x && s.y === f.y))
  const a = samples.map(s => s.alpha)
  assert.ok(a[0] < a[1] && a[1] < a[2] && a[2] < a[3])
  assert.ok(Math.abs(a[3] - f.opacity) < 1e-9)
  assert.ok(a[3] > a[4] && a[4] > a[5] && a[5] > a[6])
  assert.ok(a[0] < .001 && a[6] < .001)
})

test('传播速度减半，外圈完整衰减，并发显现不超过十六张', () => {
  const faces = planWave(0, 0, () => true, () => .1)
  const delays = [...new Set(faces.map(f => f.delay))]
  assert.equal(rippleMotion.speed, .115)
  assert.equal(delays.length, 5)
  for (let i = 1; i < delays.length; i++) {
    assert.ok(Math.abs(delays[i] - delays[i-1] - 36/.115) < 1e-8)
  }
  assert.ok(delays.at(-1) + rippleMotion.lifetime <= waveLifetime)
  assert.ok(waveLifetime >= 1900 && waveLifetime <= 2000)
  for (let t = 0; t <= waveLifetime; t++) {
    assert.ok(faces.filter(f => sampleFace(f, t)).length <= rippleMotion.maxVisible)
  }
})

test('窄留白自动减量，无可用区域时不生成', () => {
  const faces = planWave(0, 0, (x, y) => Math.abs(y) < 5, () => 0)
  assert.ok(faces.length > 0 && faces.length < 34)
  assert.ok(faces.every(f => Math.abs(f.y) < 5))
  assert.deepEqual(planWave(0, 0, () => false), [])
})
