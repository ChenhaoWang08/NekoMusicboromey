import test from 'node:test'
import assert from 'node:assert/strict'
import { backgroundAt, fits, planWave, sampleFace, rippleMotion, waveLifetime, maxSources, createRippleTrail, canvasResolution, attachRipples } from '../src/components/home/catRipple.js'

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

test('鼠标移动时采样点保持原位置和表情，间距与半径有界', () => {
  const a = planWave(0, 0), b = new Map(planWave(20, 15).map(f => [f.key, f]))
  assert.ok(a.length > 30 && a.length < 100)
  assert.ok(a.some(f => b.has(f.key)))
  for (const [i, f] of a.entries()) {
    assert.ok(Math.hypot(f.x, f.y) < rippleMotion.radius)
    assert.ok(f.column >= 0 && f.column < 12 && f.row >= 0 && f.row < 4)
    if (b.has(f.key)) for (const prop of ['x', 'y', 'column', 'row']) assert.equal(b.get(f.key)[prop], f[prop])
    for (const other of a.slice(0, i)) assert.ok(Math.hypot(f.x - other.x, f.y - other.y) >= 40)
  }
})

test('波前显隐平滑、传播到远处更晚，边缘振幅衰减', () => {
  const nodes = planWave(0, 0)
  const near = nodes.find(f => f.x === 0 && f.y === 0)
  const far = nodes.find(f => f.x === 160 && f.y === 0)
  assert.ok(far.delay > near.delay && far.opacity < near.opacity)
  const ages = [0, 1, 120, 240, 420, 599, 600]
  const a = ages.map(age => sampleFace(near, near.delay + age))
  assert.equal(a[0], 0); assert.equal(a[6], 0)
  assert.ok(a[1] < a[2] && a[2] < a[3] && a[3] > a[4] && a[4] > a[5])
  assert.ok(Math.abs(a[3] - near.opacity) < 1e-9)
  assert.ok(a[1] < .001 && a[5] < .001)
})

test('连续滑动不用等待前一波完成，重复事件不会增加波源', () => {
  const trail = createRippleTrail()
  assert.equal(trail.emit(0, 0, 0), 'ok')
  assert.equal(trail.emit(20, 0, 20), 'rate')
  assert.equal(trail.emit(20, 0, 80), 'ok')
  assert.equal(trail.emit(20, 0, 160), 'near')
  assert.equal(trail.emit(40, 0, 160), 'ok')
  assert.equal(trail.active, 3)
  assert.ok(trail.sample(400).length > 0)
  trail.sample(160 + waveLifetime)
  assert.equal(trail.active, 0)
})

test('重叠波纹共用猫脸并限制亮度，站内遮挡点不输出', () => {
  const trail = createRippleTrail()
  trail.emit(0, 0, 0); trail.emit(20, 0, 80)
  const samples = trail.sample(320)
  assert.ok(samples.length > 0)
  assert.equal(new Set(samples.map(s => s.face.key)).size, samples.length)
  for (const { alpha } of samples) assert.ok(alpha <= .30 && alpha >= 0)
  assert.deepEqual(trail.sample(320, () => false), [])
})

test('十秒高频滑动时扰动、每帧绘制数量和画布像素都有硬上限', () => {
  const trail = createRippleTrail()
  let accepted = 0, nonEmpty = 0
  for (let t = 0; t < 10000; t += 4) {
    if (trail.emit(t * .8, 100 + 60 * Math.sin(t / 130), t) === 'ok') accepted++
    if (t % 32 === 0) {
      const visible = trail.sample(t)
      if (visible.length) nonEmpty++
      assert.ok(trail.active <= maxSources)
      assert.ok(visible.length <= rippleMotion.maxVisible)
    }
  }
  assert.ok(accepted > 100 && accepted <= 125)
  assert.ok(nonEmpty > 300)
  trail.sample(10000 + waveLifetime)
  assert.equal(trail.active, 0)
  trail.reset(); assert.equal(trail.active, 0)
  for (const [w, h, dpr] of [[1920,1080,2],[3840,2160,3],[800,600,1]]) {
    const res = canvasResolution(w, h, dpr)
    assert.ok(res.width * res.height <= rippleMotion.maxPixels)
  }
})

test('模拟首页事件：连续移动出波、卡片不触发、停止后自动停帧', t => {
  const handlers = new Map(), frames = new Map()
  let sequence = 0, target, painted = 0, peak = 0
  const listen = (name, fn) => handlers.set(name, fn)
  const main = { children: [], addEventListener: listen, contains: () => false }
  target = main
  const ctx = { clearRect() {}, setTransform() {}, drawImage() { painted++ } }
  const canvas = { width: 300, height: 150, hidden: true, getContext: () => ctx }
  const layer = { closest: () => main, querySelector: () => canvas, clientWidth: 1280, clientHeight: 720 }
  const media = { matches: true, addEventListener: listen }
  const globals = {
    window: { devicePixelRatio: 2, addEventListener: listen },
    document: { hidden: false, querySelector: () => null, elementFromPoint: () => target, addEventListener: listen },
    matchMedia: () => media,
    requestAnimationFrame: fn => { frames.set(++sequence, fn); return sequence },
    cancelAnimationFrame: id => frames.delete(id),
  }
  const saved = Object.fromEntries(Object.keys(globals).map(k => [k, Object.getOwnPropertyDescriptor(globalThis, k)]))
  for (const [key, value] of Object.entries(globals)) Object.defineProperty(globalThis, key, { configurable: true, writable: true, value })
  t.after(() => { for (const key of Object.keys(globals)) { if (saved[key]) Object.defineProperty(globalThis, key, saved[key]); else delete globalThis[key] } })
  const dispose = attachRipples(layer, { naturalWidth: 576 })
  const move = (x, y) => handlers.get('pointermove')({ pointerType: 'mouse', buttons: 0, target, clientX: x, clientY: y })
  function tick(now) {
    const callbacks = [...frames.values()]; frames.clear(); painted = 0
    for (const fn of callbacks) fn(now)
    peak = Math.max(peak, painted)
    assert.ok(frames.size <= 1)
    return painted
  }
  let visibleFrames = 0
  for (let now = 0; now < 3000; now += 34) { move(100 + now / 4, 300); if (tick(now)) visibleFrames++ }
  assert.ok(visibleFrames > 75 && peak <= rippleMotion.maxVisible)
  target = { matches: () => false }
  move(600, 300)
  for (let now = 3000; now < 5100; now += 34) tick(now)
  assert.equal(frames.size, 0); assert.equal(canvas.hidden, true)
  move(600, 300); assert.equal(frames.size, 0)
  target = main; move(600, 300); tick(5200); tick(5234)
  handlers.get('blur')(); assert.equal(frames.size, 0); assert.equal(canvas.hidden, true)
  dispose(); assert.equal(canvas.width, 1)
})
