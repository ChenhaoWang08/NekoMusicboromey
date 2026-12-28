// 只有透明的首页布局容器允许绘制。新增的卡片默认按整块遮挡处理。
const gaps = '.home-page, .home-head, .section-head, .home-layout, .home-main, .home-side, .section-block, .playlist-grid, .cover-rail'
const size = 18
const half = size / 2
// 外圈略微扩大；保留三波和全局 16 张的绘制上限。
const radius = 200
const faceLifetime = 300
const waveLifetime = 930
const propagationSpeed = .23
const width = radius * 2
const angles = Math.PI * 2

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
  for (const [ring, distance, count, opacity] of [[0, 34, 3, .32], [1, 94, 4, .25], [2, 164, 5, .16]]) {
    // 窄留白里沿圆周寻找空位，不够一整张就少画。
    for (let j = 0; j < count; j++) {
      for (const offset of [0, .28, -.28, .57, -.57]) {
        const angle = start + ring * .8 + j * angles / count + offset
        const dx = Math.cos(angle), dy = Math.sin(angle)
        const cx = x + distance * dx, cy = y + distance * dy
        if (!available(cx, cy) || faces.some(f => Math.hypot(f.x - cx, f.y - cy) < 36)) continue
        const index = faces.length
        faces.push({
          x: cx, y: cy, dx, dy, opacity, delay: (distance - 20) / propagationSpeed,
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
    if (now - lastDraw < 32) {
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
        const age = elapsed - face.delay
        if (age < 0 || age >= faceLifetime || painted.length >= 16) continue
        const x = Math.round(face.x + face.dx * age / 100)
        const y = Math.round(face.y + face.dy * age / 100)
        if (painted.some(p => Math.hypot(x - p.x, y - p.y) < 34) || !clearSpot(main, boxes, x, y)) continue
        painted.push({ x, y })
        const t = Math.min(1, age / 70, (faceLifetime - age) / 190)
        ctx.globalAlpha = face.opacity * t * t * (3 - 2 * t)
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
    if (now - lastWave < 150 || Math.hypot(anchor.x - x, anchor.y - y) < (anchor.first ? 12 : 72)) return
    const slot = slots.find(s => !s.faces)
    if (!slot) return
    anchor = { x, y }
    lastWave = now
    const boxes = obstacles(main)
    const faces = planWave(x, y, (cx, cy) => clearSpot(main, boxes, cx, cy))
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
