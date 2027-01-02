<script setup>
import { onBeforeUnmount, ref, watch } from 'vue'
import film from '@/assets/weather/rain-r19.webm?url'

const props = defineProps({ active: Boolean, storm: Boolean })
const video = ref(null)
const ready = ref(false)
const failed = ref(false)
const started = ref(false)
const reduced = typeof window === 'undefined' ? null
  : window.matchMedia('(prefers-reduced-motion: reduce), (forced-colors: active)')
const still = ref(reduced?.matches ?? false)
function syncMotion() { still.value = reduced.matches }
reduced?.addEventListener('change', syncMotion)
onBeforeUnmount(() => reduced?.removeEventListener('change', syncMotion))
let intent = 0

function stop() {
  intent++
  video.value?.pause()
}

// 暂停时保留时间轴。只有永久降级或销毁时才解除媒体源并释放解码器。
let disposed = false
function dispose() {
  if (disposed) return
  disposed = true
  stop()
  const el = video.value
  if (el) {
    el.removeAttribute?.('src')
    el.load?.()
  }
}

function reject() {
  if (disposed) return
  failed.value = true
  ready.value = false
  dispose()
}

// 部分解码器能播放 VP9 却丢弃透明通道。只检查一次预留的透明角，
// 不读封面，也不在播放时逐帧绘图。检测失败时保留原封面。
function checkAlpha() {
  const el = video.value
  if (!el || disposed || ready.value) return
  try {
    const probe = document.createElement('canvas')
    probe.width = probe.height = 1
    const ctx = probe.getContext('2d')
    ctx.drawImage(el, 0, 0, 1, 1, 0, 0, 1, 1)
    if (ctx.getImageData(0, 0, 1, 1).data[3] > 16) return reject()
    ready.value = true
  } catch { reject() }
}

watch(() => [video.value, props.active, props.storm, still.value], () => {
  if (!props.active || still.value) return stop()
  if (failed.value) return
  started.value = true
  const el = video.value
  if (!el) return
  el.muted = true
  el.playbackRate = props.storm ? 1.18 : 1
  // 改变雨势只调速，不取消尚未完成的起播。旧请求不能干扰暂停后的恢复。
  if (!el.paused) return
  const id = ++intent
  const onFailure = () => {
    if (intent === id && video.value === el && props.active && !still.value) reject()
  }
  try {
    el.play()?.catch(onFailure)
  } catch { onFailure() }
}, { immediate: true, flush: 'post' })

onBeforeUnmount(dispose)
</script>

<template>
  <video v-if="started && !failed" ref="video" class="rain-film"
    :class="{ ready, storm }" :src="film" muted playsinline loop
    aria-hidden="true" tabindex="-1" disablepictureinpicture disableremoteplayback
    @loadeddata="checkAlpha" @playing="checkAlpha" @error="reject" />
</template>

<style scoped>
.rain-film {
  position: absolute;
  inset: 0;
  z-index: 3;
  object-fit: cover;
  mask-image: linear-gradient(to bottom, rgb(0 0 0 / 30%), black 16%, black 78%, rgb(0 0 0 / 25%));
  width: 100%;
  height: 100%;
  pointer-events: none;
  user-select: none;
  opacity: 0;
  transition: opacity 280ms ease;
}
.rain-film.ready { opacity: .74; }
.rain-film.ready.storm { opacity: .95; }
@media (prefers-reduced-motion: reduce), (forced-colors: active) {
  .rain-film { display: none; }
}
</style>
