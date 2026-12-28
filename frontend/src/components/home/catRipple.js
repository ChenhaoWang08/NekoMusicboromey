// 只有透明的首页布局容器允许绘制。新增的卡片默认按整块遮挡处理。
const gaps = '.home-page, .home-head, .section-head, .home-layout, .home-main, .home-side, .section-block, .playlist-grid, .cover-rail'
const size = 18
const half = size / 2
export const rippleMotion = Object.freeze({
  speed: .115, // px/ms：保持上一版柔和的传播速度
  radius: 170, lifetime: 600, rise: 240, fall: 360,
  spacing: 40, rowSpacing: 35, interval: 80, minMovement: 10,
  maxVisible: 40, maxPixels: 1500000,
})
const motion = rippleMotion
export const waveLifetime = Math.ceil((motion.radius - 20) / motion.speed + motion.lifetime)
export const maxSources = Math.ceil(waveLifetime / motion.interval)
const smooth = t => t * t * (3 - 2 * t)
const clamp = t => Math.max(0, Math.min(1, t))

export function backgroundAt(main, target) {
  return !!target && (target === main || (main.contains(target) && target.matches(gaps)))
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

function clearSpot(main, x, y) {
  for (const dx of [-half, half]) {
    for (const dy of [-half, half]) {
      if (!backgroundAt(main, document.elementFromPoint(x + dx, y + dy))) return false
    }
  }
  return true
}

// 固定交错网格：不同鼠标位置激发同一批水面采样点，不创建飞散粒子。
export function planWave(x, y) {
  const faces = []
  const r = motion.radius, sx = motion.spacing, sy = motion.rowSpacing
  for (let row = Math.ceil((y - r) / sy); row <= Math.floor((y + r) / sy); row++) {
    const offset = (row & 1) * sx / 2
    for (let col = Math.ceil((x - r - offset) / sx); col <= Math.floor((x + r - offset) / sx); col++) {
      const cx = col * sx + offset, cy = row * sy
      const distance = Math.hypot(cx - x, cy - y)
      if (distance >= r) continue
      const hash = (Math.imul(row, 73856093) ^ Math.imul(col, 19349663)) >>> 0
      faces.push({ key: row + ':' + col, x: cx, y: cy,
        delay: Math.max(0, (distance - 20) / motion.speed),
        opacity: .30 * Math.sqrt(26 / Math.max(26, distance)) * smooth(clamp((r - distance) / 24)),
        column: hash % 12, row: (hash >>> 8) % 4 })
    }
  }
  return faces
}

export function sampleFace(face, elapsed) {
  const age = elapsed - face.delay
  if (age <= 0 || age >= motion.lifetime) return 0
  const t = age <= motion.rise ? age / motion.rise : (motion.lifetime - age) / motion.fall
  return face.opacity * smooth(t)
}

// 只保留最近约两秒的扰动源。每个采样点取最大包络而非累加亮度，避免白闪。
export function createRippleTrail() {
  const sources = [], field = new Map()
  let last = null
  function prune(now) {
    while (sources.length && now - sources[0].start >= waveLifetime) sources.shift()
    if (!sources.length && last && now - last.start >= waveLifetime) last = null
  }
  return {
    get active() { return sources.length },
    emit(x, y, now) {
      prune(now)
      if (last && Math.hypot(x - last.x, y - last.y) < motion.minMovement) return 'near'
      if ((last && now - last.start < motion.interval) || sources.length >= maxSources) return 'rate'
      const source = { x, y, start: now, faces: planWave(x, y) }
      sources.push(source)
      last = source
      return 'ok'
    },
    sample(now, available = () => true) {
      prune(now)
      field.clear()
      for (const source of sources) {
        const elapsed = now - source.start
        for (const face of source.faces) {
          const alpha = sampleFace(face, elapsed)
          if (alpha <= 0) continue
          const entry = field.get(face.key)
          if (!entry) field.set(face.key, { face, alpha })
          else if (alpha > entry.alpha) entry.alpha = alpha
        }
      }
      const visible = [...field.values()].filter(({ face }) => available(face.x, face.y))
      visible.sort((a, b) => b.alpha - a.alpha)
      // 过密时使用连续的亮度门槛，避免硬切换高亮猫脸；同时限制绘制预算。
      const cutoff = visible[motion.maxVisible]?.alpha || 0
      visible.length = Math.min(visible.length, motion.maxVisible)
      if (cutoff) for (const item of visible) item.alpha *= smooth(clamp((item.alpha - cutoff) / .05))
      return visible
    },
    reset() { sources.length = 0; field.clear(); last = null },
  }
}

export function canvasResolution(width, height, dpr) {
  const scale = Math.min(dpr || 1, 1.5, Math.sqrt(motion.maxPixels / Math.max(1, width * height)))
  return { width: Math.max(1, Math.floor(width * scale)), height: Math.max(1, Math.floor(height * scale)) }
}

export function attachRipples(layer, atlas) {
  const main = layer.closest('main'), canvas = layer.querySelector('canvas'), ctx = canvas?.getContext('2d')
  if (!main || !ctx) return () => {}
  const abort = new AbortController(), trail = createRippleTrail()
  const media = matchMedia('(hover: hover) and (pointer: fine) and (prefers-reduced-motion: no-preference) and (forced-colors: none)')
  let pending = null, frame = 0, lastDraw = -Infinity, dirty = null, viewportWidth = 0, viewportHeight = 0

  function erase() {
    if (dirty) ctx.clearRect(dirty.left, dirty.top, dirty.right - dirty.left, dirty.bottom - dirty.top)
    dirty = null
  }
  function reset() {
    cancelAnimationFrame(frame)
    frame = 0
    pending = null
    trail.reset()
    erase()
    canvas.hidden = true
    lastDraw = -Infinity
  }
  function prepareCanvas() {
    const w = layer.clientWidth, h = layer.clientHeight
    if (!w || !h) return false
    const res = canvasResolution(w, h, window.devicePixelRatio)
    if (w !== viewportWidth || h !== viewportHeight || canvas.width !== res.width || canvas.height !== res.height) {
      canvas.width = res.width; canvas.height = res.height
      ctx.setTransform(res.width / w, 0, 0, res.height / h, 0, 0)
      viewportWidth = w; viewportHeight = h; dirty = null
    }
    return true
  }
  function draw(now) {
    frame = 0
    // 慢波纹按时间推进；最多约 30 次绘制/秒，不按高刷新率加倍计算。
    if (now - lastDraw < 32) { frame = requestAnimationFrame(draw); return }
    lastDraw = now
    if (!media.matches || document.hidden || document.querySelector('[aria-modal="true"], dialog[open], .search-panel, [role="menu"]:not([hidden])')) {
      reset(); return
    }
    if (pending) {
      const { x, y } = pending
      // 只取最近一次有效移动；不插值跨过卡片、不积压高频事件。
      if (!backgroundAt(main, document.elementFromPoint(x, y)) || trail.emit(x, y, now) !== 'rate') pending = null
    }
    const boxes = obstacles(main)
    const visible = trail.sample(now, (x, y) => fits(x, y, boxes))
    erase()
    if (visible.length && prepareCanvas()) {
      for (const { face, alpha } of visible) {
        if (alpha <= 0 || !clearSpot(main, face.x, face.y)) continue
        const left = face.x - half, top = face.y - half
        ctx.globalAlpha = alpha
        ctx.drawImage(atlas, face.column * 48, face.row * 48, 48, 48, left, top, size, size)
        if (!dirty) dirty = { left: left - 1, top: top - 1, right: left + size + 1, bottom: top + size + 1 }
        else {
          dirty.left = Math.min(dirty.left, left - 1); dirty.top = Math.min(dirty.top, top - 1)
          dirty.right = Math.max(dirty.right, left + size + 1); dirty.bottom = Math.max(dirty.bottom, top + size + 1)
        }
      }
    }
    canvas.hidden = !dirty
    if (trail.active || pending) frame = requestAnimationFrame(draw)
  }
  function move(event) {
    if (event.pointerType !== 'mouse' || event.buttons || !media.matches ||
        !atlas.naturalWidth || !backgroundAt(main, event.target)) { pending = null; return }
    pending = { x: event.clientX, y: event.clientY }
    if (!frame) frame = requestAnimationFrame(draw)
  }

  const options = { passive: true, signal: abort.signal }
  main.addEventListener('pointermove', move, options)
  main.addEventListener('pointerleave', reset, options)
  media.addEventListener('change', reset, options)
  document.addEventListener('visibilitychange', reset, options)
  document.addEventListener('scroll', reset, { ...options, capture: true })
  for (const name of ['pointerdown', 'blur', 'resize', 'pagehide']) window.addEventListener(name, reset, options)
  return () => { abort.abort(); reset(); canvas.width = canvas.height = 1 }
}
