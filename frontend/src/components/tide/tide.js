import { reactive, watch } from 'vue'
import { isPreviewHost } from '../../previewHost.js'

export const scenes = ['original', 'rain', 'storm', 'lake', 'sun', 'dusk']
const key = 'quiet-tide.appearance.v1'
export function preferences(raw, host) {
  if (raw == null && isPreviewHost(host)) raw = { scene: 'rain' }
  return {
    scene: scenes.includes(raw?.scene) ? raw.scene : 'original',
    motion: raw?.motion !== false,
    drops: raw?.drops !== false,
    glass: raw?.glass !== false,
    spontaneous: raw?.spontaneous === true,
  }
}

let stored
if (typeof window !== 'undefined') {
  try { stored = JSON.parse(localStorage.getItem(key)) } catch { /* 隐私模式仅保留会话 */ }
}
export const tide = reactive(preferences(stored, typeof location === 'undefined' ? '' : location.host))
if (typeof document !== 'undefined' && document.documentElement) {
  watch(tide, value => {
    const root = document.documentElement
    root.dataset.tideScene = value.scene
    root.toggleAttribute('data-tide-static', !value.motion)
    root.toggleAttribute('data-tide-glass', value.glass)
    if (JSON.stringify(value) !== JSON.stringify(stored)) {
      try {
        localStorage.setItem(key, JSON.stringify(value))
        stored = { ...value }
      } catch { /* 不影响播放 */ }
    }
  }, { immediate: true })
}

export function neck(distance) {
  return Math.max(1.8, 6 - Math.max(0, distance - 8) * .22)
}

export function chance(now, history, roll) {
  return roll < .35 && history.filter(time => now - time < 60000).length < 2
}

// 只改变局部光泽，避免绝对音量直接决定场景。
export function smooth(previous, energy, dt) {
  const target = Math.max(0, Math.min(1, energy || 0))
  return previous + (target - previous) * (1 - Math.exp(-dt / (target > previous ? 140 : 600)))
}

// 在最近边缘内侧留出反光半径，避免占用右下角的播放键。
export function anchor(w, h, x, y) {
  if (Math.min(w, h) < 96 || (x > w - 68 && y > h - 68)) return null
  const margin = 15
  const u = Math.max(margin, Math.min(w - margin, x))
  const v = Math.max(margin, Math.min(h - margin, y))
  const [distance, left, top] = [
    [Math.abs(y), u, margin], [Math.abs(x), margin, v],
    [Math.abs(w - x), w - margin, v], [Math.abs(h - y), u, h - margin],
  ].sort((a,b) => a[0] - b[0])[0]
  if (Math.hypot(Math.max(-x, x-w, 0), Math.max(-y, y-h, 0)) > 56 || distance > 56 || (left > w - 68 && top > h - 68)) return null
  return { left, top, large: Math.min(w,h) >= 160 }
}

export function pull(dx, dy, stuck) {
  const d = Math.hypot(dx, dy)
  const reach = stuck ? Math.min(d, 25) : Math.max(0, 1 - d / 24) * Math.min(d, 6)
  return { reach, angle: Math.atan2(dy, dx), thin: neck(reach), snap: stuck && d >= 28 }
}
