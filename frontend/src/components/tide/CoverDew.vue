<script setup>
import { onMounted, onBeforeUnmount, shallowRef, ref, watch } from 'vue'
import { lite } from '@/composables/visualCapacity.js'
import { tide, anchor, pull, chance } from './tide'

const props = defineProps({ home: Boolean, preview: Boolean })
const host = shallowRef(null)
const form = ref({})
const origin = ref({})
const kind = ref('')
let pending, idle, latch, release, frame, dismiss
let armed, stuck, previous, retired, blockedUntil = 0, activeAt = 0
const history = [], recent = []
const fine = matchMedia((props.preview ? '' : '(min-width:901px) and (hover:hover) and (pointer:fine) and ') + '(prefers-reduced-motion:no-preference) and (forced-colors:none)')
const scope = new AbortController()
const selector = props.home ? '.home-page .hero-art, .home-page .cover-card .art' : '.pl-detail .hero__cover'
function allowed() {
  return fine.matches && !document.hidden && document.hasFocus() && !lite.value && tide.motion && tide.drops &&
    !document.querySelector('[aria-modal="true"],.search-panel,[role="menu"]:not([hidden]),.gp-pop,.cat-ripples canvas:not([hidden])')
}
// 圆角外的透明区域不会命中封面，在上下边中点检测遮挡。
function ready(el) {
  if (!el?.isConnected || el.closest('[aria-busy=true]')) return false
  const images = [...el.querySelectorAll('img')]
  if (!images.length || images.some(i => !i.complete || !i.naturalWidth || i.dataset.fallback)) return false
  const r = el.getBoundingClientRect()
  const rail = el.closest('.cover-rail')?.getBoundingClientRect()
  return r.width >= 96 && r.top >= 0 && r.bottom <= innerHeight && r.left >= 0 && r.right <= innerWidth &&
    (!rail || (r.left >= rail.left - 1 && r.right <= rail.right + 1)) &&
    [r.top + 2,r.bottom - 2].every(y => el.contains(document.elementFromPoint(r.left + r.width / 2,y)))
}
function clear() {
  cancelAnimationFrame(frame)
  clearTimeout(pending)
  clearTimeout(latch)
  clearTimeout(release)
  clearTimeout(dismiss)
  latch = armed = host.value = null
  stuck = false
  kind.value = ''
  form.value = {}
}
function interrupt() {
  clear()
  previous = null
  activeAt = performance.now()
  blockedUntil = activeAt + 220
}
function show(el, point, effect) {
  host.value = el
  origin.value = point
  kind.value = effect
}
function detach() {
  retired = kind.value === 'rehearse' ? null : host.value
  clearTimeout(latch)
  kind.value = 'snap'
  blockedUntil = performance.now() + 600
  release = setTimeout(clear, 180)
}
function moveAt(x, y) {
  const dx = x - origin.value.left, dy = y - origin.value.top
  if (!stuck) {
    if (Math.hypot(dx, dy) <= 10) {
      latch ??= setTimeout(() => { stuck = true }, 60)
    } else {
      clearTimeout(latch)
      latch = null
    }
  }
  const p = pull(dx, dy, stuck)
  if (p.snap || Math.hypot(dx,dy) > 72) return detach()
  form.value = { '--reach': p.reach + 'px', '--turn': p.angle + 'rad', '--neck': p.thin + 'px' }
}
// 离开图面仍保留近区。只测相邻卡片，避免一次移动遍历整页曲库。
function nearby(target, x, y) {
  const direct = target.closest(selector)
  if (direct) return direct
  if (target.closest('button,a,[role=button],.gp-pop,.np,input,textarea')) return null
  const region = props.preview ? target.closest('article') : target.closest('.feature-panel,.cover-rail,.hero__main,.sleeve')
  if (!region) return null
  let best = null, score = Infinity
  for (const el of region.querySelectorAll(selector)) {
    const r = el.getBoundingClientRect()
    const d = Math.hypot(Math.max(r.left-x, x-r.right, 0), Math.max(r.top-y, y-r.bottom, 0))
    const weighted = d - (el === host.value ? 12 : 0)
    if (d <= 56 && weighted < score) {
      best = el
      score = weighted
    }
  }
  return best
}
function pointer(e) {
  const now = performance.now()
  activeAt = now
  if (!fine.matches || !tide.motion || !tide.drops || e.pointerType !== 'mouse' || e.buttons) return
  if (now < blockedUntil) {
    if (retired && !retired.contains(e.target)) retired = null
    return
  }
  const { clientX: x, clientY: y, target } = e
  const fast = previous && Math.hypot(x - previous.x,y - previous.y) > .9 * (now - previous.now)
  previous = { x, y, now }
  if (kind.value === 'rehearse' && !target?.closest?.(selector)) return
  cancelAnimationFrame(frame)
  frame = requestAnimationFrame(() => {
    if (!target?.closest || !allowed() || target.closest('.cover-card__play, input, textarea, [role="slider"]')) return clear()
    const el = nearby(target,x,y)
    if (kind.value === 'rehearse') {
      if (!el) return
      clear()
    }
    if (el && el === retired && el.contains(target)) return
    retired = null
    if (stuck && host.value && host.value !== el) return detach()
    if (!el || (fast && host.value)) {
      if (host.value && stuck) detach()
      else clear()
      return
    }
    const r = el.getBoundingClientRect()
    const u = x - r.left, v = y - r.top
    if (u > r.width - 68 && v > r.height - 68) return clear()
    if (host.value === el && !kind.value.startsWith('idle')) {
      if (props.home) moveAt(u, v)
      return
    }
    if (armed === el && !fast) return
    clear()
    if (!anchor(r.width,r.height,u,v)) return
    armed = el
    pending = setTimeout(() => {
      armed = null
      if (!allowed() || !ready(el) || !previous) return
      const hit = document.elementFromPoint(previous.x, previous.y)
      if (!hit || nearby(hit,previous.x,previous.y) !== el) return
      const p = anchor(r.width,r.height,previous.x - r.left,previous.y - r.top)
      if (p) {
        show(el, p, !props.home ? 'idle' : p.large ? 'join' : 'single')
        if (!props.home) {
          retired = el
          dismiss = setTimeout(clear, 1700)
          return
        }
        moveAt(previous.x - r.left, previous.y - r.top)
      }
    }, fast ? 160 : 100)
  })
}
// 离线试片复用真实凝露、合滴和断丝样式，不合成鼠标或音频事件。
function demonstrate() {
  if (!props.preview || !tide.motion || !tide.drops || document.hidden) return
  const el = document.querySelector(selector)
  if (!el) return
  clear()
  const p = anchor(el.clientWidth, el.clientHeight, el.clientWidth * .32, 15)
  if (!p) return
  show(el, p, 'rehearse')
  const start = performance.now()
  function draw(now) {
    const t = Math.max(0, (now-start-680)/1060)
    if (t >= 1) return detach()
    const d = 28 * t * t * (3 - 2*t)
    const v = pull(d*.8, d*.6, true)
    form.value = { '--reach': v.reach+'px', '--turn': v.angle+'rad', '--neck': v.thin+'px' }
    frame = requestAnimationFrame(draw)
  }
  frame = requestAnimationFrame(draw)
}
defineExpose({ demonstrate })
function schedule() {
  clearTimeout(idle)
  if (!props.home || document.hidden || !fine.matches || lite.value || !tide.spontaneous || !tide.motion || !tide.drops) return
  idle = setTimeout(() => {
    schedule()
    const now = performance.now()
    if (host.value || armed || now - activeAt < 3000 || !allowed() || !chance(now, history, Math.random())) return
    if (document.activeElement?.matches('input,textarea,[contenteditable=true]')) return
    const candidates = [...document.querySelectorAll(selector)].filter(item => !recent.includes(item) && ready(item))
    const el = candidates[Math.floor(Math.random()*candidates.length)]
    if (!el) { recent.pop(); return }
    const p = anchor(el.clientWidth,el.clientHeight,el.clientWidth * .32,15)
    if (!p) return
    const roll = Math.random()
    show(el,p,roll >= .85 && el.matches('.hero-art') ? 'idle-run' : roll >= .55 && p.large ? 'idle-join' : 'idle')
    history.unshift(now)
    recent.unshift(el)
    history.length = recent.length = Math.min(2, history.length)
    dismiss = setTimeout(clear, 1700)
  }, 14000 + Math.random()*10000)
}
function reset() { interrupt(); schedule() }
watch(() => [lite.value,tide.motion,tide.drops,tide.spontaneous], reset)
onMounted(() => {
  const options = { signal: scope.signal, passive:true, capture:true }
  document.addEventListener('pointermove',pointer,options)
  for (const type of ['pointerdown','scroll','keydown','focusin','pause','resize','blur','pointercancel']) {
    window.addEventListener(type,interrupt,options)
  }
  document.documentElement.addEventListener('pointerleave',interrupt,options)
  document.addEventListener('visibilitychange',reset,options)
  fine.addEventListener('change',reset,options)
  schedule()
})
onBeforeUnmount(() => { scope.abort(); clear(); clearTimeout(idle) })
</script>

<template>
  <Teleport v-if="host" :to="host">
    <span aria-hidden="true" class="dew" :class="[kind, { large: origin.large }]"
          :style="[form, { left: origin.left+'px', top: origin.top+'px', '--side':origin.left > 110 ? -1 : 1 }]">
      <i class="heel" /><i class="thread" /><i class="bead" /><i v-if="kind.endsWith('join') || kind === 'rehearse'" class="satellite" />
    </span>
  </Teleport>
</template>

<style scoped>
.dew {
  --size: 11px;
  --reach: 0px;
  --turn: 0rad;
  --side:1;
  position:absolute;
  pointer-events:none;
  transform:rotate(var(--turn,0rad));
  animation: condense 120ms ease-out;
}
.large { --size:16px; }
.dew i {
  position:absolute;
  width:var(--size);
  height:var(--size);
  border-radius:50%;
  translate:-50% -50%;
  background:var(--drop-skin);
  box-shadow:var(--drop-shadow);
  backdrop-filter:contrast(1.22) saturate(1.32);
}
.rehearse { scale:1.65; z-index:3; }
.dew .heel { width:8px; height:8px; }
.dew .thread {
  width:var(--reach);
  height:var(--neck, 6px);
  translate:0 -50%;
  background:linear-gradient(transparent,#e2f7fc80 18%,#23405470 68%,#fff9);
  box-shadow:none;
}
.bead { left:var(--reach); rotate:calc(-1 * var(--turn)); }
.rehearse .bead,.join .bead, .idle-join .bead { animation:fuse 380ms ease-out forwards; }
.dew .satellite { width:9px; height:9px; animation:meet 360ms ease-in forwards; }
.snap { animation:break-away 180ms ease-in forwards; }
.snap .thread { animation:cut 30ms linear forwards; transform-origin:left; }
.snap .bead { transition:left 150ms ease-out; left:0; }
.idle-run { animation:slide 1.65s ease-in-out both; }
.idle,.idle-join { animation:gleam 1.65s ease both; }
@keyframes fuse { 0%,60% { scale:1 } 76% { scale:1.32 .96 } 100% { scale:1.15 } }
@keyframes meet { 0% { left:calc(24px * var(--side)) } 56% { left:calc(15px * var(--side)) } 72% { left:calc(9px * var(--side)) } 100% { left:0; opacity:0 } }
@keyframes cut { to { scale:0 .2 } }
@keyframes break-away { to { opacity:0; scale:.77 } }
@keyframes condense { from { opacity:0; scale:.6 } }
@keyframes slide { 0% { opacity:0 } 35% { opacity:1; translate:0 0 } 78% { translate:3px 34px } 100% { opacity:0; translate:2px 37px } }
@keyframes gleam { 0%,100% { opacity:0 } 30%,72% { opacity:1 } }
</style>
