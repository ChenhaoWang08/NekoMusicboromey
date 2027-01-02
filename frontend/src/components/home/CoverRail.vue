<script setup>
import { ref, onUpdated, onMounted, onUnmounted } from 'vue'
import { NButton } from '@/ui'

defineProps({ title: { type: String, required: true } })
const rail = ref(null)
const thumb = ref(null)
const before = ref(false)
const after = ref(false)
let observer
function measure() {
  const el = rail.value
  if (!el) return
  if (thumb.value) {
    const width = Math.max(1,el.scrollWidth)
    // 弹性滚动可能超出两端。将指示条限制在轨道内，避免逐帧改变布局位置。
    const offset = Math.max(0, Math.min(el.scrollLeft, width - el.clientWidth))
    thumb.value.style.width = (el.clientWidth / width * 100) + '%'
    thumb.value.style.transform = 'translateX(' + (offset / Math.max(1, el.clientWidth) * 100) + '%)'
  }
  before.value = el.scrollLeft > 1 && el.scrollWidth > el.clientWidth + 1
  after.value = el.scrollLeft + el.clientWidth < el.scrollWidth - 1
}
// 方向键在卡片之间移动焦点，避免横向滚动后焦点仍在屏外。
function stepFocus(event, direction) {
  const card = event.target.closest('article')
  if (!card) return move(direction)
  const next = direction > 0 ? card.nextElementSibling : card.previousElementSibling
  next?.querySelector('a, button')?.focus()
}
function move(direction) {
  const el = rail.value
  const step = el.children[1]?.offsetLeft - el.children[0]?.offsetLeft
  if (step > 0) el.scrollBy({ left: direction * step * Math.max(1, Math.floor(el.clientWidth / step)) })
}
onMounted(() => {
  if (typeof ResizeObserver !== 'undefined') {
    observer = new ResizeObserver(measure)
    observer.observe(rail.value)
  } else {
    window.addEventListener('resize', measure)
  }
  measure()
})
onUpdated(measure)
onUnmounted(() => {
  observer?.disconnect()
  window.removeEventListener('resize', measure)
})
</script>

<template>
  <section class="section-block" :aria-label="title">
    <header class="section-head">
      <h2>{{ title }}</h2>
      <div class="tools">
        <slot name="actions" />
        <template v-if="before || after">
          <NButton variant="ghost" icon="chevron-left" :disabled="!before" :aria-label="$t('home.prevGroup')" @click="move(-1)" />
          <NButton variant="ghost" icon="chevron-right" :disabled="!after" :aria-label="$t('home.nextGroup')" @click="move(1)" />
        </template>
      </div>
    </header>
    <div ref="rail" class="cover-rail" :tabindex="before || after ? 0 : undefined" role="group" :aria-label="title"
         @scroll.passive="measure" @keydown.left.prevent="stepFocus($event, -1)" @keydown.right.prevent="stepFocus($event, 1)">
      <slot />
    </div>
    <div v-show="before || after" class="rail-track" aria-hidden="true"><span ref="thumb" /></div>
  </section>
</template>

<style scoped>
.section-head, .tools { display: flex; align-items: center; flex-wrap: wrap; }
.section-head { justify-content: space-between; gap: 4px; margin-bottom: 12px; }
h2 { font: var(--n-type-section); }
.cover-rail {
  display: grid;
  grid-auto-flow: column;
  grid-auto-columns: clamp(144px, (100% - 90px) / 6, 192px);
  gap: 18px;
  overflow-x: auto;
  scroll-snap-type: x proximity;
  scrollbar-width: none;
  overscroll-behavior-x: contain;
  padding-bottom: 4px;
}
.cover-rail::-webkit-scrollbar { display:none; }
.rail-track { height:3px; margin:5px 0; background:var(--n-line); border-radius:8px; overflow:hidden; }
.rail-track span { display:block; position:relative; height:100%; border-radius:inherit; background:var(--n-accent); opacity:.65; }
@media (prefers-reduced-motion:no-preference) {
  html:not([data-tide-static]) .cover-rail { scroll-behavior:smooth; }
}
@media (forced-colors:active) {
  .cover-rail { scrollbar-width:auto; }
  .cover-rail::-webkit-scrollbar { display:block; }
  .rail-track { display:none; }
}
.cover-rail > :slotted(*) { scroll-snap-align: start; min-width: 0; }
@media (max-width: 1200px) {
  .cover-rail { grid-auto-columns: clamp(144px, (100% - 72px) / 5, 192px); }
}
@media (max-width: 900px) {
  .cover-rail { grid-auto-columns: clamp(144px, (100% - 48px) / 4, 192px); gap: 16px; }
}
@media (max-width: 560px) {
  .cover-rail { grid-auto-columns: clamp(136px, (100% - 16px) / 2, 176px); }
}
</style>
