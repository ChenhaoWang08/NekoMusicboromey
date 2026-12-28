// 只有透明的首页布局容器允许绘制。新增的卡片默认按整块遮挡处理。
const gaps = '.home-page, .home-head, .section-head, .home-layout, .home-main, .home-side, .section-block, .playlist-grid, .cover-rail'
const size = 18
const half = size / 2
// 波前传播的是显隐包络，而不是把猫脸当作向外抛射的粒子。
const radius = 200
export const rippleMotion = Object.freeze({
  speed: .115, // px/ms
  lifetime: 600,
  rise: 240,
  fall: 360,
  minSpacing: 32,
  maxVisible: 16,
})
const rings = [[26, 4], [62, 6], [98, 8], [134, 8], [170, 8]]
const arrival = distance => (distance - 20) / rippleMotion.speed
export const waveLifetime = Math.ceil(arrival(rings.at(-1)[0]) + rippleMotion.lifetime)
const width = radius * 2
const angles = Math.PI * 2
const smooth = t => t * t * (3 - 2 * t)

// 在固定位置缓慢升起和衰减，起止导数均为零；用时间而非帧数推进。
export function sampleFace(face, elapsed) {
  const age = elapsed - face.delay
  if (age <= 0 || age >= rippleMotion.lifetime) return null
  const t = age <= rippleMotion.rise
    ? age / rippleMotion.rise
    : (rippleMotion.lifetime - age) / rippleMotion.fall
  return { x: face.x, y: face.y, alpha: face.opacity * smooth(t) }
}

export function backgroundAt(main, target) {
  return target === main || (main.contains(target) && target.matches(gaps))
}

function obstacles(container, result = []) {
  for (const child of container.children) {
    if (child.matches('.n-ambient, .cat-ripples')) continue
    if (child.matches(gaps)) obstacles(child, result)
    else result.push(child.getBoundingClientRect())
  }
  return result
}

// 检查整张猫脸并在卡片边缘多留两像素。上下浮层还需按视口命中测试。
export function fits(x, y, boxes) {
  const pad = half + 2
  return !boxes.some(b => x + pad > b.left && x - pad < b.right &&
    y + pad > b.top && y - pad < b.bottom)
}

function clearSpot(main, boxes, x, y) {
  if (!fits(x, y, boxes)) return false
  for (const dx of [-half, half]) {
    for (const dy of [-half, half]) {
      if (!backgroundAt(main, document.elementFromPoint(x + dx, y + dy))) return false
    }
  }
  return true
}

export function planWave(x, y, available, random = Math.random) {
  const faces = []
  const start = random() * angles
  const first = Math.floor(random() * 12)
  for (const [ring, [distance, count]] of rings.entries()) {
    // 圆周变长时增加采样点，但外圈密度和振幅自然下降。
    const opacity = .32 * Math.sqrt(26 / distance)
    // 窄留白里沿圆周寻找空位，不够一整张就少画。
    for (let j = 0; j < count; j++) {
      for (const offset of [0, .28, -.28, .57, -.57]) {
        const angle = start + (ring % 2) * Math.PI / count + j * angles / count + offset
        const dx = Math.cos(angle), dy = Math.sin(angle)
        const cx = x + distance * dx, cy = y + distance * dy
        if (!available(cx, cy) || faces.some(f => Math.hypot(f.x - cx, f.y - cy) < rippleMotion.minSpacing)) continue
        const index = faces.length
        faces.push({
          x: cx, y: cy, opacity, delay: arrival(distance),
          column: (first + index * 5) % 12,
          row: (random() < .2 ? 2 : 0) + (index % 5 === 2 ? 1 : 0),
        })
        break
      }
    }
  }
  return faces
}

export function attachRipples(layer, atlas) {
  const main = layer.closest('main')
  const slots = Array.from(layer.children, canvas => ({ canvas, ctx: canvas.getContext('2d') }))
  if (!main || slots.some(s => !s.ctx)) return () => {}
  const abort = new AbortController()
  const media = matchMedia('(hover: hover) and (pointer: fine) and (prefers-reduced-motion: no-preference) and (forced-colors: none)')
  let anchor, lastMove = -Infinity, lastWave = -Infinity, lastDraw = -Infinity, frame = 0

  function clear(slot) {
    slot.canvas.hidden = true
    slot.faces = null
  }

  function reset() {
    cancelAnimationFrame(frame)
    frame = 0
    anchor = null
    slots.forEach(clear)
  }

  function draw(now) {
    frame = 0
    if (now - lastDraw < 1000 / 60 - 1) {
      frame = requestAnimationFrame(draw)
      return
    }
    lastDraw = now
    if (document.querySelector('[aria-modal="true"], dialog[open], .search-panel, [role="menu"]:not([hidden])')) {
      reset()
      return
    }
    const boxes = obstacles(main)
    const painted = []
    for (const slot of slots) {
      if (!slot.faces) continue
      const elapsed = now - slot.start
      if (elapsed >= waveLifetime) {
        clear(slot)
        continue
      }
      const { ctx, left, top } = slot
      ctx.clearRect(0, 0, width, width)
      for (const face of slot.faces) {
        const sample = sampleFace(face, elapsed)
        if (!sample || painted.length >= rippleMotion.maxVisible) continue
        const { x, y, alpha } = sample
        // 每帧仍检查整张猫脸及卡片；不因密度而牺牲交互避让。
        if (!clearSpot(main, boxes, x, y)) continue
        painted.push({ x, y })
        ctx.globalAlpha = alpha
        ctx.drawImage(atlas, face.column * 48, face.row * 48, 48, 48, x - left - half, y - top - half, size, size)
      }
    }
    if (slots.some(s => s.faces)) frame = requestAnimationFrame(draw)
  }

  function move(event) {
    if (event.pointerType !== 'mouse' || event.buttons || !media.matches ||
        !atlas.naturalWidth || !backgroundAt(main, event.target)) {
      anchor = null
      return
    }
    const { clientX: x, clientY: y } = event
    const now = performance.now()
    if (!anchor || now - lastMove > 300) anchor = { x, y, first: true }
    lastMove = now
    // 一次只释放一波，禁止鼠标快速移动时叠成烟花；不积压待播放波纹。
    if (slots.some(s => s.faces)) return
    if (now - lastWave < 500 || Math.hypot(anchor.x - x, anchor.y - y) < (anchor.first ? 12 : 48)) return
    const slot = slots.find(s => !s.faces)
    if (!slot) return
    const boxes = obstacles(main)
    const faces = planWave(x, y, (cx, cy) => clearSpot(main, boxes, cx, cy))
    anchor = { x, y }
    lastWave = now
    if (!faces.length) return
    const left = Math.round(x) - radius, top = Math.round(y) - radius
    Object.assign(slot, { faces, start: now, left, top })
    const { canvas, ctx } = slot
    const scale = Math.min(window.devicePixelRatio || 1, 1.5)
    canvas.width = canvas.height = Math.round(width * scale)
    ctx.scale(scale, scale)
    canvas.style.transform = `translate(${left}px, ${top}px)`
    canvas.hidden = false
    if (!frame) frame = requestAnimationFrame(draw)
  }

  const options = { passive: true, signal: abort.signal }
  main.addEventListener('pointermove', move, options)
  main.addEventListener('pointerleave', reset, options)
  media.addEventListener('change', reset, options)
  document.addEventListener('visibilitychange', reset, options)
  document.addEventListener('scroll', reset, { ...options, capture: true })
  for (const name of ['pointerdown', 'blur', 'resize', 'pagehide']) {
    window.addEventListener(name, reset, options)
  }
  return () => {
    abort.abort()
    reset()
  }
}
